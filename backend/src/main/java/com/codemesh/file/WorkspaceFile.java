package com.codemesh.file;
import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;
@Entity @Table(name="workspace_files")
public class WorkspaceFile {
    public enum Type { FILE, FOLDER }
    @Id public UUID id;
    @Column(name="workspace_id",nullable=false) public UUID workspaceId;
    @Column(name="parent_id") public UUID parentId;
    @Column(nullable=false,length=255) public String name;
    @Enumerated(EnumType.STRING) @Column(nullable=false,length=10) public Type type;
    @Column(length=20) public String language;
    @Column(name="assigned_to") public UUID assignedTo;
    @Column(name="created_at",nullable=false) public Instant createdAt;
    @Column(name="updated_at",nullable=false) public Instant updatedAt;
    @Column(name="deleted_at") public Instant deletedAt;
    protected WorkspaceFile() {}
    public WorkspaceFile(UUID workspace,String name,UUID parent,Type type,String language,UUID assignee) {
        this.id=UUID.randomUUID();this.workspaceId=workspace;this.name=name;this.parentId=parent;
        this.type=type;this.language=language;this.assignedTo=assignee;this.createdAt=Instant.now();this.updatedAt=createdAt;
    }
}
