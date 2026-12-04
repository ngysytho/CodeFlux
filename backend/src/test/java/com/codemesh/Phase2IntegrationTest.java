package com.codemesh;

import com.fasterxml.jackson.databind.*;
import com.codemesh.ai.*;
import com.codemesh.collaboration.*;
import com.codemesh.execution.*;
import org.springframework.core.io.ClassPathResource;
import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.FlywayException;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.*;
import java.time.Instant;
import java.util.*;
import org.junit.jupiter.api.*;
import static org.junit.jupiter.api.Assertions.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.*;
import org.springframework.test.web.servlet.*;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.*;

/** Real PostgreSQL, real Spring Security and signed JWTs; no H2 or mocked repositories. */
@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers
class Phase2IntegrationTest {
    @Container static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:17.7")
        .withDatabaseName("codemesh").withUsername("codemesh").withPassword("test-only-password");
    static final Path KEY_DIR=keys();
    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url",POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username",POSTGRES::getUsername);
        registry.add("spring.datasource.password",POSTGRES::getPassword);
        registry.add("codemesh.jwt.private-key",() -> KEY_DIR.resolve("private.pem").toUri().toString());
        registry.add("codemesh.jwt.public-key",() -> KEY_DIR.resolve("public.pem").toUri().toString());
        registry.add("codemesh.auth.requests-per-minute",() -> "10000");
        registry.add("codemesh.jwt.issuer",() -> "codemesh");
        registry.add("codemesh.jwt.audience",() -> "codemesh-api");
    }
    static Path keys() {
        try {
            Path dir=Files.createTempDirectory("codemesh-test-keys-");
            var generator=KeyPairGenerator.getInstance("RSA");generator.initialize(2048);
            var pair=generator.generateKeyPair();
            Files.writeString(dir.resolve("private.pem"),pem("PRIVATE KEY",pair.getPrivate().getEncoded()));
            Files.writeString(dir.resolve("public.pem"),pem("PUBLIC KEY",pair.getPublic().getEncoded()));
            return dir;
        } catch (Exception ex) { throw new ExceptionInInitializerError(ex); }
    }
    static String pem(String type,byte[] bytes) {
        return "-----BEGIN "+type+"-----\n"+Base64.getMimeEncoder(64,new byte[]{'\n'}).encodeToString(bytes)+"\n-----END "+type+"-----\n";
    }
    @AfterAll static void removeKeys() throws Exception {
        Files.deleteIfExists(KEY_DIR.resolve("private.pem"));Files.deleteIfExists(KEY_DIR.resolve("public.pem"));Files.deleteIfExists(KEY_DIR);
    }
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired JdbcTemplate jdbc;
    @Autowired PasswordEncoder passwords;
    record Session(UUID id,String name,String token) {}
    Session owner,editor,viewer,outsider;
    UUID workspace;
    static final String API="/api/v1";
    static final String PASSWORD="example-password";

    @BeforeEach void seed() throws Exception {
        jdbc.execute("TRUNCATE task_files,tasks,workspace_files,workspace_members,workspaces,users CASCADE");
        owner=register("owner");editor=register("editor");viewer=register("viewer");outsider=register("outsider");
        workspace=id(send(201,"POST","/workspaces",owner,Map.of("name","Demo")));
        add(editor,"EDITOR");add(viewer,"VIEWER");
    }
    Session register(String name) throws Exception {
        UUID id=id(send(201,"POST","/auth/register",null,Map.of("username",name,"email",name+"@example.test","password",PASSWORD)));
        String token=send(200,"POST","/auth/login",null,Map.of("email",name+"@example.test","password",PASSWORD)).get("accessToken").asText();
        return new Session(id,name,token);
    }
    void add(Session member,String role) throws Exception {
        send(201,"POST","/workspaces/"+workspace+"/members",owner,Map.of("username",member.name(),"role",role));
    }
    UUID file(String name,String type,UUID parent) throws Exception {
        ObjectNode body=json.createObjectNode().put("name",name).put("type",type);
        if (parent!=null) body.put("parentId",parent.toString());
        return id(send(201,"POST","/workspaces/"+workspace+"/files",editor,body));
    }
    UUID id(JsonNode node) { return UUID.fromString(node.get("id").asText()); }
    MvcResult call(String method,String path,Session user,Object body) throws Exception {
        var req=MockMvcRequestBuilders.request(HttpMethod.valueOf(method),API+path);
        if (user!=null) req.header(HttpHeaders.AUTHORIZATION,"Bearer "+user.token());
        if (body!=null) req.contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsBytes(body));
        return mvc.perform(req).andReturn();
    }
    JsonNode send(int expected,String method,String path,Session user,Object body) throws Exception {
        var result=call(method,path,user,body);
        assertEquals(expected,result.getResponse().getStatus(),method+" "+path);
        String response=result.getResponse().getContentAsString(StandardCharsets.UTF_8);
        return response.isBlank() ? json.getNodeFactory().nullNode() : json.readTree(response);
    }
    @Autowired DocumentRepository documents;
    @Autowired DocumentUpdateRepository updates;
    @Autowired DocumentSnapshotRepository snapshots;
    @Autowired AiConversationRepository conversations;
    @Autowired AiMessageRepository messages;
    @Autowired AiSuggestionRepository suggestions;
    @Autowired ConflictAlertRepository alerts;
    @Autowired ExecutionJobRepository jobs;

    UUID conversation(Session user,String title) throws Exception {
        return id(send(201,"POST","/workspaces/"+workspace+"/ai/conversations",user,Map.of("title",title)));
    }
    UUID snapshot(UUID file,String label) {
        var snapshot=new DocumentSnapshot();snapshot.id=UUID.randomUUID();snapshot.fileId=file;
        snapshot.revision=0;snapshot.content="snapshot fixture";snapshot.label=label;snapshot.createdBy=owner.id();snapshot.createdAt=Instant.now();
        return snapshots.saveAndFlush(snapshot).id;
    }
    UUID message(UUID conversation,String content,Instant created) {
        var message=new AiMessage();message.id=UUID.randomUUID();message.conversationId=conversation;
        message.role=AiMessage.Role.USER;message.status=AiMessage.Status.COMPLETED;message.content=content;
        message.sources=json.createArrayNode();message.createdAt=created;
        return messages.saveAndFlush(message).id;
    }
    UUID alert(UUID source,UUID target,ConflictAlert.Status status) {
        var alert=new ConflictAlert();alert.id=UUID.randomUUID();alert.workspaceId=workspace;
        alert.sourceFileId=source;alert.targetFileId=target;alert.sourceRevision=0;
        alert.targetRevision=target==null ? null : 0L;alert.type="DUPLICATE_LOGIC";alert.severity="WARNING";
        alert.description="Test-only advisory alert";alert.status=status;alert.createdAt=Instant.now();
        return alerts.saveAndFlush(alert).id;
    }
    UUID job(UUID file,ExecutionJob.Status status) {
        var job=new ExecutionJob();job.id=UUID.randomUUID();job.workspaceId=workspace;job.userId=owner.id();job.entryFileId=file;
        job.sourceBundle=json.createObjectNode().put("fixture","not a real submitted program");job.sourceHash="test-only-source-hash";
        job.stdin="private fixture input";job.stdout="test stdout";job.stderr="test stderr";job.status=status;job.exitCode=0;
        job.attempts=1;job.leaseToken=UUID.randomUUID();job.leaseUntil=Instant.now().plusSeconds(30);
        job.nextAttemptAt=Instant.now();job.lastDispatchedAt=Instant.now();job.createdAt=Instant.now();job.finishedAt=Instant.now();
        return jobs.saveAndFlush(job).id;
    }
    @Test void emptySupportingListsDoNotCreateEngineRecords() throws Exception {
        UUID file=file("empty.py","FILE",null);
        for (String path:List.of("/files/"+file+"/snapshots","/workspaces/"+workspace+"/ai/conversations",
                "/workspaces/"+workspace+"/conflicts","/workspaces/"+workspace+"/executions")) {
            JsonNode response=send(200,"GET",path,viewer,null);
            assertEquals(0,response.get("totalElements").asInt());assertTrue(response.get("content").isEmpty());
        }
        UUID conversation=conversation(editor,"Metadata only");
        assertTrue(send(200,"GET","/ai/conversations/"+conversation+"/messages",editor,null).get("content").isEmpty());
        assertEquals(0,documents.count());assertEquals(0,updates.count());assertEquals(0,snapshots.count());
        assertEquals(0,messages.count());assertEquals(0,suggestions.count());assertEquals(0,alerts.count());assertEquals(0,jobs.count());
    }
    @Test void privateConversationOwnershipAndCascadingDelete() throws Exception {
        UUID owned=conversation(editor,"Editor private"),other=conversation(owner,"Owner private");
        UUID ownMessage=message(owned,"editor secret",Instant.now()),otherMessage=message(other,"owner secret",Instant.now());
        assertEquals(1,send(200,"GET","/workspaces/"+workspace+"/ai/conversations",editor,null).get("totalElements").asInt());
        assertEquals("editor secret",send(200,"GET","/ai/conversations/"+owned+"/messages",editor,null).get("content").get(0).get("content").asText());
        for (Session user:List.of(owner,viewer,outsider)) {
            send(404,"GET","/ai/conversations/"+owned+"/messages",user,null);
            send(404,"DELETE","/ai/conversations/"+owned,user,null);
        }
        send(204,"DELETE","/ai/conversations/"+owned,editor,null);
        assertFalse(conversations.existsById(owned));assertFalse(messages.existsById(ownMessage));
        assertTrue(conversations.existsById(other));assertTrue(messages.existsById(otherMessage));
        send(404,"GET","/ai/conversations/"+owned+"/messages",editor,null);
    }
    @Test void viewersCannotWriteAndRevokedMembersCannotReadPrivateHistory() throws Exception {
        send(403,"POST","/workspaces/"+workspace+"/ai/conversations",viewer,Map.of("title","Denied"));
        UUID owned=conversation(editor,"Before role change");message(owned,"kept private",Instant.now());
        send(200,"PATCH","/workspaces/"+workspace+"/members/"+editor.id(),owner,Map.of("role","VIEWER"));
        send(200,"GET","/ai/conversations/"+owned+"/messages",editor,null);
        send(403,"DELETE","/ai/conversations/"+owned,editor,null);
        send(204,"DELETE","/workspaces/"+workspace+"/members/"+editor.id(),owner,null);
        send(404,"GET","/ai/conversations/"+owned+"/messages",editor,null);
        send(404,"GET","/workspaces/"+workspace+"/ai/conversations",editor,null);
        assertTrue(conversations.existsById(owned)); // Removing membership does not transfer or destroy private chat.
    }
    @Test void snapshotsRequireVisibleFileAndMembership() throws Exception {
        UUID file=file("history.py","FILE",null),snapshot=snapshot(file,"Checkpoint");
        JsonNode result=send(200,"GET","/files/"+file+"/snapshots",viewer,null);
        assertEquals(snapshot.toString(),result.get("content").get(0).get("id").asText());
        assertEquals("snapshot fixture",result.get("content").get(0).get("content").asText());
        send(404,"GET","/files/"+file+"/snapshots",outsider,null);
        UUID folder=file("folder","FOLDER",null);send(404,"GET","/files/"+folder+"/snapshots",owner,null);
        send(204,"DELETE","/files/"+file,editor,null);
        send(404,"GET","/files/"+file+"/snapshots",owner,null);assertTrue(snapshots.existsById(snapshot));
    }
    @Test void conflictsSupportOnlyOpenToTerminalTransitions() throws Exception {
        UUID source=file("source.py","FILE",null),target=file("target.py","FILE",null);
        UUID resolved=alert(source,target,ConflictAlert.Status.OPEN),dismissed=alert(source,null,ConflictAlert.Status.OPEN);
        assertEquals(2,send(200,"GET","/workspaces/"+workspace+"/conflicts?status=OPEN",viewer,null).get("totalElements").asInt());
        send(403,"PATCH","/conflicts/"+resolved,viewer,Map.of("status","RESOLVED"));
        send(404,"PATCH","/conflicts/"+resolved,outsider,Map.of("status","RESOLVED"));
        send(400,"PATCH","/conflicts/"+resolved,editor,Map.of("status","OPEN"));
        assertEquals("RESOLVED",send(200,"PATCH","/conflicts/"+resolved,editor,Map.of("status","RESOLVED")).get("status").asText());
        send(200,"PATCH","/conflicts/"+dismissed,owner,Map.of("status","DISMISSED"));
        send(409,"PATCH","/conflicts/"+resolved,owner,Map.of("status","DISMISSED"));
        send(409,"PATCH","/conflicts/"+dismissed,owner,Map.of("status","DISMISSED"));
        assertEquals(1,send(200,"GET","/workspaces/"+workspace+"/conflicts?status=RESOLVED",viewer,null).get("totalElements").asInt());
        assertEquals(0,send(200,"GET","/workspaces/"+workspace+"/conflicts?status=OPEN",viewer,null).get("totalElements").asInt());
    }
    @Test void fileVisibilityFiltersConflictAndExecutionHistory() throws Exception {
        UUID source=file("source.py","FILE",null),target=file("target.py","FILE",null);
        UUID a=alert(source,target,ConflictAlert.Status.OPEN);job(target,ExecutionJob.Status.SUCCEEDED);
        UUID j=job(source,ExecutionJob.Status.SUCCEEDED);
        send(204,"DELETE","/files/"+target,editor,null);
        assertEquals(0,send(200,"GET","/workspaces/"+workspace+"/conflicts",owner,null).get("totalElements").asInt());
        send(404,"PATCH","/conflicts/"+a,owner,Map.of("status","RESOLVED"));
        assertEquals(1,send(200,"GET","/workspaces/"+workspace+"/executions",owner,null).get("totalElements").asInt());
        send(204,"DELETE","/files/"+source,editor,null);send(404,"GET","/executions/"+j,owner,null);
    }
    @Test void executionResultsAreWorkspaceVisibleWithoutWorkerOrSourceFields() throws Exception {
        UUID file=file("run.py","FILE",null),success=job(file,ExecutionJob.Status.SUCCEEDED);job(file,ExecutionJob.Status.FAILED);
        for (Session member:List.of(owner,editor,viewer)) {
            JsonNode history=send(200,"GET","/workspaces/"+workspace+"/executions?status=SUCCEEDED",member,null);
            assertEquals(1,history.get("totalElements").asInt());
            JsonNode result=send(200,"GET","/executions/"+success,member,null);
            assertEquals("test stdout",result.get("stdout").asText());assertEquals("test stderr",result.get("stderr").asText());
            for (JsonNode view:List.of(history.get("content").get(0),result))
                for (String field:List.of("sourceBundle","sourceHash","stdin","leaseToken","leaseUntil","attempts","nextAttemptAt","lastDispatchedAt"))
                    assertFalse(view.has(field),"Internal field leaked: "+field);
        }
        send(404,"GET","/executions/"+success,outsider,null);
    }
    @Test void archivedWorkspacesKeepReadsButRejectSupportingWrites() throws Exception {
        UUID file=file("archived.py","FILE",null),owned=conversation(editor,"Keep history"),a=alert(file,null,ConflictAlert.Status.OPEN),j=job(file,ExecutionJob.Status.SUCCEEDED);
        snapshot(file,"Before archive");message(owned,"existing message",Instant.now());
        send(204,"DELETE","/workspaces/"+workspace,owner,null);
        for (String path:List.of("/files/"+file+"/snapshots","/workspaces/"+workspace+"/conflicts","/workspaces/"+workspace+"/executions","/executions/"+j))
            send(200,"GET",path,viewer,null);
        send(200,"GET","/ai/conversations/"+owned+"/messages",editor,null);
        send(409,"POST","/workspaces/"+workspace+"/ai/conversations",owner,Map.of("title","No new metadata"));
        send(409,"DELETE","/ai/conversations/"+owned,editor,null);
        send(409,"PATCH","/conflicts/"+a,editor,Map.of("status","RESOLVED"));
        assertEquals(ConflictAlert.Status.OPEN,alerts.findById(a).orElseThrow().status);
    }
    @Test void crossWorkspaceIdsAndListsAreIsolated() throws Exception {
        UUID f=file("local.py","FILE",null),j=job(f,ExecutionJob.Status.SUCCEEDED);alert(f,null,ConflictAlert.Status.OPEN);
        UUID other=id(send(201,"POST","/workspaces",outsider,Map.of("name","Other workspace")));
        for (String suffix:List.of("/ai/conversations","/conflicts","/executions")) {
            send(404,"GET","/workspaces/"+workspace+suffix,outsider,null);
            assertEquals(0,send(200,"GET","/workspaces/"+other+suffix,outsider,null).get("totalElements").asInt());
            send(404,"GET","/workspaces/"+other+suffix,owner,null);
        }
        send(404,"GET","/executions/"+j,outsider,null);
        send(404,"POST","/workspaces/"+other+"/ai/conversations",owner,Map.of("title","Wrong workspace"));
    }
    @Test void paginationValidationAndHistoryOrdering() throws Exception {
        UUID f=file("paged.py","FILE",null),c=conversation(editor,"History");
        message(c,"first",Instant.parse("2026-01-01T00:00:00Z"));message(c,"second",Instant.parse("2026-01-01T00:00:01Z"));
        snapshot(f,"one");snapshot(f,"two");alert(f,null,ConflictAlert.Status.OPEN);alert(f,null,ConflictAlert.Status.OPEN);
        job(f,ExecutionJob.Status.SUCCEEDED);job(f,ExecutionJob.Status.SUCCEEDED);conversation(editor,"Second conversation");
        List<String> paths=List.of("/files/"+f+"/snapshots","/workspaces/"+workspace+"/ai/conversations",
            "/ai/conversations/"+c+"/messages","/workspaces/"+workspace+"/conflicts","/workspaces/"+workspace+"/executions");
        for (String path:paths) {
            JsonNode page=send(200,"GET",path+"?page=1&size=1",editor,null);
            assertEquals(1,page.get("content").size());assertEquals(2,page.get("totalElements").asInt());assertEquals(2,page.get("totalPages").asInt());
            send(400,"GET",path+"?size=101",editor,null);send(400,"GET",path+"?page=-1",editor,null);
            assertTrue(send(200,"GET",path+"?page=10",editor,null).get("content").isEmpty());
        }
        assertEquals("second",send(200,"GET","/ai/conversations/"+c+"/messages?page=1&size=1",editor,null).get("content").get(0).get("content").asText());
        send(400,"POST","/workspaces/"+workspace+"/ai/conversations",editor,Map.of("title"," "));
        send(400,"POST","/workspaces/"+workspace+"/ai/conversations",editor,Map.of("title","a".repeat(256)));
        send(400,"POST","/workspaces/"+workspace+"/ai/conversations",editor,Map.of("title","Valid","userId",owner.id()));
        send(400,"GET","/workspaces/"+workspace+"/conflicts?status=UNKNOWN",owner,null);
        send(400,"GET","/workspaces/"+workspace+"/executions?status=UNKNOWN",owner,null);
        UUID a=alert(f,null,ConflictAlert.Status.OPEN);
        for (Object patch:List.of(Map.of("status","UNKNOWN"),Map.of("status",0),Map.of(),json.createObjectNode().putNull("status")))
            send(400,"PATCH","/conflicts/"+a,editor,patch);
    }
    @Test void allEightMappingsRoundTripWithoutEngineInitialization() throws Exception {
        UUID f=file("mapped.py","FILE",null);
        var document=new Document();document.fileId=f;document.headRevision=0;document.checkpointRevision=0;
        document.checkpointState=new byte[]{0,0};document.headContent="";document.updatedAt=Instant.now();
        documents.saveAndFlush(document);
        assertArrayEquals(new byte[]{0,0},documents.findById(f).orElseThrow().checkpointState);
        var update=new DocumentUpdate();update.id=new DocumentUpdateId(f,1);update.operationId=UUID.randomUUID();
        update.actorUserId=editor.id();update.origin=DocumentUpdate.Origin.USER;update.updateData=new byte[]{0,0};update.createdAt=Instant.now();
        updates.saveAndFlush(update);assertArrayEquals(update.updateData,updates.findById(update.id).orElseThrow().updateData);
        UUID s=snapshot(f,"Mapping fixture"),c=conversation(editor,"Mapping fixture"),m=message(c,"Fixture",Instant.now());
        var suggestion=new AiSuggestion();suggestion.id=UUID.randomUUID();suggestion.workspaceId=workspace;suggestion.fileId=f;
        suggestion.requestedBy=editor.id();suggestion.baseRevision=0;suggestion.patch=json.createObjectNode().put("fixture",true);
        suggestion.explanation="Test fixture only";suggestion.status=AiSuggestion.Status.PENDING;suggestion.createdAt=Instant.now();
        suggestions.saveAndFlush(suggestion);
        assertEquals(suggestion.patch,suggestions.findById(suggestion.id).orElseThrow().patch);
        assertTrue(snapshots.existsById(s));assertTrue(conversations.existsById(c));assertTrue(messages.findById(m).orElseThrow().sources.isArray());
        assertTrue(alerts.existsById(alert(f,null,ConflictAlert.Status.OPEN)));
        UUID j=job(f,ExecutionJob.Status.SUCCEEDED);assertTrue(jobs.findById(j).orElseThrow().sourceBundle.has("fixture"));
    }
    @Test void constraintsRejectInvalidReferencesStatusesRevisionsAndUpdateRewrites() throws Exception {
        UUID f=file("constraints.py","FILE",null),folder=file("folder","FOLDER",null),c=conversation(editor,"Constraints");
        UUID m=message(c,"Fixture",Instant.now()),a=alert(f,null,ConflictAlert.Status.OPEN),j=job(f,ExecutionJob.Status.SUCCEEDED);
        var document=new Document();document.fileId=f;document.checkpointState=new byte[]{0,0};document.headContent="";document.updatedAt=Instant.now();documents.saveAndFlush(document);
        assertThrows(DataIntegrityViolationException.class,() -> jdbc.update("insert into documents(file_id,checkpoint_state,head_content) values (?,?,?)",folder,new byte[]{0,0},""));
        assertThrows(DataIntegrityViolationException.class,() -> jdbc.update("update documents set checkpoint_revision=1 where file_id=?",f));
        assertThrows(DataIntegrityViolationException.class,() -> jdbc.update("update workspace_files set type='FOLDER' where id=?",f));
        UUID operation=UUID.randomUUID();
        jdbc.update("insert into document_updates(file_id,revision,operation_id,actor_user_id,origin,update_data) values (?,1,?,?,'USER',?)",f,operation,editor.id(),new byte[]{0,0});
        assertThrows(DataIntegrityViolationException.class,() -> jdbc.update("insert into document_updates(file_id,revision,operation_id,actor_user_id,origin,update_data) values (?,2,?,?,'USER',?)",f,operation,editor.id(),new byte[]{0,0}));
        assertThrows(DataIntegrityViolationException.class,() -> jdbc.update("update document_updates set origin='AI' where file_id=?",f));
        assertThrows(DataIntegrityViolationException.class,() -> jdbc.update("update ai_messages set status='INVALID' where id=?",m));
        assertThrows(DataIntegrityViolationException.class,() -> jdbc.update("update ai_messages set conversation_id=? where id=?",UUID.randomUUID(),m));
        assertThrows(DataIntegrityViolationException.class,() -> jdbc.update("update conflict_alerts set status='INVALID' where id=?",a));
        assertThrows(DataIntegrityViolationException.class,() -> jdbc.update("update execution_jobs set status='INVALID' where id=?",j));
        assertThrows(DataIntegrityViolationException.class,() -> jdbc.update("update execution_jobs set stdout=? where id=?","a".repeat(65537),j));
        assertThrows(DataIntegrityViolationException.class,() -> jdbc.update("update execution_jobs set source_bundle=CAST(? AS jsonb) where id=?","{\"data\":\""+"a".repeat(1048576)+"\"}",j));
        UUID foreign=id(send(201,"POST","/workspaces",outsider,Map.of("name","Other")));
        UUID foreignFile=id(send(201,"POST","/workspaces/"+foreign+"/files",outsider,Map.of("name","foreign.py","type","FILE")));
        assertThrows(DataIntegrityViolationException.class,() -> jdbc.update("update conflict_alerts set source_file_id=? where id=?",foreignFile,a));
        assertThrows(DataIntegrityViolationException.class,() -> jdbc.update("update conflict_alerts set target_file_id=?,target_revision=0 where id=?",foreignFile,a));
        assertThrows(DataIntegrityViolationException.class,() -> jdbc.update("update execution_jobs set entry_file_id=? where id=?",foreignFile,j));
        var suggestion=new AiSuggestion();suggestion.id=UUID.randomUUID();suggestion.workspaceId=workspace;suggestion.fileId=f;suggestion.requestedBy=owner.id();
        suggestion.baseRevision=0;suggestion.patch=json.createObjectNode();suggestion.explanation="fixture";suggestion.status=AiSuggestion.Status.PENDING;suggestion.createdAt=Instant.now();suggestions.saveAndFlush(suggestion);
        assertThrows(DataIntegrityViolationException.class,() -> jdbc.update("update ai_suggestions set file_id=? where id=?",foreignFile,suggestion.id));
        assertThrows(DataIntegrityViolationException.class,() -> jdbc.update("update ai_suggestions set status='INVALID' where id=?",suggestion.id));
    }
    @Test void migrationPreservesAllPhase1TablesAndAddsExactlyEight() throws Exception {
        try (var old=new PostgreSQLContainer<>("postgres:17.7").withDatabaseName("phase1_upgrade")
                .withUsername("codemesh").withPassword("test-only-password")) {
            old.start();
            var dataSource=new DriverManagerDataSource(old.getJdbcUrl(),old.getUsername(),old.getPassword());
            var upgrade=new JdbcTemplate(dataSource);
            Flyway.configure().dataSource(dataSource).locations("classpath:db/migration").target("1").cleanDisabled(true).load().migrate();
            UUID u=UUID.randomUUID(),w=UUID.randomUUID(),f=UUID.randomUUID(),t=UUID.randomUUID();
            upgrade.update("insert into users(id,username,email,password_hash) values (?,'preserved','preserved@example.test','fixture')",u);
            upgrade.update("insert into workspaces(id,name,created_by) values (?,'Preserved',?)",w,u);
            upgrade.update("insert into workspace_members(workspace_id,user_id,role) values (?,?,'OWNER')",w,u);
            upgrade.update("insert into workspace_files(id,workspace_id,name,type) values (?,?,'preserved.py','FILE')",f,w);
            upgrade.update("insert into tasks(id,workspace_id,title,created_by) values (?,?,'Preserved task',?)",t,w,u);
            upgrade.update("insert into task_files(workspace_id,task_id,file_id) values (?,?,?)",w,t,f);
            var migrated=Flyway.configure().dataSource(dataSource).locations("classpath:db/migration").cleanDisabled(true).load();
            migrated.migrate();
            assertEquals(2,migrated.info().applied().length);
            assertEquals(0,migrated.migrate().migrationsExecuted);
            for (String table:List.of("users","workspaces","workspace_members","workspace_files","tasks","task_files"))
                assertEquals(1,upgrade.queryForObject("select count(*) from "+table,Integer.class));
            assertEquals("Preserved",upgrade.queryForObject("select name from workspaces where id=?",String.class,w));
            assertEquals(14,upgrade.queryForObject("select count(*) from information_schema.tables where table_schema='public' and table_type='BASE TABLE' and table_name<>'flyway_schema_history'",Integer.class));
            assertNull(upgrade.queryForObject("select to_regclass('public.code_embeddings')::text",String.class));
            for (String table:List.of("documents","document_updates","document_snapshots","ai_conversations","ai_messages","ai_suggestions","conflict_alerts","execution_jobs"))
                assertEquals(0,upgrade.queryForObject("select count(*) from "+table,Integer.class));
        }
    }
    @Test void legacySchemaRequiresExplicitBaselineAndPreservesData() throws Exception {
        try (var legacy=new PostgreSQLContainer<>("postgres:17.7").withDatabaseName("legacy_adoption")
                .withUsername("codemesh").withPassword("test-only-password")) {
            legacy.start();
            var source=new DriverManagerDataSource(legacy.getJdbcUrl(),legacy.getUsername(),legacy.getPassword());
            var legacyJdbc=new JdbcTemplate(source);
            Flyway.configure().dataSource(source).locations("classpath:db/migration").target("1").cleanDisabled(true).load().migrate();
            legacyJdbc.update("insert into users(id,username,email,password_hash) values (?,'legacy','legacy@example.test','fixture')",UUID.randomUUID());
            // Test-only simulation of a pre-Flyway V1 schema. Never drop history in production.
            legacyJdbc.execute("DROP TABLE flyway_schema_history");
            var guarded=Flyway.configure().dataSource(source).locations("classpath:db/migration").baselineOnMigrate(false).cleanDisabled(true).load();
            assertThrows(FlywayException.class,guarded::migrate);
            var adopted=Flyway.configure().dataSource(source).locations("classpath:db/migration")
                .baselineOnMigrate(true).baselineVersion("1").cleanDisabled(true).load();
            adopted.migrate();
            assertEquals("legacy",legacyJdbc.queryForObject("select username from users where email='legacy@example.test'",String.class));
            assertNotNull(legacyJdbc.queryForObject("select to_regclass('public.documents')::text",String.class));
            assertEquals("2",adopted.info().current().getVersion().getVersion());
            assertThrows(FlywayException.class,adopted::clean);
        }
    }
    @Test void optionalPostgresSeedIsRepeatableAndKeepsEngineTablesEmpty() throws Exception {
        String seed=new ClassPathResource("db/seed/001_local_demo.sql").getContentAsString(StandardCharsets.UTF_8);
        int historyBefore=jdbc.queryForObject("select count(*) from flyway_schema_history",Integer.class);
        jdbc.execute(seed);jdbc.execute(seed);
        assertEquals(historyBefore,jdbc.queryForObject("select count(*) from flyway_schema_history",Integer.class));
        assertEquals(3,jdbc.queryForObject("select count(*) from users where username like 'demo_%'",Integer.class));
        assertTrue(passwords.matches("password",jdbc.queryForObject("select password_hash from users where username='demo_owner'",String.class)));
        assertEquals(1,jdbc.queryForObject("select count(*) from workspaces where id='20000000-0000-4000-8000-000000000001'",Integer.class));
        assertEquals(3,jdbc.queryForObject("select count(*) from tasks where workspace_id='20000000-0000-4000-8000-000000000001'",Integer.class));
        assertEquals(0,documents.count());assertEquals(0,updates.count());assertEquals(0,snapshots.count());assertEquals(0,conversations.count());
        assertEquals(0,messages.count());assertEquals(0,suggestions.count());assertEquals(0,alerts.count());assertEquals(0,jobs.count());
        assertEquals("Demo",jdbc.queryForObject("select name from workspaces where id=?",String.class,workspace));
    }
    @Test void openApiContainsNineSupportingOperationsAndNoEngineWrites() throws Exception {
        JsonNode paths=json.readTree(mvc.perform(MockMvcRequestBuilders.get("/v3/api-docs")).andReturn().getResponse().getContentAsString()).get("paths");
        for (String path:List.of("/api/v1/files/{fid}/snapshots","/api/v1/workspaces/{wid}/ai/conversations",
                "/api/v1/ai/conversations/{cid}/messages","/api/v1/workspaces/{wid}/conflicts",
                "/api/v1/workspaces/{wid}/executions","/api/v1/executions/{eid}")) assertTrue(paths.path(path).has("get"));
        assertTrue(paths.path("/api/v1/workspaces/{wid}/ai/conversations").has("post"));
        assertTrue(paths.path("/api/v1/ai/conversations/{cid}").has("delete"));
        assertTrue(paths.path("/api/v1/conflicts/{aid}").has("patch"));
        assertTrue(paths.path("/api/v1/files/{fid}/snapshots").has("post"));
        assertFalse(paths.path("/api/v1/ai/conversations/{cid}/messages").has("post"));
        assertFalse(paths.path("/api/v1/workspaces/{wid}/executions").has("post"));
        assertFalse(paths.has("/api/v1/ai/suggestions/{sid}/apply"));assertFalse(paths.has("/api/v1/executions/{eid}/cancel"));
    }
}
