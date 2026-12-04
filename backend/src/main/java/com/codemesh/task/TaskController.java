package com.codemesh.task;
import com.codemesh.common.PageResponse;
import io.swagger.v3.oas.annotations.Operation;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;
@RestController @RequestMapping("/api/v1")
public class TaskController {
    private final TaskService service;
    public TaskController(TaskService service) { this.service=service; }
    private UUID user(Jwt jwt) { return UUID.fromString(jwt.getSubject()); }
    @GetMapping("/workspaces/{wid}/tasks") @Operation(summary="List workspace tasks with optional status and assignee filters")
    public PageResponse<TaskDtos.View> list(@AuthenticationPrincipal Jwt jwt,@PathVariable UUID wid,
            @RequestParam(required=false) Task.Status status,@RequestParam(required=false) UUID assignedTo,
            @RequestParam(defaultValue="0") int page,@RequestParam(defaultValue="20") int size) {
        return service.list(user(jwt),wid,status,assignedTo,page,size);
    }
    @PostMapping("/workspaces/{wid}/tasks") @ResponseStatus(HttpStatus.CREATED) @Operation(summary="Create task with scoped assignments and file links")
    public TaskDtos.View create(@AuthenticationPrincipal Jwt jwt,@PathVariable UUID wid,@Valid @RequestBody TaskDtos.Create body) { return service.create(user(jwt),wid,body); }
    @GetMapping("/tasks/{tid}") @Operation(summary="Read task")
    public TaskDtos.View get(@AuthenticationPrincipal Jwt jwt,@PathVariable UUID tid) { return service.get(user(jwt),tid); }
    @PatchMapping("/tasks/{tid}") @Operation(summary="Edit task; fileIds replaces links and null assignedTo clears assignment")
    public TaskDtos.View update(@AuthenticationPrincipal Jwt jwt,@PathVariable UUID tid,@Valid @RequestBody TaskDtos.Update body) { return service.update(user(jwt),tid,body); }
    @DeleteMapping("/tasks/{tid}") @ResponseStatus(HttpStatus.NO_CONTENT) @Operation(summary="Delete task and its links")
    public void delete(@AuthenticationPrincipal Jwt jwt,@PathVariable UUID tid) { service.delete(user(jwt),tid); }
}
