package com.codemesh.file;
import com.codemesh.common.PageResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;
@RestController @RequestMapping("/api/v1")
public class FileController {
    private final FileService service;
    public FileController(FileService service) { this.service=service; }
    private UUID user(Jwt jwt) { return UUID.fromString(jwt.getSubject()); }
    @GetMapping("/workspaces/{wid}/files") @Operation(summary="List active file metadata; omit parentId for the flat tree")
    public PageResponse<FileDtos.View> list(@AuthenticationPrincipal Jwt jwt,@PathVariable UUID wid,
            @Parameter(description="Folder UUID, root for root children, or omitted for all nodes") @RequestParam(required=false) String parentId,
            @RequestParam(defaultValue="0") int page,@RequestParam(defaultValue="20") int size) {
        return service.list(user(jwt),wid,parentId,page,size);
    }
    @PostMapping("/workspaces/{wid}/files") @ResponseStatus(HttpStatus.CREATED) @Operation(summary="Create FILE/FOLDER metadata (OWNER/EDITOR)")
    public FileDtos.View create(@AuthenticationPrincipal Jwt jwt,@PathVariable UUID wid,@Valid @RequestBody FileDtos.Create body) { return service.create(user(jwt),wid,body); }
    @GetMapping("/files/{fid}") @Operation(summary="Read active file metadata")
    public FileDtos.View get(@AuthenticationPrincipal Jwt jwt,@PathVariable UUID fid) { return service.get(user(jwt),fid); }
    @PatchMapping("/files/{fid}") @Operation(summary="Rename, move or assign metadata; null parentId moves to root")
    public FileDtos.View update(@AuthenticationPrincipal Jwt jwt,@PathVariable UUID fid,@Valid @RequestBody FileDtos.Update body) { return service.update(user(jwt),fid,body); }
    @DeleteMapping("/files/{fid}") @ResponseStatus(HttpStatus.NO_CONTENT) @Operation(summary="Soft-delete metadata; non-empty folders rejected")
    public void delete(@AuthenticationPrincipal Jwt jwt,@PathVariable UUID fid) { service.delete(user(jwt),fid); }
}
