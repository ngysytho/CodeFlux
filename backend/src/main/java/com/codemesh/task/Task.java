package com.codemesh.task;
import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;
@Entity @Table(name="tasks")
public class Task {
    public enum Status { TODO, IN_PROGRESS, DONE }
    @Id public UUID id;
    @Column(name="workspace_id",nullable=false) public UUID workspaceId;
    @Column(nullable=false,length=255) public String title;
    @Column(columnDefinition="text") public String description;
    @Column(name="assigned_to") public UUID assignedTo;
    @Enumerated(EnumType.STRING) @Column(nullable=false,length=20) public Status status;
    @Column(name="created_by",nullable=false) public UUID createdBy;
    @Column(name="created_at",nullable=false) public Instant createdAt;
    @Column(name="updated_at",nullable=false) public Instant updatedAt;
    protected Task() {}
    public Task(UUID workspace,String title,String description,UUID assignee,Status status,UUID creator) {
        this.id=UUID.randomUUID();this.workspaceId=workspace;this.title=title;this.description=description;
        this.assignedTo=assignee;this.status=status;this.createdBy=creator;this.createdAt=Instant.now();this.updatedAt=createdAt;
    }
}
