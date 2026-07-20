package com.chat.repository;

import com.chat.model.Conversation;
import com.chat.model.ConversationId;
import com.chat.model.UserId;

import java.util.Optional;

public interface ConversationRepository {
    void save(Conversation conversation);
    Optional<Conversation> findById(ConversationId id);
    Optional<ConversationId> findDirectConversation(UserId user1, UserId user2);
}
