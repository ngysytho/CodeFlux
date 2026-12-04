package com.codemesh.ai;
import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;
@Entity @Table(name="conflict_alerts")
public class ConflictAlert {
    public enum Status { OPEN, RESOLVED, DISMISSED }
    @Id public UUID id;
    @Column(name="workspace_id",nullable=false) public UUID workspaceId;
    @Column(name="source_file_id",nullable=false) public UUID sourceFileId;
    @Column(name="target_file_id") public UUID targetFileId;
    @Column(name="source_revision",nullable=false) public long sourceRevision;
    @Column(name="target_revision") public Long targetRevision;
    @Column(nullable=false,length=30) public String type;
    @Column(nullable=false,length=10) public String severity;
    @Column(nullable=false,columnDefinition="text") public String description;
    @Enumerated(EnumType.STRING) @Column(nullable=false,length=20) public Status status;
    @Column(name="created_at",nullable=false) public Instant createdAt;
    public ConflictAlert() {}
}
