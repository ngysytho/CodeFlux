package com.codemesh.collaboration.auth;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import com.codemesh.collaboration.websocket.GatewayException;
@Service
public class FileAuthorizationService {
    public record Permission(UUID workspaceId,String role,boolean archived) {public boolean editor(){return !"VIEWER".equals(role)&&!archived;}}
    private final JdbcTemplate jdbc;
    public FileAuthorizationService(JdbcTemplate jdbc){this.jdbc=jdbc;}
    public Permission read(Identity identity,UUID fileId) {
        identity.requireCurrent();
        List<Permission> rows=jdbc.query("""
            SELECT f.workspace_id,m.role,w.status FROM workspace_files f JOIN workspaces w ON w.id=f.workspace_id
            JOIN workspace_members m ON m.workspace_id=w.id AND m.user_id=?
            WHERE f.id=? AND f.type='FILE' AND f.deleted_at IS NULL
            """,(rs,n)->new Permission(rs.getObject(1,UUID.class),rs.getString(2),"ARCHIVED".equals(rs.getString(3))),identity.userId(),fileId);
        if(rows.isEmpty())throw new GatewayException("NOT_FOUND",404);return rows.getFirst();
    }
    /** Must run inside a transaction: shared workspace/membership/file locks precede document FOR UPDATE.
     * Independent files share these locks. Existing MVC workspace FOR UPDATE mutations exclude them. */
    public Permission lock(Identity identity,UUID fileId,boolean write) {
        if(identity!=null)identity.requireCurrent();
        List<UUID> lookup=jdbc.query("SELECT workspace_id FROM workspace_files WHERE id=?",(rs,n)->rs.getObject(1,UUID.class),fileId);
        if(lookup.isEmpty())throw new GatewayException("NOT_FOUND",404);
        UUID workspace=lookup.getFirst();
        String status=jdbc.queryForObject("SELECT status FROM workspaces WHERE id=? FOR SHARE",String.class,workspace);
        String role="OWNER";
        if(identity!=null) {
            List<String> roles=jdbc.query("SELECT role FROM workspace_members WHERE workspace_id=? AND user_id=? FOR SHARE",(rs,n)->rs.getString(1),workspace,identity.userId());
            if(roles.isEmpty())throw new GatewayException("NOT_FOUND",404);role=roles.getFirst();
        }
        List<UUID> visible=jdbc.query("SELECT id FROM workspace_files WHERE id=? AND workspace_id=? AND type='FILE' AND deleted_at IS NULL FOR SHARE",(rs,n)->rs.getObject(1,UUID.class),fileId,workspace);
        if(visible.isEmpty())throw new GatewayException("NOT_FOUND",404);
        if(write && "VIEWER".equals(role))throw new GatewayException("FORBIDDEN",403);
        if((write||identity==null) && "ARCHIVED".equals(status))throw new GatewayException("WORKSPACE_ARCHIVED",409);
        return new Permission(workspace,role,"ARCHIVED".equals(status));
    }
}
