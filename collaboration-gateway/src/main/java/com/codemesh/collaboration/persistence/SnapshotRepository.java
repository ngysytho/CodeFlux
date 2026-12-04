package com.codemesh.collaboration.persistence;
import java.time.Instant;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import com.codemesh.collaboration.websocket.GatewayException;
@Repository
public class SnapshotRepository {
    public record Snapshot(UUID id,UUID fileId,long revision,String content,String label,UUID createdBy,Instant createdAt) {}
    private final JdbcTemplate jdbc;
    public SnapshotRepository(JdbcTemplate jdbc){this.jdbc=jdbc;}
    public Snapshot create(UUID file,long revision,String text,String label,UUID actor) {
        UUID id=UUID.randomUUID();
        jdbc.update("INSERT INTO document_snapshots(id,file_id,revision,content,label,created_by) VALUES (?,?,?,?,?,?)",id,file,revision,text,label,actor);
        return get(file,id);
    }
    public Snapshot get(UUID file,UUID id) {
        return jdbc.query("SELECT id,file_id,revision,content,label,created_by,created_at FROM document_snapshots WHERE id=? AND file_id=?",
            (rs,n)->new Snapshot(rs.getObject(1,UUID.class),rs.getObject(2,UUID.class),rs.getLong(3),rs.getString(4),rs.getString(5),rs.getObject(6,UUID.class),rs.getTimestamp(7).toInstant()),id,file)
            .stream().findFirst().orElseThrow(()->new GatewayException("NOT_FOUND",404));
    }
}
