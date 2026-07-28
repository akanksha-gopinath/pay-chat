package com.chat.redis;

import redis.clients.jedis.Jedis;
import redis.clients.jedis.JedisPool;
import redis.clients.jedis.JedisPoolConfig;

/**
 * Manages Redis connections for the application.
 *
 * Provides two types of connections:
 *   - Pooled (getConnection): short-lived, borrowed from JedisPool, for publish/get/set operations.
 *     Must be closed after use (try-with-resources).
 *   - Dedicated (getDedicatedConnection): long-lived, NOT from the pool, for blocking subscribers.
 *     Used by RedisSubscriber's daemon threads since subscribe() blocks the connection indefinitely.
 */
public final class RedisConnectionPool implements AutoCloseable {

    private final JedisPool pool;
    private final String host;
    private final int port;

    public RedisConnectionPool(String host, int port) {
        this.host = host;
        this.port = port;
        JedisPoolConfig poolConfig = new JedisPoolConfig();
        poolConfig.setMaxTotal(16);
        poolConfig.setMaxIdle(8);
        this.pool = new JedisPool(poolConfig, host, port);
    }

    public Jedis getConnection() {
        return pool.getResource();
    }

    public Jedis getDedicatedConnection() {
        return new Jedis(host, port);
    }

    @Override
    public void close() {
        pool.close();
    }
}
