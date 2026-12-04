package com.codemesh.workspace;
import java.util.UUID;
import org.springframework.data.domain.*;
import org.springframework.data.jpa.repository.JpaRepository;
public interface MembershipRepository extends JpaRepository<Membership,MemberId> {
    Page<Membership> findByIdWorkspaceIdOrderByJoinedAtAscIdUserIdAsc(UUID workspaceId,Pageable pageable);
}
