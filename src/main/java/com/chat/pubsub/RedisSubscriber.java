package com.chat.pubsub;

import com.chat.presence.PresenceManager;
import com.chat.redis.RedisConnectionPool;
import redis.clients.jedis.Jedis;
import redis.clients.jedis.JedisPubSub;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;

public final class RedisSubscriber {

    private final RedisConnectionPool redisPool;
    private final IncomingMessageRouter router;
    private final PresenceManager presenceManager;
    private final ExecutorService routerExecutor;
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

    public void subscribe(String... channels) {
        for (String ch : channels) {
            currentChannels.add(ch);
        }
        if (pubSub != null && pubSub.isSubscribed()) {
            pubSub.subscribe(channels);
        }
    }

    public void unsubscribe(String... channels) {
        for (String ch : channels) {
            currentChannels.remove(ch);
        }
        if (pubSub != null && pubSub.isSubscribed()) {
            pubSub.unsubscribe(channels);
        }
    }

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
