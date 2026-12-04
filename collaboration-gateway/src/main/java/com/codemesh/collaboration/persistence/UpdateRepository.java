package com.codemesh.collaboration.persistence;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
@Repository
public class UpdateRepository {
    public record Row(long revision,UUID operationId,UUID actor,String origin,byte[] payload) {}
    private final JdbcTemplate jdbc;
    public UpdateRepository(JdbcTemplate jdbc){this.jdbc=jdbc;}
    private static Row row(java.sql.ResultSet rs,int n)throws java.sql.SQLException {
        return new Row(rs.getLong(1),rs.getObject(2,UUID.class),rs.getObject(3,UUID.class),rs.getString(4),rs.getBytes(5));
    }
    public Optional<Row> operation(UUID file,UUID operation) {
        return jdbc.query("SELECT revision,operation_id,actor_user_id,origin,update_data FROM document_updates WHERE file_id=? AND operation_id=?",UpdateRepository::row,file,operation).stream().findFirst();
    }
    public List<Row> range(UUID file,long after,long through,int limit) {
        return jdbc.query("SELECT revision,operation_id,actor_user_id,origin,update_data FROM document_updates WHERE file_id=? AND revision>? AND revision<=? ORDER BY revision LIMIT ?",UpdateRepository::row,file,after,through,limit);
    }
    public long count(UUID file){Long count=jdbc.queryForObject("SELECT count(*) FROM document_updates WHERE file_id=?",Long.class,file);return count==null?0:count;}
    public void insert(UUID file,long revision,UUID operation,UUID actor,String origin,byte[] payload) {
        jdbc.update("INSERT INTO document_updates(file_id,revision,operation_id,actor_user_id,origin,update_data) VALUES (?,?,?,?,?,?)",file,revision,operation,actor,origin,payload);
    }
}
