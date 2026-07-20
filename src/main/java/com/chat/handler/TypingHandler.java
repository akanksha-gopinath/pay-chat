package com.chat.handler;

import com.chat.command.TypingCommand;
import com.chat.json.JsonCodec;
import com.chat.redis.RedisConnectionPool;
import redis.clients.jedis.Jedis;
import org.java_websocket.WebSocket;

import java.util.Map;

public final class TypingHandler implements CommandHandler<TypingCommand> {

    private final RedisConnectionPool redisPool;

    public TypingHandler(RedisConnectionPool redisPool) {
        this.redisPool = redisPool;
    }

    @Override
    public void handle(TypingCommand cmd, WebSocket sender) {
        String channel = "chat:typing:" + cmd.conversationId().value();
        String payload = JsonCodec.toJson(Map.of(
            "userId", cmd.senderId().value()
        ));

        try (Jedis jedis = redisPool.getConnection()) {
            jedis.publish(channel, payload);
        }
    }
}
