package com.codemesh.execution;
import com.codemesh.file.WorkspaceFile;
import java.util.*;
import org.springframework.data.domain.*;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.query.Param;
public interface ExecutionJobRepository extends JpaRepository<ExecutionJob,UUID> {
    @Query("select j.workspaceId from ExecutionJob j where j.id=:id")
    Optional<UUID> workspaceOf(@Param("id") UUID id);
    @Query("""
        select j from ExecutionJob j where j.workspaceId=:workspace and (:status is null or j.status=:status)
        and exists (select f.id from WorkspaceFile f where f.id=j.entryFileId
            and f.workspaceId=:workspace and f.type=:fileType and f.deletedAt is null)
        order by j.createdAt desc,j.id
        """)
    Page<ExecutionJob> listVisible(@Param("workspace") UUID workspace,@Param("status") ExecutionJob.Status status,
        @Param("fileType") WorkspaceFile.Type fileType,Pageable page);
    @Query("""
        select j from ExecutionJob j where j.id=:id and j.workspaceId=:workspace
        and exists (select f.id from WorkspaceFile f where f.id=j.entryFileId
            and f.workspaceId=:workspace and f.type=:fileType and f.deletedAt is null)
        """)
    Optional<ExecutionJob> findVisible(@Param("id") UUID id,@Param("workspace") UUID workspace,
        @Param("fileType") WorkspaceFile.Type fileType);
}
