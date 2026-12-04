package com.codemesh.collaboration;
import com.codemesh.common.PageResponse;
import io.swagger.v3.oas.annotations.Operation;
import java.util.UUID;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;
@RestController @RequestMapping("/api/v1/files/{fid}/snapshots")
public class SnapshotController {
    private final SnapshotService service;
    private final GatewaySnapshotClient gateway;
    public SnapshotController(SnapshotService service,GatewaySnapshotClient gateway) { this.service=service;this.gateway=gateway; }
    @GetMapping @Operation(summary="Read existing named snapshot history for an active file")
    public PageResponse<SnapshotDtos.View> list(@AuthenticationPrincipal Jwt jwt,@PathVariable UUID fid,
            @RequestParam(defaultValue="0") int page,@RequestParam(defaultValue="20") int size) {
        return service.list(UUID.fromString(jwt.getSubject()),fid,page,size);
    }
    @PostMapping @ResponseStatus(org.springframework.http.HttpStatus.CREATED)
    @Operation(summary="Capture a named snapshot of committed CRDT text (OWNER/EDITOR)")
    public SnapshotDtos.View create(@AuthenticationPrincipal Jwt jwt,@PathVariable UUID fid,@jakarta.validation.Valid @RequestBody SnapshotDtos.Create body) {
        return gateway.create(jwt,fid,body.label());
    }
    @PostMapping("/{sid}/restore") @Operation(summary="Restore as a new revision-checked CRDT mutation (OWNER/EDITOR)")
    public GatewaySnapshotClient.Restored restore(@AuthenticationPrincipal Jwt jwt,@PathVariable UUID fid,@PathVariable UUID sid,
            @jakarta.validation.Valid @RequestBody SnapshotDtos.Restore body) {
        return gateway.restore(jwt,fid,sid,body.expectedRevision(),body.operationId());
    }
}
