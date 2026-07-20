package com.chat.command;

import com.chat.model.ConversationId;
import com.chat.model.MessageId;
import com.chat.model.UserId;

public record FetchHistoryCommand(
    UserId senderId,
    ConversationId conversationId,
    MessageId beforeMessageId,
    int limit
) implements InboundCommand {}
