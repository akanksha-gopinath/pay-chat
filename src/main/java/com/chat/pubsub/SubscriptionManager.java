package com.chat.pubsub;

import com.chat.model.ConversationId;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

public final class SubscriptionManager {

    private final RedisSubscriber subscriber;
    private final ConcurrentHashMap<ConversationId, AtomicInteger> refCounts = new ConcurrentHashMap<>();
    private final Set<ConversationId> activeSubscriptions = ConcurrentHashMap.newKeySet();

    public SubscriptionManager(RedisSubscriber subscriber) {
        this.subscriber = subscriber;
    }

    public void subscribeToConversation(ConversationId convId) {
        AtomicInteger count = refCounts.computeIfAbsent(convId, k -> new AtomicInteger(0));
        if (count.incrementAndGet() == 1) {
            activeSubscriptions.add(convId);
            subscriber.subscribe("chat:conv:" + convId.value(), "chat:typing:" + convId.value());
        }
    }

    public void unsubscribeFromConversation(ConversationId convId) {
        AtomicInteger count = refCounts.get(convId);
        if (count != null && count.decrementAndGet() <= 0) {
            activeSubscriptions.remove(convId);
            refCounts.remove(convId);
            subscriber.unsubscribe("chat:conv:" + convId.value(), "chat:typing:" + convId.value());
        }
    }

    public boolean isSubscribed(ConversationId convId) {
        return activeSubscriptions.contains(convId);
    }
}
