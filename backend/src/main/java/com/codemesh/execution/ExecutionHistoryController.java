package com.codemesh.execution;
import com.codemesh.common.PageResponse;
import io.swagger.v3.oas.annotations.Operation;
import java.util.UUID;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;
@RestController @RequestMapping("/api/v1")
public class ExecutionHistoryController {
    private final ExecutionHistoryService service;
    public ExecutionHistoryController(ExecutionHistoryService service) { this.service=service; }
    @GetMapping("/workspaces/{wid}/executions") @Operation(summary="Read existing workspace execution history; no job submission")
    public PageResponse<ExecutionDtos.Summary> list(@AuthenticationPrincipal Jwt jwt,@PathVariable UUID wid,
            @RequestParam(required=false) ExecutionJob.Status status,@RequestParam(defaultValue="0") int page,@RequestParam(defaultValue="20") int size) {
        return service.list(UUID.fromString(jwt.getSubject()),wid,status,page,size);
    }
    @GetMapping("/executions/{eid}") @Operation(summary="Read an existing shared job result without source or worker internals")
    public ExecutionDtos.Result get(@AuthenticationPrincipal Jwt jwt,@PathVariable UUID eid) { return service.get(UUID.fromString(jwt.getSubject()),eid); }
}
