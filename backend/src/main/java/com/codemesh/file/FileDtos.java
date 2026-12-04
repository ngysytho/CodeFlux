package com.codemesh.file;
import com.fasterxml.jackson.annotation.JsonSetter;
import com.fasterxml.jackson.annotation.Nulls;
import com.fasterxml.jackson.annotation.JsonIgnore;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.*;
import java.time.Instant;
import java.util.UUID;
public final class FileDtos {
    private FileDtos() {}
    public record Create(@NotBlank @Size(max=255) String name, UUID parentId,
        @NotNull WorkspaceFile.Type type, @Size(max=20) String language, UUID assignedTo) {}
    public static class Update {
        @JsonSetter(nulls=Nulls.FAIL) @Size(min=1,max=255) public String name;
        public UUID parentId;
        @Size(max=20) public String language;
        public UUID assignedTo;
        @JsonIgnore @Schema(hidden=true) public boolean parentPresent;
        @JsonIgnore @Schema(hidden=true) public boolean languagePresent;
        @JsonIgnore @Schema(hidden=true) public boolean assigneePresent;
        @JsonSetter("parentId") public void setParentId(UUID value) { parentId=value;parentPresent=true; }
        @JsonSetter("language") public void setLanguage(String value) { language=value;languagePresent=true; }
        @JsonSetter("assignedTo") public void setAssignedTo(UUID value) { assignedTo=value;assigneePresent=true; }
    }
    public record View(UUID id,UUID workspaceId,UUID parentId,String name,WorkspaceFile.Type type,String language,
            UUID assignedTo,Instant createdAt,Instant updatedAt) {
        public static View from(WorkspaceFile f) { return new View(f.id,f.workspaceId,f.parentId,f.name,f.type,f.language,f.assignedTo,f.createdAt,f.updatedAt); }
    }
}
