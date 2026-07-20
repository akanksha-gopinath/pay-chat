package com.chat.command;

import com.chat.model.UserId;

public record HeartbeatCommand(UserId senderId) implements InboundCommand {}
