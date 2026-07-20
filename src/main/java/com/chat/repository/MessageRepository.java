package com.chat.repository;

import com.chat.model.ConversationId;
import com.chat.model.Message;
import com.chat.model.MessageId;

import java.util.List;

public interface MessageRepository {
    void save(Message message);
    List<Message> fetchMessages(ConversationId convId, int limit);
    List<Message> fetchMessagesBefore(ConversationId convId, MessageId before, int limit);
}
