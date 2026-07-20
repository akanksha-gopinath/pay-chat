package com.chat.model;

import java.util.Objects;

public record UserId(String value) {
    public UserId {
        Objects.requireNonNull(value, "userId cannot be null");
        if (value.isBlank()) throw new IllegalArgumentException("userId cannot be blank");
    }
}
