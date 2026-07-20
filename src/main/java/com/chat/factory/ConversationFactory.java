package com.chat.factory;

import com.chat.model.Conversation;
import com.chat.model.UserId;

import java.util.Set;

public interface ConversationFactory {
    Conversation create(UserId creator, Set<UserId> participants, String name);
}
