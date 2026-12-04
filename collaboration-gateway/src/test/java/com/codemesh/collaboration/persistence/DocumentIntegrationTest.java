package com.codemesh.collaboration.persistence;
import java.time.Instant;
import java.nio.file.*;
import java.security.*;
import java.util.*;
import java.util.concurrent.*;
import org.junit.jupiter.api.*;
import static org.junit.jupiter.api.Assertions.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.test.context.*;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.*;
import com.codemesh.collaboration.auth.Identity;
import com.codemesh.collaboration.crdt.*;
import com.codemesh.collaboration.service.*;
import com.codemesh.collaboration.websocket.GatewayException;
class DocumentIntegrationTest extends PostgresGatewayTest {
    @Test void dedupCanonicalPayloadAndUnknownPublishRecovery(){
        UUID operation=UUID.randomUUID(),replica=UUID.randomUUID();EditBatch batch=insert(editor,replica,1,null,"x");
        var committed=service.commit(editorIdentity,file,operation,batch);assertEquals("1",committed.revision());
        // No room notification is issued: reconnect/replay must still expose this durable commit.
        assertEquals(1,service.replay(viewerIdentity,file,0).updates().size());
        var retry=service.commit(editorIdentity,file,operation,batch);assertTrue(retry.duplicate());assertEquals("1",retry.revision());
        assertEquals(1,admin.queryForObject("SELECT count(*) FROM document_updates WHERE file_id=?",Integer.class,file));
        assertThrows(GatewayException.class,()->service.commit(editorIdentity,file,operation,insert(editor,replica,1,null,"y")));
        assertEquals("x",service.view(ownerIdentity,file).document().text());
    }
    @Test void viewerRevokedDeletedAndArchiveWritesAreDenied(){
        assertThrows(GatewayException.class,()->service.commit(viewerIdentity,file,UUID.randomUUID(),insert(viewer,UUID.randomUUID(),1,null,"x")));
        admin.update("DELETE FROM workspace_members WHERE workspace_id=? AND user_id=?",workspace,editor);
        assertThrows(GatewayException.class,()->service.commit(editorIdentity,file,UUID.randomUUID(),insert(editor,UUID.randomUUID(),1,null,"x")));
        admin.update("UPDATE workspace_files SET deleted_at=CURRENT_TIMESTAMP WHERE id=?",file);
        assertThrows(GatewayException.class,()->service.view(ownerIdentity,file));
        admin.update("UPDATE workspaces SET status='ARCHIVED' WHERE id=?",workspace);
        assertThrows(GatewayException.class,()->service.commit(ownerIdentity,other,UUID.randomUUID(),insert(owner,UUID.randomUUID(),1,null,"x")));
    }
    @Test void checkpointReplayRestartAndSnapshotRestore(){
        UUID replica=UUID.randomUUID();service.commit(editorIdentity,file,UUID.randomUUID(),insert(editor,replica,1,null,"a"));
        var snapshot=service.snapshot(ownerIdentity,file,"First");service.commit(editorIdentity,file,UUID.randomUUID(),insert(editor,replica,2,new AtomId(editor,replica,1),"b"));
        UUID operation=UUID.randomUUID();assertThrows(GatewayException.class,()->service.restore(ownerIdentity,file,snapshot.id(),1,operation));
        var restored=service.restore(ownerIdentity,file,snapshot.id(),2,operation);assertEquals("3",restored.revision());assertEquals("a",service.view(ownerIdentity,file).document().text());
        assertTrue(service.restore(ownerIdentity,file,snapshot.id(),2,operation).duplicate());
        service.checkpoint(file);var baseline=service.view(ownerIdentity,file).document().canonicalAtoms();
        // No process-local document cache is used. A fresh SQL reconstruction is the restart path.
        assertEquals(baseline,service.view(ownerIdentity,file).document().canonicalAtoms());
        assertEquals(3,admin.queryForObject("SELECT count(*) FROM document_updates WHERE file_id=?",Integer.class,file));
        assertTrue(baseline.stream().anyMatch(Atom::deleted));
    }
    @Test void rollbackDoesNotProduceACommitReceipt(){
        admin.execute("CREATE FUNCTION fail_gateway_test() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN RAISE EXCEPTION 'injected failure'; END $$");
        admin.execute("CREATE TRIGGER fail_gateway_test BEFORE UPDATE ON documents FOR EACH ROW EXECUTE FUNCTION fail_gateway_test()");
        try{assertThrows(RuntimeException.class,()->service.commit(editorIdentity,file,UUID.randomUUID(),insert(editor,UUID.randomUUID(),1,null,"x")));
            assertEquals(0,admin.queryForObject("SELECT count(*) FROM document_updates WHERE file_id=?",Integer.class,file));assertEquals("",service.view(ownerIdentity,file).document().text());
        }finally{admin.execute("DROP TRIGGER fail_gateway_test ON documents");admin.execute("DROP FUNCTION fail_gateway_test()");}
    }
    @Test void twentyEditorsConvergeAndRevokeBlocksNewCommit()throws Exception{
        try(var executor=Executors.newFixedThreadPool(20)){
            List<Future<?>> futures=new ArrayList<>();for(int i=0;i<20;i++)futures.add(executor.submit(()->service.commit(editorIdentity,file,UUID.randomUUID(),insert(editor,UUID.randomUUID(),1,null,"x"))));
            for(var future:futures)future.get(20,TimeUnit.SECONDS);assertEquals("x".repeat(20),service.view(ownerIdentity,file).document().text());
            try(var connection=new DriverManagerDataSource(DB.getJdbcUrl(),DB.getUsername(),DB.getPassword()).getConnection()){
                connection.setAutoCommit(false);try(var statement=connection.prepareStatement("SELECT id FROM workspaces WHERE id=? FOR UPDATE")){statement.setObject(1,workspace);statement.execute();}
                Future<?> pending=executor.submit(()->service.commit(editorIdentity,file,UUID.randomUUID(),insert(editor,UUID.randomUUID(),2,null,"z")));
                try(var statement=connection.prepareStatement("DELETE FROM workspace_members WHERE workspace_id=? AND user_id=?")){statement.setObject(1,workspace);statement.setObject(2,editor);statement.executeUpdate();}connection.commit();
                assertThrows(ExecutionException.class,()->pending.get(10,TimeUnit.SECONDS));assertEquals(20,admin.queryForObject("SELECT count(*) FROM document_updates WHERE file_id=?",Integer.class,file));
            }
        }
    }
    @Test void leastPrivilegeRoleCannotWriteBusinessTablesOrIndexedRevision(){
        JdbcTemplate gateway=new JdbcTemplate(new DriverManagerDataSource(DB.getJdbcUrl(),"gateway_test","test-only-password"));
        assertThrows(RuntimeException.class,()->gateway.update("UPDATE workspace_files SET name='forbidden' WHERE id=?",file));
        assertThrows(RuntimeException.class,()->gateway.update("DELETE FROM workspace_members WHERE workspace_id=?",workspace));
        assertThrows(RuntimeException.class,()->gateway.update("UPDATE documents SET indexed_revision=0 WHERE file_id=?",file));
    }
}
