package com.codemesh.ai;
import com.codemesh.common.PageResponse;
import com.codemesh.common.error.ApiException;
import com.codemesh.workspace.WorkspaceAccess;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
@Service @Transactional(timeout=10)
public class ConversationService {
    private final AiConversationRepository conversations;
    private final AiMessageRepository messages;
    private final WorkspaceAccess access;
    public ConversationService(AiConversationRepository conversations,AiMessageRepository messages,WorkspaceAccess access) {
        this.conversations=conversations;this.messages=messages;this.access=access;
    }
    public ConversationDtos.View create(UUID user,UUID workspace,ConversationDtos.Create body) {
        access.write(workspace,user,false);
        return ConversationDtos.View.from(conversations.saveAndFlush(new AiConversation(workspace,user,body.title().strip())));
    }
    @Transactional(readOnly=true)
    public PageResponse<ConversationDtos.View> list(UUID user,UUID workspace,int page,int size) {
        access.read(workspace,user);
        return PageResponse.from(conversations.findByWorkspaceIdAndUserIdOrderByCreatedAtDescIdAsc(workspace,user,
            PageResponse.request(page,size)),ConversationDtos.View::from);
    }
    @Transactional(readOnly=true)
    public PageResponse<ConversationDtos.MessageView> messages(UUID user,UUID conversation,int page,int size) {
        UUID workspace=conversations.workspaceOfOwned(conversation,user).orElseThrow(ApiException::notFound);
        access.read(workspace,user);
        return PageResponse.from(messages.history(workspace,user,conversation,PageResponse.request(page,size)),ConversationDtos.MessageView::from);
    }
    public void delete(UUID user,UUID conversation) {
        UUID workspace=conversations.workspaceOfOwned(conversation,user).orElseThrow(ApiException::notFound);
        access.write(workspace,user,false);
        AiConversation owned=conversations.findByIdAndWorkspaceIdAndUserId(conversation,workspace,user).orElseThrow(ApiException::notFound);
        // The FK deletes only messages associated with this exact owned conversation.
        conversations.delete(owned);conversations.flush();
    }
}
