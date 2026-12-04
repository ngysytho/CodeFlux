package com.codemesh.collaboration.persistence;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
@Repository
public class DocumentRepository {
    public record Row(long head,long checkpoint,byte[] state,String text) {}
    private final JdbcTemplate jdbc;private final io.micrometer.core.instrument.Timer lockTimer;
    public DocumentRepository(JdbcTemplate jdbc,io.micrometer.core.instrument.MeterRegistry metrics){this.jdbc=jdbc;lockTimer=io.micrometer.core.instrument.Timer.builder("collaboration.document.lock").publishPercentiles(.5,.95,.99).register(metrics);}
    public Optional<Row> lock(UUID file) {
        long started=System.nanoTime();try{return jdbc.query("SELECT head_revision,checkpoint_revision,checkpoint_state,head_content FROM documents WHERE file_id=? FOR UPDATE",
            (rs,n)->new Row(rs.getLong(1),rs.getLong(2),rs.getBytes(3),rs.getString(4)),file).stream().findFirst();}finally{lockTimer.record(System.nanoTime()-started,java.util.concurrent.TimeUnit.NANOSECONDS);}
    }
    public void initialize(UUID file,byte[] state) {jdbc.update("INSERT INTO documents(file_id,head_revision,checkpoint_revision,checkpoint_state,head_content) VALUES (?,0,0,?,'') ON CONFLICT(file_id) DO NOTHING",file,state);}
    public void advance(UUID file,long head,String text,byte[] state,boolean checkpoint) {
        if(checkpoint)jdbc.update("UPDATE documents SET head_revision=?,head_content=?,checkpoint_revision=?,checkpoint_state=?,updated_at=CURRENT_TIMESTAMP WHERE file_id=?",head,text,head,state,file);
        else jdbc.update("UPDATE documents SET head_revision=?,head_content=?,updated_at=CURRENT_TIMESTAMP WHERE file_id=?",head,text,file);
    }
    public void checkpoint(UUID file,long revision,byte[] state) {jdbc.update("UPDATE documents SET checkpoint_revision=?,checkpoint_state=? WHERE file_id=? AND checkpoint_revision<=?",revision,state,file,revision);}
    public List<UUID> missingAfter(UUID cursor) {
        return jdbc.query("""
            SELECT f.id FROM workspace_files f JOIN workspaces w ON w.id=f.workspace_id WHERE f.id>? AND f.type='FILE'
            AND f.deleted_at IS NULL AND w.status='ACTIVE' AND NOT EXISTS(SELECT 1 FROM documents d WHERE d.file_id=f.id)
            ORDER BY f.id LIMIT 100
            """,(rs,n)->rs.getObject(1,UUID.class),cursor);
    }
}
