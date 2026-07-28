package com.chat.delivery;

import com.chat.model.ConversationId;
import com.chat.model.Message;

/**
 * Wraps delivery strategies into a single interface. Currently delegates to Redis only.
 * Extensible for future strategies (e.g. push notifications, local-only delivery).
 */
public final class CompositeDeliveryStrategy implements DeliveryStrategy {

    private final RedisDeliveryStrategy redis;

    public CompositeDeliveryStrategy(RedisDeliveryStrategy redis) {
        this.redis = redis;
    }

    @Override
    public void deliver(Message message, ConversationId conversationId) {
        // Publish to Redis — all subscribers (including this server) route locally
        redis.deliver(message, conversationId);
    }
}
