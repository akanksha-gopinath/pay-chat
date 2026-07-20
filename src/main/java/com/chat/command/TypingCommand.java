package com.chat.command;

import com.chat.model.ConversationId;
import com.chat.model.UserId;

public record TypingCommand(
    UserId senderId,
    ConversationId conversationId
) implements InboundCommand {}
