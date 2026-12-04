package com.codemesh.workspace;
import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;
@Entity @Table(name="workspaces")
public class Workspace {
    public enum Status { ACTIVE, ARCHIVED }
    @Id public UUID id;
    @Column(nullable=false,length=150) public String name;
    @Column(columnDefinition="text") public String description;
    @Enumerated(EnumType.STRING) @Column(nullable=false,length=20) public Status status;
    @Column(name="created_by",nullable=false) public UUID createdBy;
    @Column(name="created_at",nullable=false) public Instant createdAt;
    @Column(name="updated_at",nullable=false) public Instant updatedAt;
    protected Workspace() {}
    public Workspace(String name,String description,UUID creator) {
        this.id=UUID.randomUUID();this.name=name;this.description=description;this.createdBy=creator;
        this.status=Status.ACTIVE;this.createdAt=Instant.now();this.updatedAt=createdAt;
    }
}
