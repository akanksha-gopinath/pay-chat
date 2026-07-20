package com.chat.repository;

import com.chat.model.ConversationId;
import com.chat.model.UserId;

import java.util.Set;

public interface MembershipRepository {
    void addMembers(ConversationId convId, Set<UserId> userIds);
    Set<UserId> getMembers(ConversationId convId);
    Set<ConversationId> getConversationsForUser(UserId userId);
}
