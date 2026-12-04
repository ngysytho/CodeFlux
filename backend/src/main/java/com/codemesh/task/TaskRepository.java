package com.codemesh.task;
import java.time.Instant;
import java.util.*;
import org.springframework.data.domain.*;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.query.Param;
public interface TaskRepository extends JpaRepository<Task,UUID> {
    @Query("select t.workspaceId from Task t where t.id=:id")
    Optional<UUID> workspaceOf(@Param("id") UUID id);
    Optional<Task> findByIdAndWorkspaceId(UUID id,UUID workspaceId);
    @Query("select t from Task t where t.workspaceId=:workspace and (:status is null or t.status=:status) and (:assignee is null or t.assignedTo=:assignee) order by t.createdAt desc,t.id")
    Page<Task> list(@Param("workspace") UUID workspace,@Param("status") Task.Status status,@Param("assignee") UUID assignee,Pageable page);
    @Modifying(flushAutomatically=true)
    @Query("update Task t set t.assignedTo=null,t.updatedAt=:now where t.workspaceId=:workspace and t.assignedTo=:user")
    int clearAssignee(@Param("workspace") UUID workspace,@Param("user") UUID user,@Param("now") Instant now);
}
