package com.codemesh.ai;
import com.codemesh.common.PageResponse;
import com.codemesh.common.error.ApiException;
import com.codemesh.file.WorkspaceFile;
import com.codemesh.workspace.WorkspaceAccess;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
@Service @Transactional(timeout=10)
public class ConflictService {
    private final ConflictAlertRepository alerts;
    private final WorkspaceAccess access;
    public ConflictService(ConflictAlertRepository alerts,WorkspaceAccess access) { this.alerts=alerts;this.access=access; }
    @Transactional(readOnly=true)
    public PageResponse<ConflictDtos.View> list(UUID user,UUID workspace,ConflictAlert.Status status,int page,int size) {
        access.read(workspace,user);
        return PageResponse.from(alerts.listVisible(workspace,status,WorkspaceFile.Type.FILE,PageResponse.request(page,size)),ConflictDtos.View::from);
    }
    public ConflictDtos.View update(UUID user,UUID id,ConflictDtos.Update body) {
        UUID workspace=alerts.workspaceOf(id).orElseThrow(ApiException::notFound);
        access.write(workspace,user,false);
        ConflictAlert alert=alerts.findVisible(id,workspace,WorkspaceFile.Type.FILE).orElseThrow(ApiException::notFound);
        if (body.status()==ConflictAlert.Status.OPEN) throw ApiException.badRequest("Only RESOLVED or DISMISSED is supported");
        if (alert.status!=ConflictAlert.Status.OPEN) throw ApiException.conflict("Only OPEN alerts may change status");
        alert.status=body.status();alerts.flush();
        return ConflictDtos.View.from(alert);
    }
}
