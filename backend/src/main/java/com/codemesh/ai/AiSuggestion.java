package com.codemesh.ai;
import com.fasterxml.jackson.databind.JsonNode;
import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
/** Persistence only. No patch generation, approval, application or status workflow is provided. */
@Entity @Table(name="ai_suggestions")
public class AiSuggestion {
    public enum Status { PENDING, APPLIED, REJECTED, STALE }
    @Id public UUID id;
    @Column(name="workspace_id",nullable=false) public UUID workspaceId;
    @Column(name="file_id",nullable=false) public UUID fileId;
    @Column(name="requested_by",nullable=false) public UUID requestedBy;
    @Column(name="base_revision",nullable=false) public long baseRevision;
    @JdbcTypeCode(SqlTypes.JSON) @Column(nullable=false,columnDefinition="jsonb") public JsonNode patch;
    @Column(nullable=false,columnDefinition="text") public String explanation;
    @Enumerated(EnumType.STRING) @Column(nullable=false,length=20) public Status status;
    @Column(name="applied_revision") public Long appliedRevision;
    @Column(name="created_at",nullable=false) public Instant createdAt;
    public AiSuggestion() {}
}
