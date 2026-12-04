package com.codemesh.collaboration;
import java.time.Instant;
import java.util.UUID;
public final class SnapshotDtos {
    private SnapshotDtos() {}
    public record Create(@jakarta.validation.constraints.NotBlank @jakarta.validation.constraints.Size(max=150) String label) {}
    public record Restore(@jakarta.validation.constraints.NotNull @jakarta.validation.constraints.PositiveOrZero Long expectedRevision,
                          @jakarta.validation.constraints.NotNull UUID operationId) {}
    public record View(UUID id,UUID fileId,long revision,String content,String label,UUID createdBy,Instant createdAt) {
        public static View from(DocumentSnapshot snapshot) {
            return new View(snapshot.id,snapshot.fileId,snapshot.revision,snapshot.content,snapshot.label,snapshot.createdBy,snapshot.createdAt);
        }
    }
}
