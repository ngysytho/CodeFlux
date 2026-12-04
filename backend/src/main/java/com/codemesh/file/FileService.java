package com.codemesh.file;
import com.codemesh.common.PageResponse;
import com.codemesh.common.error.ApiException;
import com.codemesh.task.TaskFileRepository;
import com.codemesh.workspace.WorkspaceAccess;
import java.time.Instant;
import java.util.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
@Service @Transactional(timeout=10)
public class FileService {
    private final FileRepository files;
    private final TaskFileRepository links;
    private final WorkspaceAccess access;
    public FileService(FileRepository files,TaskFileRepository links,WorkspaceAccess access) {
        this.files=files;this.links=links;this.access=access;
    }
    @Transactional(readOnly=true)
    public PageResponse<FileDtos.View> list(UUID user,UUID workspace,String parent,int page,int size) {
        access.read(workspace,user);
        var pageable=PageResponse.request(page,size);
        if (parent==null) return PageResponse.from(files.findByWorkspaceIdAndDeletedAtIsNullOrderByNameAscIdAsc(workspace,pageable),FileDtos.View::from);
        if (parent.equals("root")) return PageResponse.from(files.findByWorkspaceIdAndParentIdIsNullAndDeletedAtIsNullOrderByNameAscIdAsc(workspace,pageable),FileDtos.View::from);
        UUID parentId;
        try { parentId=UUID.fromString(parent); } catch (IllegalArgumentException ex) { throw ApiException.badRequest("parentId must be a UUID or root"); }
        parent(workspace,parentId,null);
        return PageResponse.from(files.findByWorkspaceIdAndParentIdAndDeletedAtIsNullOrderByNameAscIdAsc(workspace,parentId,pageable),FileDtos.View::from);
    }
    @Transactional(readOnly=true)
    public FileDtos.View get(UUID user,UUID id) {
        UUID workspace=files.workspaceOf(id).orElseThrow(ApiException::notFound);
        access.read(workspace,user);return FileDtos.View.from(active(workspace,id));
    }
    public FileDtos.View create(UUID user,UUID workspace,FileDtos.Create body) {
        access.write(workspace,user,false);
        validateName(body.name());parent(workspace,body.parentId(),null);access.assignee(workspace,body.assignedTo());
        language(body.type(),body.language());
        WorkspaceFile f=new WorkspaceFile(workspace,body.name(),body.parentId(),body.type(),body.language(),body.assignedTo());
        return FileDtos.View.from(files.saveAndFlush(f));
    }
    public FileDtos.View update(UUID user,UUID id,FileDtos.Update body) {
        UUID workspace=files.workspaceOf(id).orElseThrow(ApiException::notFound);
        access.write(workspace,user,false);
        WorkspaceFile f=active(workspace,id);
        if (body.name!=null) { validateName(body.name);f.name=body.name; }
        if (body.parentPresent) { parent(workspace,body.parentId,id);f.parentId=body.parentId; }
        if (body.languagePresent) { language(f.type,body.language);f.language=body.language; }
        if (body.assigneePresent) { access.assignee(workspace,body.assignedTo);f.assignedTo=body.assignedTo; }
        f.updatedAt=Instant.now();files.flush();
        return FileDtos.View.from(f);
    }
    public void delete(UUID user,UUID id) {
        UUID workspace=files.workspaceOf(id).orElseThrow(ApiException::notFound);
        access.write(workspace,user,false);
        WorkspaceFile f=active(workspace,id);
        if (f.type==WorkspaceFile.Type.FOLDER && files.existsByWorkspaceIdAndParentIdAndDeletedAtIsNull(workspace,id))
            throw ApiException.conflict("Folder is not empty");
        links.deleteForFile(workspace,id);
        f.deletedAt=Instant.now();f.updatedAt=f.deletedAt;files.flush();
    }
    private WorkspaceFile active(UUID workspace,UUID id) {
        return files.findByIdAndWorkspaceIdAndDeletedAtIsNull(id,workspace).orElseThrow(ApiException::notFound);
    }
    private void parent(UUID workspace,UUID parentId,UUID movingId) {
        Set<UUID> visited=new HashSet<>();
        UUID cursor=parentId;
        while (cursor!=null) {
            if (cursor.equals(movingId) || !visited.add(cursor)) throw ApiException.conflict("Folder move would create a cycle");
            WorkspaceFile p=files.findByIdAndWorkspaceIdAndDeletedAtIsNull(cursor,workspace)
                .orElseThrow(() -> ApiException.badRequest("Parent must be an active folder in this workspace"));
            if (p.type!=WorkspaceFile.Type.FOLDER) throw ApiException.badRequest("Parent must be a folder");
            cursor=p.parentId;
        }
    }
    private void validateName(String name) {
        if (name.isBlank() || name.equals(".") || name.contains("..") || name.contains("/") || name.contains("\\")
                || name.chars().anyMatch(Character::isISOControl))
            throw ApiException.badRequest("File name contains separators or traversal sequences");
    }
    private void language(WorkspaceFile.Type type,String value) {
        if (type==WorkspaceFile.Type.FOLDER && value!=null) throw ApiException.badRequest("Folders cannot have a language");
    }
}
