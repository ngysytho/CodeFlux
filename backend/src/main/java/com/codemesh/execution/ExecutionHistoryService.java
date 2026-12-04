package com.codemesh.execution;
import com.codemesh.common.PageResponse;
import com.codemesh.common.error.ApiException;
import com.codemesh.file.WorkspaceFile;
import com.codemesh.workspace.WorkspaceAccess;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
@Service @Transactional(readOnly=true)
public class ExecutionHistoryService {
    private final ExecutionJobRepository jobs;
    private final WorkspaceAccess access;
    public ExecutionHistoryService(ExecutionJobRepository jobs,WorkspaceAccess access) { this.jobs=jobs;this.access=access; }
    public PageResponse<ExecutionDtos.Summary> list(UUID user,UUID workspace,ExecutionJob.Status status,int page,int size) {
        access.read(workspace,user);
        return PageResponse.from(jobs.listVisible(workspace,status,WorkspaceFile.Type.FILE,PageResponse.request(page,size)),ExecutionDtos.Summary::from);
    }
    public ExecutionDtos.Result get(UUID user,UUID id) {
        UUID workspace=jobs.workspaceOf(id).orElseThrow(ApiException::notFound);
        access.read(workspace,user);
        return ExecutionDtos.Result.from(jobs.findVisible(id,workspace,WorkspaceFile.Type.FILE).orElseThrow(ApiException::notFound));
    }
}
