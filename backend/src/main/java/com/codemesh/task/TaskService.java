package com.codemesh.task;
import com.codemesh.common.PageResponse;
import com.codemesh.common.error.ApiException;
import com.codemesh.file.*;
import com.codemesh.workspace.WorkspaceAccess;
import java.time.Instant;
import java.util.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
@Service @Transactional(timeout=10)
public class TaskService {
    private final TaskRepository tasks;
    private final TaskFileRepository links;
    private final FileRepository files;
    private final WorkspaceAccess access;
    public TaskService(TaskRepository tasks,TaskFileRepository links,FileRepository files,WorkspaceAccess access) {
        this.tasks=tasks;this.links=links;this.files=files;this.access=access;
    }
    @Transactional(readOnly=true)
    public PageResponse<TaskDtos.View> list(UUID user,UUID workspace,Task.Status status,UUID assignee,int page,int size) {
        access.read(workspace,user);
        return PageResponse.from(tasks.list(workspace,status,assignee,PageResponse.request(page,size)),this::view);
    }
    @Transactional(readOnly=true)
    public TaskDtos.View get(UUID user,UUID id) {
        UUID workspace=tasks.workspaceOf(id).orElseThrow(ApiException::notFound);
        access.read(workspace,user);return view(active(workspace,id));
    }
    public TaskDtos.View create(UUID user,UUID workspace,TaskDtos.Create body) {
        access.write(workspace,user,false);access.assignee(workspace,body.assignedTo());
        List<UUID> fileIds=validateFiles(workspace,body.fileIds());
        Task t=tasks.saveAndFlush(new Task(workspace,body.title().strip(),body.description(),body.assignedTo(),
            body.status()==null ? Task.Status.TODO : body.status(),user));
        replaceFiles(t,fileIds);return view(t);
    }
    public TaskDtos.View update(UUID user,UUID id,TaskDtos.Update body) {
        UUID workspace=tasks.workspaceOf(id).orElseThrow(ApiException::notFound);
        access.write(workspace,user,false);Task t=active(workspace,id);
        if (body.title!=null) {
            if (body.title.isBlank()) throw ApiException.badRequest("Task title must not be blank");
            t.title=body.title.strip();
        }
        if (body.descriptionPresent) t.description=body.description;
        if (body.assigneePresent) { access.assignee(workspace,body.assignedTo);t.assignedTo=body.assignedTo; }
        if (body.status!=null) t.status=body.status;
        if (body.fileIds!=null) replaceFiles(t,validateFiles(workspace,body.fileIds));
        t.updatedAt=Instant.now();tasks.flush();return view(t);
    }
    public void delete(UUID user,UUID id) {
        UUID workspace=tasks.workspaceOf(id).orElseThrow(ApiException::notFound);
        access.write(workspace,user,false);Task t=active(workspace,id);
        links.deleteForTask(workspace,id);tasks.delete(t);tasks.flush();
    }
    private Task active(UUID workspace,UUID id) { return tasks.findByIdAndWorkspaceId(id,workspace).orElseThrow(ApiException::notFound); }
    private TaskDtos.View view(Task t) { return TaskDtos.View.from(t,links.fileIds(t.workspaceId,t.id)); }
    private List<UUID> validateFiles(UUID workspace,List<UUID> fileIds) {
        if (fileIds==null) return List.of();
        if (new HashSet<>(fileIds).size()!=fileIds.size()) throw ApiException.badRequest("Duplicate file IDs");
        for (UUID id:fileIds) {
            WorkspaceFile f=files.findByIdAndWorkspaceIdAndDeletedAtIsNull(id,workspace)
                .orElseThrow(() -> ApiException.badRequest("Related file must be active and belong to this workspace"));
            if (f.type!=WorkspaceFile.Type.FILE) throw ApiException.badRequest("Tasks may reference FILE records only");
        }
        return fileIds;
    }
    private void replaceFiles(Task task,List<UUID> fileIds) {
        links.deleteForTask(task.workspaceId,task.id);
        links.saveAllAndFlush(fileIds.stream().map(f -> new TaskFile(task.workspaceId,task.id,f)).toList());
    }
}
