package com.codemesh.workspace;
import com.codemesh.common.PageResponse;
import io.swagger.v3.oas.annotations.Operation;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;
@RestController @RequestMapping("/api/v1/workspaces")
public class WorkspaceController {
    private final WorkspaceService service;
    public WorkspaceController(WorkspaceService service) { this.service=service; }
    private UUID user(Jwt jwt) { return UUID.fromString(jwt.getSubject()); }
    @PostMapping @ResponseStatus(HttpStatus.CREATED) @Operation(summary="Create workspace with owner membership atomically")
    public WorkspaceDtos.View create(@AuthenticationPrincipal Jwt jwt,@Valid @RequestBody WorkspaceDtos.Create body) { return service.create(user(jwt),body); }
    @GetMapping @Operation(summary="List current user's workspaces")
    public PageResponse<WorkspaceDtos.View> list(@AuthenticationPrincipal Jwt jwt,@RequestParam(defaultValue="0") int page,@RequestParam(defaultValue="20") int size) { return service.list(user(jwt),page,size); }
    @GetMapping("/{wid}") @Operation(summary="Read workspace")
    public WorkspaceDtos.View get(@AuthenticationPrincipal Jwt jwt,@PathVariable UUID wid) { return service.get(user(jwt),wid); }
    @PatchMapping("/{wid}") @Operation(summary="Update workspace (OWNER)")
    public WorkspaceDtos.View update(@AuthenticationPrincipal Jwt jwt,@PathVariable UUID wid,@Valid @RequestBody WorkspaceDtos.Update body) { return service.update(user(jwt),wid,body); }
    @DeleteMapping("/{wid}") @ResponseStatus(HttpStatus.NO_CONTENT) @Operation(summary="Archive workspace (OWNER)")
    public void archive(@AuthenticationPrincipal Jwt jwt,@PathVariable UUID wid) { service.archive(user(jwt),wid); }
    @GetMapping("/{wid}/members") @Operation(summary="List workspace members")
    public PageResponse<WorkspaceDtos.MemberView> members(@AuthenticationPrincipal Jwt jwt,@PathVariable UUID wid,@RequestParam(defaultValue="0") int page,@RequestParam(defaultValue="20") int size) { return service.members(user(jwt),wid,page,size); }
    @PostMapping("/{wid}/members") @ResponseStatus(HttpStatus.CREATED) @Operation(summary="Add existing user by username (OWNER)")
    public WorkspaceDtos.MemberView add(@AuthenticationPrincipal Jwt jwt,@PathVariable UUID wid,@Valid @RequestBody WorkspaceDtos.AddMember body) { return service.addMember(user(jwt),wid,body); }
    @PatchMapping("/{wid}/members/{uid}") @Operation(summary="Change non-owner role (OWNER)")
    public WorkspaceDtos.MemberView role(@AuthenticationPrincipal Jwt jwt,@PathVariable UUID wid,@PathVariable UUID uid,@Valid @RequestBody WorkspaceDtos.ChangeRole body) { return service.changeRole(user(jwt),wid,uid,body); }
    @DeleteMapping("/{wid}/members/{uid}") @ResponseStatus(HttpStatus.NO_CONTENT) @Operation(summary="Remove non-owner and clear assignments (OWNER)")
    public void remove(@AuthenticationPrincipal Jwt jwt,@PathVariable UUID wid,@PathVariable UUID uid) { service.removeMember(user(jwt),wid,uid); }
}
