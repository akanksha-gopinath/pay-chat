package com.chat.command;

import com.chat.model.ConversationId;
import com.chat.model.MessageId;
import com.chat.model.UserId;

public record MarkReadCommand(
    UserId senderId,
    ConversationId conversationId,
    MessageId lastReadMessageId
) implements InboundCommand {}
