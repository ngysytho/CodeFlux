package com.codemesh.workspace;
import com.codemesh.common.error.ApiException;
import java.util.UUID;
import org.springframework.stereotype.Component;
/** Call inside the service transaction. All scoped writes acquire this workspace lock first. */
@Component
public class WorkspaceAccess {
    private final WorkspaceRepository workspaces;
    private final MembershipRepository members;
    public WorkspaceAccess(WorkspaceRepository workspaces,MembershipRepository members) {
        this.workspaces=workspaces;this.members=members;
    }
    public Membership requireMember(UUID workspace,UUID user) {
        return members.findById(new MemberId(workspace,user)).orElseThrow(ApiException::notFound);
    }
    public Workspace read(UUID workspace,UUID user) {
        requireMember(workspace,user);
        return workspaces.findById(workspace).orElseThrow(ApiException::notFound);
    }
    public Workspace write(UUID workspace,UUID user,boolean ownerOnly) {
        Workspace w=workspaces.lockById(workspace).orElseThrow(ApiException::notFound);
        Membership m=requireMember(workspace,user);
        if (ownerOnly ? m.role!=Membership.Role.OWNER : m.role==Membership.Role.VIEWER) throw ApiException.forbidden();
        if (w.status==Workspace.Status.ARCHIVED) throw ApiException.conflict("Workspace is archived");
        return w;
    }
    public void assignee(UUID workspace,UUID user) {
        if (user!=null && !members.existsById(new MemberId(workspace,user)))
            throw ApiException.badRequest("Assignee must be a workspace member");
    }
}
