package com.chat.factory;

import com.chat.model.Conversation;
import com.chat.model.ConversationType;
import com.chat.model.ConversationId;
import com.chat.model.UserId;

import java.util.Set;
import java.util.UUID;

public final class GroupConversationFactory implements ConversationFactory {

    @Override
    public Conversation create(UserId creator, Set<UserId> participants, String name) {
        if (participants.size() < 2) {
            throw new IllegalArgumentException("Group conversations need at least 2 participants");
        }
        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException("Group name is required");
        }

        String id = "g_" + UUID.randomUUID().toString().replace("-", "").substring(0, 16);

        return new Conversation(
            new ConversationId(id),
            ConversationType.GROUP,
            name,
            System.currentTimeMillis()
        );
    }
}
