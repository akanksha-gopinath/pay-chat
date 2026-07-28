package com.chat.pubsub;

import com.chat.presence.PresenceManager;
import com.chat.redis.RedisConnectionPool;
import redis.clients.jedis.Jedis;
import redis.clients.jedis.JedisPubSub;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;

/**
 * Core Redis Pub/Sub listener for this server node.
 *
 * Runs two daemon threads, each with its own dedicated Redis connection:
 *   1. Message subscriber — listens to chat, typing, presence, and event channels.
 *      Channels are added/removed dynamically as users connect/disconnect.
 *   2. Presence subscriber — listens to Redis keyspace notifications for expired keys
 *      (used to detect users going offline when their TTL key expires).
 *
 * Messages received from Redis are dispatched to a routerExecutor thread pool
 * to avoid blocking the subscriber's read loop.
 */
public final class RedisSubscriber {

    private final RedisConnectionPool redisPool;
    private final IncomingMessageRouter router;
    private final PresenceManager presenceManager;
    private final ExecutorService routerExecutor;
    // Tracks all channels this node is currently subscribed to (thread-safe)
    private final Set<String> currentChannels = ConcurrentHashMap.newKeySet();
    private volatile boolean running = true;
    private volatile JedisPubSub pubSub;

    public RedisSubscriber(RedisConnectionPool redisPool,
                           IncomingMessageRouter router,
                           PresenceManager presenceManager,
                           ExecutorService routerExecutor) {
        this.redisPool = redisPool;
        this.router = router;
        this.presenceManager = presenceManager;
        this.routerExecutor = routerExecutor;
    }

    public void start() {
        // Message subscriber thread
        Thread msgThread = new Thread(this::runMessageSubscriber, "redis-msg-subscriber");
        msgThread.setDaemon(true);
        msgThread.start();

        // Keyspace notification thread for presence expiry
        Thread presenceThread = new Thread(this::runPresenceSubscriber, "redis-presence-subscriber");
        presenceThread.setDaemon(true);
        presenceThread.start();
    }

    public void stop() {
        running = false;
        if (pubSub != null) {
            pubSub.unsubscribe();
        }
    }

    /**
     * Dynamically add channels to the live subscription without restarting the thread.
     * Safe to call from any thread — JedisPubSub.subscribe() is thread-safe.
     */
    public void subscribe(String... channels) {
        for (String ch : channels) {
            currentChannels.add(ch);
        }
        if (pubSub != null && pubSub.isSubscribed()) {
            pubSub.subscribe(channels);
        }
    }

    /**
     * Dynamically remove channels from the live subscription.
     * The subscriber thread continues running for remaining channels.
     */
    public void unsubscribe(String... channels) {
        for (String ch : channels) {
            currentChannels.remove(ch);
        }
        if (pubSub != null && pubSub.isSubscribed()) {
            pubSub.unsubscribe(channels);
        }
    }

    // Reconnect loop: if the connection drops, waits 2s and re-subscribes to all currentChannels.
    private void runMessageSubscriber() {
        while (running) {
            try {
                Jedis jedis = redisPool.getDedicatedConnection();
                pubSub = new JedisPubSub() {
                    @Override
                    public void onMessage(String channel, String message) {
                        routerExecutor.submit(() -> {
                            if ("chat:events".equals(channel)) {
                                router.routeEvent(message);
                            } else if (channel.startsWith("chat:presence:")) {
                                router.routePresence(channel, message);
                            } else if (channel.startsWith("chat:typing:")) {
                                router.routeTyping(channel, message);
                            } else {
                                router.route(channel, message);
                            }
                        });
                    }
                };

                // Always subscribe to the global events channel
                currentChannels.add("chat:events");
                jedis.subscribe(pubSub, currentChannels.toArray(new String[0]));
            } catch (Exception e) {
                if (running) {
                    System.err.println("Redis subscriber disconnected, reconnecting in 2s: " + e.getMessage());
                    try { Thread.sleep(2000); } catch (InterruptedException ie) { break; }
                }
            }
        }
    }

    private void runPresenceSubscriber() {
        while (running) {
            try {
                Jedis jedis = redisPool.getDedicatedConnection();
                jedis.subscribe(new JedisPubSub() {
                    @Override
                    public void onMessage(String channel, String expiredKey) {
                        routerExecutor.submit(() -> presenceManager.notifyPresenceExpired(expiredKey));
                    }
                }, "__keyevent@0__:expired");
            } catch (Exception e) {
                if (running) {
                    System.err.println("Presence subscriber disconnected, reconnecting in 2s: " + e.getMessage());
                    try { Thread.sleep(2000); } catch (InterruptedException ie) { break; }
                }
            }
        }
    }
}
