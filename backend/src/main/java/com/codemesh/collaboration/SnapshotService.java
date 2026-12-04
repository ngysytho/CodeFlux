package com.codemesh.collaboration;
import com.codemesh.common.PageResponse;
import com.codemesh.common.error.ApiException;
import com.codemesh.file.*;
import com.codemesh.workspace.WorkspaceAccess;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
@Service @Transactional(readOnly=true)
public class SnapshotService {
    private final DocumentSnapshotRepository snapshots;
    private final FileRepository files;
    private final WorkspaceAccess access;
    public SnapshotService(DocumentSnapshotRepository snapshots,FileRepository files,WorkspaceAccess access) {
        this.snapshots=snapshots;this.files=files;this.access=access;
    }
    public PageResponse<SnapshotDtos.View> list(UUID user,UUID file,int page,int size) {
        UUID workspace=files.workspaceOf(file).orElseThrow(ApiException::notFound);
        access.read(workspace,user);
        WorkspaceFile metadata=files.findByIdAndWorkspaceIdAndDeletedAtIsNull(file,workspace).orElseThrow(ApiException::notFound);
        if (metadata.type!=WorkspaceFile.Type.FILE) throw ApiException.notFound();
        return PageResponse.from(snapshots.history(workspace,file,WorkspaceFile.Type.FILE,PageResponse.request(page,size)),SnapshotDtos.View::from);
    }
}
