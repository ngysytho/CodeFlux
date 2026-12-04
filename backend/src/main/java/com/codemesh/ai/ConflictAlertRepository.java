package com.codemesh.ai;
import com.codemesh.file.WorkspaceFile;
import java.util.*;
import org.springframework.data.domain.*;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.query.Param;
public interface ConflictAlertRepository extends JpaRepository<ConflictAlert,UUID> {
    @Query("select a.workspaceId from ConflictAlert a where a.id=:id")
    Optional<UUID> workspaceOf(@Param("id") UUID id);
    @Query("""
        select a from ConflictAlert a where a.workspaceId=:workspace and (:status is null or a.status=:status)
        and exists (select f.id from WorkspaceFile f where f.id=a.sourceFileId
            and f.workspaceId=:workspace and f.type=:fileType and f.deletedAt is null)
        and (a.targetFileId is null or exists (select t.id from WorkspaceFile t where t.id=a.targetFileId
            and t.workspaceId=:workspace and t.type=:fileType and t.deletedAt is null))
        order by a.createdAt desc,a.id
        """)
    Page<ConflictAlert> listVisible(@Param("workspace") UUID workspace,@Param("status") ConflictAlert.Status status,
        @Param("fileType") WorkspaceFile.Type fileType,Pageable page);
    @Query("""
        select a from ConflictAlert a where a.id=:id and a.workspaceId=:workspace
        and exists (select f.id from WorkspaceFile f where f.id=a.sourceFileId
            and f.workspaceId=:workspace and f.type=:fileType and f.deletedAt is null)
        and (a.targetFileId is null or exists (select t.id from WorkspaceFile t where t.id=a.targetFileId
            and t.workspaceId=:workspace and t.type=:fileType and t.deletedAt is null))
        """)
    Optional<ConflictAlert> findVisible(@Param("id") UUID id,@Param("workspace") UUID workspace,
        @Param("fileType") WorkspaceFile.Type fileType);
}
