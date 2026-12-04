package com.codemesh.collaboration;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;

/** Persistence only. The collaboration engine must supply actual checkpoint bytes and content. */
@Entity @Table(name="documents")
public class Document {
    @Id @Column(name="file_id") public UUID fileId;
    @Column(name="head_revision",nullable=false) public long headRevision;
    @Column(name="checkpoint_revision",nullable=false) public long checkpointRevision;
    @Column(name="checkpoint_state",nullable=false,columnDefinition="bytea") public byte[] checkpointState;
    @Column(name="head_content",nullable=false,columnDefinition="text") public String headContent;
    @Column(name="indexed_revision") public Long indexedRevision;
    @Column(name="updated_at",nullable=false) public Instant updatedAt;
    public Document() {}
}
