package com.codemesh.ai;
import com.fasterxml.jackson.databind.JsonNode;
import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
@Entity @Table(name="ai_messages")
public class AiMessage {
    public enum Role { USER, ASSISTANT }
    public enum Status { PENDING, COMPLETED, FAILED }
    @Id public UUID id;
    @Column(name="conversation_id",nullable=false) public UUID conversationId;
    @Enumerated(EnumType.STRING) @Column(nullable=false,length=20) public Role role;
    @Column(nullable=false,columnDefinition="text") public String content;
    @Enumerated(EnumType.STRING) @Column(nullable=false,length=20) public Status status;
    @JdbcTypeCode(SqlTypes.JSON) @Column(columnDefinition="jsonb") public JsonNode sources;
    @Column(name="created_at",nullable=false) public Instant createdAt;
    public AiMessage() {}
}
