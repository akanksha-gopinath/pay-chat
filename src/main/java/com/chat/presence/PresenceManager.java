package com.chat.presence;

import com.chat.model.PresenceStatus;
import com.chat.model.UserId;
import com.chat.redis.RedisConnectionPool;
import redis.clients.jedis.Jedis;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;

public final class PresenceManager {

    private static final int PRESENCE_TTL_SECONDS = 30;
    private static final PresenceManager INSTANCE = new PresenceManager();

    private final List<PresenceObserver> observers = new CopyOnWriteArrayList<>();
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
        }
        notifyObservers(userId, PresenceStatus.ONLINE);
    }

    public void markOffline(UserId userId) {
        try (Jedis jedis = redisPool.getConnection()) {
            jedis.del("presence:" + userId.value());
        }
        notifyObservers(userId, PresenceStatus.OFFLINE);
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

    public void addObserver(PresenceObserver observer) {
        observers.add(observer);
    }

    public void removeObserver(PresenceObserver observer) {
        observers.remove(observer);
    }

    public void notifyPresenceExpired(String expiredKey) {
        if (expiredKey.startsWith("presence:")) {
            String userIdStr = expiredKey.substring("presence:".length());
            notifyObservers(new UserId(userIdStr), PresenceStatus.OFFLINE);
        }
    }

    private void notifyObservers(UserId userId, PresenceStatus status) {
        for (PresenceObserver observer : observers) {
            observer.onPresenceChange(userId, status);
        }
    }
}
