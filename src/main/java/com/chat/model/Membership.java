package com.chat.model;

public record Membership(
    ConversationId conversationId,
    UserId userId,
    long joinedAt
) {}
