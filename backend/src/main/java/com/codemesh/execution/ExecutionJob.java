package com.codemesh.execution;
import com.fasterxml.jackson.databind.JsonNode;
import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
/** Persistence only. No submission, claim, lease, dispatch or cancellation workflow. */
@Entity @Table(name="execution_jobs")
public class ExecutionJob {
    public enum Status { QUEUED, RUNNING, SUCCEEDED, FAILED, TIMED_OUT, CANCELLED }
    @Id public UUID id;
    @Column(name="workspace_id",nullable=false) public UUID workspaceId;
    @Column(name="user_id",nullable=false) public UUID userId;
    @Column(name="entry_file_id",nullable=false) public UUID entryFileId;
    @JdbcTypeCode(SqlTypes.JSON) @Column(name="source_bundle",nullable=false,columnDefinition="jsonb") public JsonNode sourceBundle;
    @Column(name="source_hash",nullable=false,columnDefinition="text") public String sourceHash;
    @Column(columnDefinition="text") public String stdin;
    @Column(columnDefinition="text") public String stdout;
    @Column(columnDefinition="text") public String stderr;
    @Enumerated(EnumType.STRING) @Column(nullable=false,length=20) public Status status;
    @Column(name="exit_code") public Integer exitCode;
    @Column(nullable=false) public int attempts;
    @Column(name="lease_token") public UUID leaseToken;
    @Column(name="lease_until") public Instant leaseUntil;
    @Column(name="next_attempt_at",nullable=false) public Instant nextAttemptAt;
    @Column(name="last_dispatched_at") public Instant lastDispatchedAt;
    @Column(name="created_at",nullable=false) public Instant createdAt;
    @Column(name="finished_at") public Instant finishedAt;
    public ExecutionJob() {}
}
