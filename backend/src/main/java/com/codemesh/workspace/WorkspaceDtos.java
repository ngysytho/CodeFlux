package com.codemesh.workspace;
import com.fasterxml.jackson.annotation.JsonSetter;
import com.fasterxml.jackson.annotation.Nulls;
import com.fasterxml.jackson.annotation.JsonIgnore;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.*;
import java.time.Instant;
import java.util.UUID;
public final class WorkspaceDtos {
    private WorkspaceDtos() {}
    public record Create(@NotBlank @Size(max=150) String name,@Size(max=10000) String description) {}
    public static class Update {
        @JsonSetter(nulls=Nulls.FAIL) @Size(min=1,max=150) public String name;
        @Size(max=10000) public String description;
        @JsonIgnore @Schema(hidden=true) public boolean descriptionPresent;
        @JsonSetter("description") public void setDescription(String value) { description=value;descriptionPresent=true; }
    }
    public record AddMember(@NotBlank @Size(max=100) String username,@NotNull Membership.Role role) {}
    public record ChangeRole(@NotNull Membership.Role role) {}
    public record View(UUID id,String name,String description,Workspace.Status status,UUID createdBy,Instant createdAt,Instant updatedAt) {
        public static View from(Workspace w) { return new View(w.id,w.name,w.description,w.status,w.createdBy,w.createdAt,w.updatedAt); }
    }
    public record MemberView(UUID userId,Membership.Role role,Instant joinedAt) {
        public static MemberView from(Membership m) { return new MemberView(m.id.userId,m.role,m.joinedAt); }
    }
}
