package com.chat.delivery;

import com.chat.json.JsonCodec;
import com.chat.model.ConversationId;
import com.chat.model.Message;
import com.chat.redis.RedisConnectionPool;
import redis.clients.jedis.Jedis;

import java.util.Map;

public final class RedisDeliveryStrategy implements DeliveryStrategy {

    private final RedisConnectionPool redisPool;

    public RedisDeliveryStrategy(RedisConnectionPool redisPool) {
        this.redisPool = redisPool;
    }

    @Override
    public void deliver(Message message, ConversationId convId) {
        String channel = "chat:conv:" + convId.value();
        String payload = JsonCodec.toJson(Map.of(
            "messageId", message.id().value(),
            "conversationId", convId.value(),
            "senderId", message.senderId().value(),
            "body", message.body(),
            "timestamp", message.timestamp()
        ));

        try (Jedis jedis = redisPool.getConnection()) {
            jedis.publish(channel, payload);
        }
    }
}
