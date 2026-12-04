package com.codemesh.ai;
import jakarta.validation.constraints.NotNull;
import java.time.Instant;
import java.util.UUID;
public final class ConflictDtos {
    private ConflictDtos() {}
    public record Update(@NotNull ConflictAlert.Status status) {}
    public record View(UUID id,UUID workspaceId,UUID sourceFileId,UUID targetFileId,long sourceRevision,Long targetRevision,
            String type,String severity,String description,ConflictAlert.Status status,Instant createdAt) {
        public static View from(ConflictAlert alert) {
            return new View(alert.id,alert.workspaceId,alert.sourceFileId,alert.targetFileId,alert.sourceRevision,
                alert.targetRevision,alert.type,alert.severity,alert.description,alert.status,alert.createdAt);
        }
    }
}
