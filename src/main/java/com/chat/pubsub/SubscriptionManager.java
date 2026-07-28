package com.chat.pubsub;

import com.chat.model.ConversationId;
import com.chat.model.UserId;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Ref-counting layer between application logic and RedisSubscriber.
 *
 * Multiple users on the same node may be in the same conversation. This class ensures
 * each Redis channel is subscribed exactly once per node, regardless of how many local
 * users need it. The actual Redis subscribe/unsubscribe only fires when the ref-count
 * transitions to/from zero.
 */
public final class SubscriptionManager {

    private final RedisSubscriber subscriber;
    private final ConcurrentHashMap<ConversationId, AtomicInteger> refCounts = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<UserId, AtomicInteger> presenceRefCounts = new ConcurrentHashMap<>();
    private final Set<ConversationId> activeSubscriptions = ConcurrentHashMap.newKeySet();
    private final Set<UserId> activePresenceSubscriptions = ConcurrentHashMap.newKeySet();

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

    public void subscribeToPresence(UserId userId) {
        AtomicInteger count = presenceRefCounts.computeIfAbsent(userId, k -> new AtomicInteger(0));
        if (count.incrementAndGet() == 1) {
            activePresenceSubscriptions.add(userId);
            subscriber.subscribe("chat:presence:" + userId.value());
        }
    }

    public void unsubscribeFromPresence(UserId userId) {
        AtomicInteger count = presenceRefCounts.get(userId);
        if (count != null && count.decrementAndGet() <= 0) {
            activePresenceSubscriptions.remove(userId);
            presenceRefCounts.remove(userId);
            subscriber.unsubscribe("chat:presence:" + userId.value());
        }
    }
}
