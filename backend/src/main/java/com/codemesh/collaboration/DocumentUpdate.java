package com.codemesh.collaboration;
import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;
import org.hibernate.annotations.Immutable;
/** Committed update record. SQL and Hibernate both prohibit changing existing rows. */
@Entity @Table(name="document_updates") @Immutable
public class DocumentUpdate {
    public enum Origin { USER, AI, RESTORE }
    @EmbeddedId public DocumentUpdateId id;
    @Column(name="operation_id",nullable=false,updatable=false) public UUID operationId;
    @Column(name="actor_user_id",nullable=false,updatable=false) public UUID actorUserId;
    @Enumerated(EnumType.STRING) @Column(nullable=false,length=20,updatable=false) public Origin origin;
    @Column(name="update_data",nullable=false,columnDefinition="bytea",updatable=false) public byte[] updateData;
    @Column(name="created_at",nullable=false,updatable=false) public Instant createdAt;
    public DocumentUpdate() {}
}
