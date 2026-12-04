package com.codemesh.task;
import java.util.*;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.query.Param;
public interface TaskFileRepository extends JpaRepository<TaskFile,TaskFileId> {
    @Query("select l.id.fileId from TaskFile l where l.workspaceId=:workspace and l.id.taskId=:task order by l.id.fileId")
    List<UUID> fileIds(@Param("workspace") UUID workspace,@Param("task") UUID task);
    @Modifying(flushAutomatically=true)
    @Query("delete from TaskFile l where l.workspaceId=:workspace and l.id.taskId=:task")
    int deleteForTask(@Param("workspace") UUID workspace,@Param("task") UUID task);
    @Modifying(flushAutomatically=true)
    @Query("delete from TaskFile l where l.workspaceId=:workspace and l.id.fileId=:file")
    int deleteForFile(@Param("workspace") UUID workspace,@Param("file") UUID file);
}
