package com.codemesh.ai;
import com.codemesh.common.PageResponse;
import io.swagger.v3.oas.annotations.Operation;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;
@RestController @RequestMapping("/api/v1")
public class ConversationController {
    private final ConversationService service;
    public ConversationController(ConversationService service) { this.service=service; }
    private UUID user(Jwt jwt) { return UUID.fromString(jwt.getSubject()); }
    @PostMapping("/workspaces/{wid}/ai/conversations") @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary="Create own private conversation metadata (OWNER/EDITOR); no AI call")
    public ConversationDtos.View create(@AuthenticationPrincipal Jwt jwt,@PathVariable UUID wid,@Valid @RequestBody ConversationDtos.Create body) {
        return service.create(user(jwt),wid,body);
    }
    @GetMapping("/workspaces/{wid}/ai/conversations") @Operation(summary="List only current user's conversations")
    public PageResponse<ConversationDtos.View> list(@AuthenticationPrincipal Jwt jwt,@PathVariable UUID wid,
            @RequestParam(defaultValue="0") int page,@RequestParam(defaultValue="20") int size) {
        return service.list(user(jwt),wid,page,size);
    }
    @GetMapping("/ai/conversations/{cid}/messages") @Operation(summary="Read own existing message history; no message submission")
    public PageResponse<ConversationDtos.MessageView> messages(@AuthenticationPrincipal Jwt jwt,@PathVariable UUID cid,
            @RequestParam(defaultValue="0") int page,@RequestParam(defaultValue="20") int size) {
        return service.messages(user(jwt),cid,page,size);
    }
    @DeleteMapping("/ai/conversations/{cid}") @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary="Delete own conversation and messages (OWNER/EDITOR)")
    public void delete(@AuthenticationPrincipal Jwt jwt,@PathVariable UUID cid) { service.delete(user(jwt),cid); }
}
