package com.codemesh.ai;
import java.util.*;
import org.springframework.data.domain.*;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.query.Param;
public interface AiConversationRepository extends JpaRepository<AiConversation,UUID> {
    Page<AiConversation> findByWorkspaceIdAndUserIdOrderByCreatedAtDescIdAsc(UUID workspace,UUID user,Pageable page);
    Optional<AiConversation> findByIdAndWorkspaceIdAndUserId(UUID id,UUID workspace,UUID user);
    @Query("select c.workspaceId from AiConversation c where c.id=:id and c.userId=:user")
    Optional<UUID> workspaceOfOwned(@Param("id") UUID id,@Param("user") UUID user);
}
