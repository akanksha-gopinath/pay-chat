package com.chat.model;

public record Conversation(
    ConversationId id,
    ConversationType type,
    String name,
    long createdAt
) {}
