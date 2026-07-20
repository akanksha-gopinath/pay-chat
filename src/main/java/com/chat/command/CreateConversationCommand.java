package com.chat.command;

import com.chat.model.ConversationType;
import com.chat.model.UserId;

import java.util.Set;

public record CreateConversationCommand(
    UserId senderId,
    ConversationType type,
    Set<UserId> participants,
    String name,
    String clientReqId
) implements InboundCommand {}
