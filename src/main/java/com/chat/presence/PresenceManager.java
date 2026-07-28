package com.chat.presence;

import com.chat.model.PresenceStatus;
import com.chat.model.UserId;
import com.chat.redis.RedisConnectionPool;
import redis.clients.jedis.Jedis;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;

/**
 * Manages user online/offline presence using Redis keys with TTL.
 *
 * Strategy: each online user has a Redis key "presence:<userId>" with a 30s TTL.
 * A periodic heartbeat refreshes the TTL. If a server crashes or the user disconnects
 * without cleanup, the key simply expires — Redis fires a keyspace notification, and
 * all nodes are informed the user went offline. This makes presence self-healing.
 *
 * Publishes presence changes to "chat:presence:<userId>" so other nodes can notify
 * interested users in real-time.
 */
public final class PresenceManager {

    private static final int PRESENCE_TTL_SECONDS = 30;
    private static final PresenceManager INSTANCE = new PresenceManager();

    private RedisConnectionPool redisPool;

    private PresenceManager() {}

    public static PresenceManager instance() {
        return INSTANCE;
    }

    public void initialize(RedisConnectionPool pool) {
        this.redisPool = pool;
    }

    public void markOnline(UserId userId) {
        try (Jedis jedis = redisPool.getConnection()) {
            jedis.setex("presence:" + userId.value(), PRESENCE_TTL_SECONDS, "ONLINE");
            jedis.publish("chat:presence:" + userId.value(), "ONLINE");
        }
    }

    public void markOffline(UserId userId) {
        // Don't delete the key — let TTL expire naturally.
        // Another node may still be heartbeating for this user.
    }

    public void refreshHeartbeat(UserId userId) {
        try (Jedis jedis = redisPool.getConnection()) {
            jedis.setex("presence:" + userId.value(), PRESENCE_TTL_SECONDS, "ONLINE");
        }
    }

    public PresenceStatus getPresence(UserId userId) {
        try (Jedis jedis = redisPool.getConnection()) {
            String val = jedis.get("presence:" + userId.value());
            return "ONLINE".equals(val) ? PresenceStatus.ONLINE : PresenceStatus.OFFLINE;
        }
    }

    public Map<UserId, PresenceStatus> getPresenceBatch(Set<UserId> userIds) {
        if (userIds.isEmpty()) return Map.of();

        String[] keys = userIds.stream()
            .map(u -> "presence:" + u.value())
            .toArray(String[]::new);

        Map<UserId, PresenceStatus> result = new HashMap<>();
        try (Jedis jedis = redisPool.getConnection()) {
            var values = jedis.mget(keys);
            int i = 0;
            for (UserId uid : userIds) {
                String val = values.get(i++);
                result.put(uid, "ONLINE".equals(val) ? PresenceStatus.ONLINE : PresenceStatus.OFFLINE);
            }
        }
        return result;
    }

    public void notifyPresenceExpired(String expiredKey) {
        if (expiredKey.startsWith("presence:")) {
            String userIdStr = expiredKey.substring("presence:".length());
            try (Jedis jedis = redisPool.getConnection()) {
                jedis.publish("chat:presence:" + userIdStr, "OFFLINE");
            }
        }
    }
}
