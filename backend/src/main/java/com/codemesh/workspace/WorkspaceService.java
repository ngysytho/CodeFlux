package com.codemesh.workspace;
import com.codemesh.auth.*;
import com.codemesh.common.PageResponse;
import com.codemesh.common.error.ApiException;
import com.codemesh.file.FileRepository;
import com.codemesh.task.TaskRepository;
import java.time.Instant;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
@Service
@Transactional(timeout=10)
public class WorkspaceService {
    private final WorkspaceRepository workspaces;
    private final MembershipRepository members;
    private final UserRepository users;
    private final WorkspaceAccess access;
    private final FileRepository files;
    private final TaskRepository tasks;
    public WorkspaceService(WorkspaceRepository workspaces,MembershipRepository members,UserRepository users,
            WorkspaceAccess access,FileRepository files,TaskRepository tasks) {
        this.workspaces=workspaces;this.members=members;this.users=users;this.access=access;this.files=files;this.tasks=tasks;
    }
    public WorkspaceDtos.View create(UUID user,WorkspaceDtos.Create body) {
        if (!users.existsById(user)) throw ApiException.notFound();
        Workspace w=workspaces.saveAndFlush(new Workspace(body.name().strip(),body.description(),user));
        members.saveAndFlush(new Membership(w.id,user,Membership.Role.OWNER));
        return WorkspaceDtos.View.from(w);
    }
    @Transactional(readOnly=true)
    public PageResponse<WorkspaceDtos.View> list(UUID user,int page,int size) {
        return PageResponse.from(workspaces.findForUser(user,PageResponse.request(page,size)),WorkspaceDtos.View::from);
    }
    @Transactional(readOnly=true)
    public WorkspaceDtos.View get(UUID user,UUID workspace) { return WorkspaceDtos.View.from(access.read(workspace,user)); }
    public WorkspaceDtos.View update(UUID user,UUID workspace,WorkspaceDtos.Update body) {
        Workspace w=access.write(workspace,user,true);
        if (body.name!=null) {
            if (body.name.isBlank()) throw ApiException.badRequest("Workspace name must not be blank");
            w.name=body.name.strip();
        }
        if (body.descriptionPresent) w.description=body.description;
        w.updatedAt=Instant.now();
        return WorkspaceDtos.View.from(w);
    }
    public void archive(UUID user,UUID workspace) {
        Workspace w=access.write(workspace,user,true);w.status=Workspace.Status.ARCHIVED;w.updatedAt=Instant.now();
    }
    @Transactional(readOnly=true)
    public PageResponse<WorkspaceDtos.MemberView> members(UUID user,UUID workspace,int page,int size) {
        access.read(workspace,user);
        return PageResponse.from(members.findByIdWorkspaceIdOrderByJoinedAtAscIdUserIdAsc(workspace,PageResponse.request(page,size)),WorkspaceDtos.MemberView::from);
    }
    public WorkspaceDtos.MemberView addMember(UUID user,UUID workspace,WorkspaceDtos.AddMember body) {
        access.write(workspace,user,true);nonOwner(body.role());
        User target=users.findByUsername(AuthService.normalize(body.username())).orElseThrow(ApiException::notFound);
        if (members.existsById(new MemberId(workspace,target.id))) throw ApiException.conflict("User is already a member");
        return WorkspaceDtos.MemberView.from(members.saveAndFlush(new Membership(workspace,target.id,body.role())));
    }
    public WorkspaceDtos.MemberView changeRole(UUID user,UUID workspace,UUID target,WorkspaceDtos.ChangeRole body) {
        access.write(workspace,user,true);nonOwner(body.role());
        Membership m=members.findById(new MemberId(workspace,target)).orElseThrow(ApiException::notFound);
        nonOwner(m.role);m.role=body.role();
        return WorkspaceDtos.MemberView.from(m);
    }
    public void removeMember(UUID user,UUID workspace,UUID target) {
        access.write(workspace,user,true);
        Membership m=members.findById(new MemberId(workspace,target)).orElseThrow(ApiException::notFound);
        nonOwner(m.role);
        Instant now=Instant.now();
        files.clearAssignee(workspace,target,now);tasks.clearAssignee(workspace,target,now);
        members.delete(m);members.flush();
    }
    private void nonOwner(Membership.Role role) {
        if (role==Membership.Role.OWNER) throw ApiException.conflict("Owner cannot be added, transferred, removed or demoted");
    }
}
