package com.chat.model;

import java.util.Objects;

public record MessageId(String value) {
    public MessageId {
        Objects.requireNonNull(value, "messageId cannot be null");
        if (value.length() != 26) throw new IllegalArgumentException("ULID must be 26 characters");
    }
}
