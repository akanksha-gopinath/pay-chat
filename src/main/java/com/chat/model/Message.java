package com.chat.model;

public record Message(
    MessageId id,
    ConversationId conversationId,
    UserId senderId,
    String body,
    long timestamp
) {}
