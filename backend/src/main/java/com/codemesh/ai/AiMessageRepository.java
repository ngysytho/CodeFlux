package com.codemesh.ai;
import java.util.UUID;
import org.springframework.data.domain.*;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.query.Param;
public interface AiMessageRepository extends JpaRepository<AiMessage,UUID> {
    @Query("""
        select m from AiMessage m where exists (
            select c.id from AiConversation c where c.id=m.conversationId and c.id=:conversation
                and c.workspaceId=:workspace and c.userId=:user)
        order by m.createdAt asc,m.id
        """)
    Page<AiMessage> history(@Param("workspace") UUID workspace,@Param("user") UUID user,
        @Param("conversation") UUID conversation,Pageable page);
}
