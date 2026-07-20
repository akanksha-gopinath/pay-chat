package com.chat.command;

import com.chat.model.UserId;

public sealed interface InboundCommand
    permits SendMessageCommand, CreateConversationCommand,
            MarkReadCommand, TypingCommand, FetchHistoryCommand, HeartbeatCommand {
    UserId senderId();
}
