package com.chat.factory;

import com.chat.model.Conversation;
import com.chat.model.ConversationType;
import com.chat.model.ConversationId;
import com.chat.model.UserId;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.List;
import java.util.Set;

public final class DirectConversationFactory implements ConversationFactory {

    @Override
    public Conversation create(UserId creator, Set<UserId> participants, String name) {
        if (participants.size() != 2) {
            throw new IllegalArgumentException("Direct conversations require exactly 2 participants");
        }

        List<String> sorted = participants.stream()
            .map(UserId::value)
            .sorted()
            .toList();

        String id = "d_" + sha256(sorted.get(0) + ":" + sorted.get(1)).substring(0, 16);

        return new Conversation(
            new ConversationId(id),
            ConversationType.DIRECT,
            null,
            System.currentTimeMillis()
        );
    }

    private String sha256(String input) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(input.getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder();
            for (byte b : hash) {
                hex.append(String.format("%02x", b));
            }
            return hex.toString();
        } catch (NoSuchAlgorithmException e) {
            throw new RuntimeException(e);
        }
    }
}
