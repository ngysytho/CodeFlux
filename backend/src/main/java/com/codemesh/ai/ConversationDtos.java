package com.codemesh.ai;
import com.fasterxml.jackson.databind.JsonNode;
import jakarta.validation.constraints.*;
import java.time.Instant;
import java.util.UUID;
public final class ConversationDtos {
    private ConversationDtos() {}
    public record Create(@NotBlank @Size(max=255) String title) {}
    public record View(UUID id,UUID workspaceId,UUID userId,String title,Instant createdAt) {
        public static View from(AiConversation conversation) {
            return new View(conversation.id,conversation.workspaceId,conversation.userId,conversation.title,conversation.createdAt);
        }
    }
    public record MessageView(UUID id,UUID conversationId,AiMessage.Role role,String content,AiMessage.Status status,
            JsonNode sources,Instant createdAt) {
        public static MessageView from(AiMessage message) {
            return new MessageView(message.id,message.conversationId,message.role,message.content,message.status,message.sources,message.createdAt);
        }
    }
}
