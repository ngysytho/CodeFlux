package com.codemesh.execution;
import java.time.Instant;
import java.util.UUID;
public final class ExecutionDtos {
    private ExecutionDtos() {}
    public record Summary(UUID id,UUID workspaceId,UUID userId,UUID entryFileId,ExecutionJob.Status status,
            Integer exitCode,Instant createdAt,Instant finishedAt) {
        public static Summary from(ExecutionJob job) {
            return new Summary(job.id,job.workspaceId,job.userId,job.entryFileId,job.status,job.exitCode,job.createdAt,job.finishedAt);
        }
    }
    public record Result(UUID id,UUID workspaceId,UUID userId,UUID entryFileId,ExecutionJob.Status status,
            String stdout,String stderr,Integer exitCode,Instant createdAt,Instant finishedAt) {
        public static Result from(ExecutionJob job) {
            return new Result(job.id,job.workspaceId,job.userId,job.entryFileId,job.status,job.stdout,job.stderr,
                job.exitCode,job.createdAt,job.finishedAt);
        }
    }
}
