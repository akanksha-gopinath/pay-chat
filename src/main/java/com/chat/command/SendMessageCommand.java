package com.chat.command;

import com.chat.model.ConversationId;
import com.chat.model.UserId;

public record SendMessageCommand(
    UserId senderId,
    ConversationId conversationId,
    String body,
    String clientMsgId
) implements InboundCommand {}
