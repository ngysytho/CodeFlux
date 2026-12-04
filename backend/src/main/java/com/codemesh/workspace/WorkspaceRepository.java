package com.codemesh.workspace;
import jakarta.persistence.LockModeType;
import java.util.*;
import org.springframework.data.domain.*;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.query.Param;
public interface WorkspaceRepository extends JpaRepository<Workspace,UUID> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select w from Workspace w where w.id=:id")
    Optional<Workspace> lockById(@Param("id") UUID id);
    @Query("select w from Workspace w where w.id in (select m.id.workspaceId from Membership m where m.id.userId=:user) order by w.createdAt desc,w.id")
    Page<Workspace> findForUser(@Param("user") UUID user,Pageable pageable);
}
