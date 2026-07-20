package com.chat.delivery;

import com.chat.model.ConversationId;
import com.chat.model.Message;

public interface DeliveryStrategy {
    void deliver(Message message, ConversationId conversationId);
}
