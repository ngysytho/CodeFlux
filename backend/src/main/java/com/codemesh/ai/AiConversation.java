package com.codemesh.ai;
import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;
@Entity @Table(name="ai_conversations")
public class AiConversation {
    @Id public UUID id;
    @Column(name="workspace_id",nullable=false) public UUID workspaceId;
    @Column(name="user_id",nullable=false) public UUID userId;
    @Column(nullable=false,length=255) public String title;
    @Column(name="created_at",nullable=false) public Instant createdAt;
    public AiConversation() {}
    public AiConversation(UUID workspaceId,UUID userId,String title) {
        this.id=UUID.randomUUID();this.workspaceId=workspaceId;this.userId=userId;this.title=title;this.createdAt=Instant.now();
    }
}
