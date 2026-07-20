package com.chat.model;

import java.util.Objects;

public record ConversationId(String value) {
    public ConversationId {
        Objects.requireNonNull(value, "conversationId cannot be null");
        if (value.isBlank()) throw new IllegalArgumentException("conversationId cannot be blank");
    }
}
