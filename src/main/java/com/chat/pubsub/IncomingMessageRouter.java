package com.chat.pubsub;

import com.chat.json.JsonCodec;
import com.chat.model.ConversationId;
import com.chat.model.Message;
import com.chat.model.MessageId;
import com.chat.model.PresenceStatus;
import com.chat.model.UserId;
import com.chat.presence.PresenceManager;
import com.chat.repository.MembershipRepository;
import com.chat.websocket.ConnectionRegistry;
import org.java_websocket.WebSocket;
import org.json.JSONObject;

import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Routes messages received from Redis Pub/Sub to locally-connected WebSocket clients.
 *
 * When RedisSubscriber receives a message, it hands it to this router (via routerExecutor)
 * which determines which local WebSocket connections should receive it and pushes the JSON
 * payload directly. Also handles cluster-wide events like new conversation creation —
 * auto-subscribing this node if any participant is locally connected.
 */
public final class IncomingMessageRouter {

    private final ConnectionRegistry registry;
    private final MembershipRepository membershipRepo;
    private SubscriptionManager subscriptionManager;
    private PresenceManager presenceManager;

    public IncomingMessageRouter(ConnectionRegistry registry, MembershipRepository membershipRepo) {
        this.registry = registry;
        this.membershipRepo = membershipRepo;
    }

    public void setSubscriptionManager(SubscriptionManager subscriptionManager) {
        this.subscriptionManager = subscriptionManager;
    }

    public void setPresenceManager(PresenceManager presenceManager) {
        this.presenceManager = presenceManager;
    }

    public void route(String channel, String payload) {
        if (!channel.startsWith("chat:conv:")) return;

        String convIdStr = channel.substring("chat:conv:".length());
        ConversationId convId = new ConversationId(convIdStr);

        JSONObject obj = JsonCodec.parse(payload);
        String messageId = JsonCodec.getString(obj, "messageId");
        String senderId = JsonCodec.getString(obj, "senderId");
        String body = JsonCodec.getString(obj, "body");
        long timestamp = JsonCodec.getLong(obj, "timestamp");

        String outJson = JsonCodec.toJson(Map.of(
            "type", "MESSAGE",
            "conversationId", convIdStr,
            "messageId", messageId,
            "senderId", senderId,
            "body", body,
            "timestamp", timestamp
        ));

        Set<UserId> members = membershipRepo.getMembers(convId);
        for (UserId member : members) {
            for (WebSocket ws : registry.getConnections(member)) {
                ws.send(outJson);
            }
        }
    }

    public void routeTyping(String channel, String payload) {
        if (!channel.startsWith("chat:typing:")) return;

        String convIdStr = channel.substring("chat:typing:".length());
        ConversationId convId = new ConversationId(convIdStr);

        JSONObject obj = JsonCodec.parse(payload);
        String senderId = JsonCodec.getString(obj, "userId");

        String outJson = JsonCodec.toJson(Map.of(
            "type", "TYPING",
            "conversationId", convIdStr,
            "userId", senderId
        ));

        Set<UserId> members = membershipRepo.getMembers(convId);
        for (UserId member : members) {
            if (member.value().equals(senderId)) continue;
            for (WebSocket ws : registry.getConnections(member)) {
                ws.send(outJson);
            }
        }
    }

    public void routePresence(String channel, String status) {
        if (!channel.startsWith("chat:presence:")) return;

        String userIdStr = channel.substring("chat:presence:".length());
        UserId userId = new UserId(userIdStr);

        String outJson = JsonCodec.toJson(Map.of(
            "type", "PRESENCE",
            "userId", userIdStr,
            "status", status
        ));

        Set<ConversationId> convs = membershipRepo.getConversationsForUser(userId);
        Set<UserId> notified = new java.util.HashSet<>();

        for (ConversationId convId : convs) {
            Set<UserId> members = membershipRepo.getMembers(convId);
            for (UserId member : members) {
                if (member.equals(userId) || notified.contains(member)) continue;
                notified.add(member);
                for (WebSocket ws : registry.getConnections(member)) {
                    ws.send(outJson);
                }
            }
        }
    }

    public void routeEvent(String payload) {
        JSONObject obj = JsonCodec.parse(payload);
        String type = JsonCodec.getString(obj, "type");

        if ("CONVERSATION_CREATED".equals(type)) {
            JSONObject conv = obj.getJSONObject("conversation");
            String convIdStr = conv.getString("id");
            ConversationId convId = new ConversationId(convIdStr);

            // Subscribe this node if any participant is locally connected
            var members = conv.getJSONArray("members");
            boolean hasLocalUser = false;
            for (int i = 0; i < members.length(); i++) {
                UserId member = new UserId(members.getString(i));
                if (registry.isLocallyConnected(member)) {
                    hasLocalUser = true;
                    break;
                }
            }

            if (hasLocalUser && subscriptionManager != null) {
                subscriptionManager.subscribeToConversation(convId);

                // Subscribe to presence channels of all members for locally connected users
                for (int i = 0; i < members.length(); i++) {
                    UserId member = new UserId(members.getString(i));
                    if (!registry.isLocallyConnected(member)) {
                        subscriptionManager.subscribeToPresence(member);
                    }
                }
            }

            // Forward the event to locally connected participants
            for (int i = 0; i < members.length(); i++) {
                UserId member = new UserId(members.getString(i));
                for (WebSocket ws : registry.getConnections(member)) {
                    ws.send(payload);
                }
            }

            // Push current presence of all members to locally connected users
            if (presenceManager != null) {
                for (int i = 0; i < members.length(); i++) {
                    UserId member = new UserId(members.getString(i));
                    PresenceStatus status = presenceManager.getPresence(member);
                    String presenceJson = JsonCodec.toJson(Map.of(
                        "type", "PRESENCE",
                        "userId", member.value(),
                        "status", status.name()
                    ));
                    for (int j = 0; j < members.length(); j++) {
                        if (i == j) continue;
                        UserId other = new UserId(members.getString(j));
                        for (WebSocket ws : registry.getConnections(other)) {
                            ws.send(presenceJson);
                        }
                    }
                }
            }
        }
    }
}
