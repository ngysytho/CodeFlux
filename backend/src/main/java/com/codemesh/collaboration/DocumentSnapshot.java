package com.codemesh.collaboration;
import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;
@Entity @Table(name="document_snapshots")
public class DocumentSnapshot {
    @Id public UUID id;
    @Column(name="file_id",nullable=false) public UUID fileId;
    @Column(nullable=false) public long revision;
    @Column(nullable=false,columnDefinition="text") public String content;
    @Column(nullable=false,length=150) public String label;
    @Column(name="created_by",nullable=false) public UUID createdBy;
    @Column(name="created_at",nullable=false) public Instant createdAt;
    public DocumentSnapshot() {}
}
