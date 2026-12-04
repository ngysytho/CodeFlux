package com.codemesh.ai;
import com.codemesh.common.PageResponse;
import io.swagger.v3.oas.annotations.Operation;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;
@RestController @RequestMapping("/api/v1")
public class ConflictController {
    private final ConflictService service;
    public ConflictController(ConflictService service) { this.service=service; }
    @GetMapping("/workspaces/{wid}/conflicts") @Operation(summary="List existing alerts for active workspace files")
    public PageResponse<ConflictDtos.View> list(@AuthenticationPrincipal Jwt jwt,@PathVariable UUID wid,
            @RequestParam(required=false) ConflictAlert.Status status,@RequestParam(defaultValue="0") int page,@RequestParam(defaultValue="20") int size) {
        return service.list(UUID.fromString(jwt.getSubject()),wid,status,page,size);
    }
    @PatchMapping("/conflicts/{aid}") @Operation(summary="Resolve or dismiss an OPEN alert (OWNER/EDITOR)")
    public ConflictDtos.View update(@AuthenticationPrincipal Jwt jwt,@PathVariable UUID aid,@Valid @RequestBody ConflictDtos.Update body) {
        return service.update(UUID.fromString(jwt.getSubject()),aid,body);
    }
}
