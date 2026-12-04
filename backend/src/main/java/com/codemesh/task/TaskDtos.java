package com.codemesh.task;
import com.fasterxml.jackson.annotation.JsonSetter;
import com.fasterxml.jackson.annotation.Nulls;
import com.fasterxml.jackson.annotation.JsonIgnore;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.*;
import java.time.Instant;
import java.util.*;
public final class TaskDtos {
    private TaskDtos() {}
    public record Create(@NotBlank @Size(max=255) String title,@Size(max=10000) String description,
        UUID assignedTo,Task.Status status,@Size(max=100) List<@NotNull UUID> fileIds) {}
    public static class Update {
        @JsonSetter(nulls=Nulls.FAIL) @Size(min=1,max=255) public String title;
        @Size(max=10000) public String description;
        public UUID assignedTo;
        @JsonSetter(nulls=Nulls.FAIL) public Task.Status status;
        @JsonSetter(nulls=Nulls.FAIL) @Size(max=100) public List<@NotNull UUID> fileIds;
        @JsonIgnore @Schema(hidden=true) public boolean descriptionPresent;
        @JsonIgnore @Schema(hidden=true) public boolean assigneePresent;
        @JsonSetter("description") public void setDescription(String value) { description=value;descriptionPresent=true; }
        @JsonSetter("assignedTo") public void setAssignedTo(UUID value) { assignedTo=value;assigneePresent=true; }
    }
    public record View(UUID id,UUID workspaceId,String title,String description,UUID assignedTo,Task.Status status,
        UUID createdBy,Instant createdAt,Instant updatedAt,List<UUID> fileIds) {
        public static View from(Task t,List<UUID> files) { return new View(t.id,t.workspaceId,t.title,t.description,t.assignedTo,t.status,t.createdBy,t.createdAt,t.updatedAt,files); }
    }
}
