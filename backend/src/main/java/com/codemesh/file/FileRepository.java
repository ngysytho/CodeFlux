package com.codemesh.file;
import java.time.Instant;
import java.util.*;
import org.springframework.data.domain.*;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.query.Param;
public interface FileRepository extends JpaRepository<WorkspaceFile,UUID> {
    // Scalar lookup avoids caching stale tree state before the workspace lock is acquired.
    @Query("select f.workspaceId from WorkspaceFile f where f.id=:id and f.deletedAt is null")
    Optional<UUID> workspaceOf(@Param("id") UUID id);
    Optional<WorkspaceFile> findByIdAndWorkspaceIdAndDeletedAtIsNull(UUID id,UUID workspaceId);
    Page<WorkspaceFile> findByWorkspaceIdAndDeletedAtIsNullOrderByNameAscIdAsc(UUID workspaceId,Pageable page);
    Page<WorkspaceFile> findByWorkspaceIdAndParentIdAndDeletedAtIsNullOrderByNameAscIdAsc(UUID workspaceId,UUID parentId,Pageable page);
    Page<WorkspaceFile> findByWorkspaceIdAndParentIdIsNullAndDeletedAtIsNullOrderByNameAscIdAsc(UUID workspaceId,Pageable page);
    boolean existsByWorkspaceIdAndParentIdAndDeletedAtIsNull(UUID workspaceId,UUID parentId);
    @Modifying(flushAutomatically=true)
    @Query("update WorkspaceFile f set f.assignedTo=null,f.updatedAt=:now where f.workspaceId=:workspace and f.assignedTo=:user")
    int clearAssignee(@Param("workspace") UUID workspace,@Param("user") UUID user,@Param("now") Instant now);
}
