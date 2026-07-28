package com.chat.websocket;

import com.chat.command.CommandParser;
import com.chat.command.InboundCommand;
import com.chat.handler.CommandDispatcher;
import com.chat.json.JsonCodec;
import com.chat.model.*;
import com.chat.presence.PresenceManager;
import com.chat.pubsub.SubscriptionManager;
import com.chat.repository.ConversationRepository;
import com.chat.repository.MembershipRepository;
import org.java_websocket.WebSocket;
import org.java_websocket.handshake.ClientHandshake;
import org.java_websocket.server.WebSocketServer;

import java.net.InetSocketAddress;
import java.net.URI;
import java.util.*;

/**
 * WebSocket server handling client connections and command dispatch.
 *
 * On connect: registers the user, marks them online, subscribes this node to all
 * their conversation and presence channels, and sends initial state (conversations + presence map).
 *
 * On message: parses the JSON command and dispatches to the appropriate handler.
 *
 * On close: unregisters, and if no other connections remain for that user on this node,
 * unsubscribes from their channels and marks them offline.
 */
public final class ChatWebSocketServer extends WebSocketServer {

    private final CommandDispatcher dispatcher;
    private final CommandParser parser;
    private final ConnectionRegistry registry;
    private final PresenceManager presenceManager;
    private final MembershipRepository membershipRepo;
    private final ConversationRepository conversationRepo;
    private final SubscriptionManager subscriptionManager;

    public ChatWebSocketServer(int port,
                                CommandDispatcher dispatcher,
                                CommandParser parser,
                                ConnectionRegistry registry,
                                PresenceManager presenceManager,
                                MembershipRepository membershipRepo,
                                ConversationRepository conversationRepo,
                                SubscriptionManager subscriptionManager) {
        super(new InetSocketAddress(port));
        this.dispatcher = dispatcher;
        this.parser = parser;
        this.registry = registry;
        this.presenceManager = presenceManager;
        this.membershipRepo = membershipRepo;
        this.conversationRepo = conversationRepo;
        this.subscriptionManager = subscriptionManager;
    }

    @Override
    public void onOpen(WebSocket conn, ClientHandshake handshake) {
        String resource = handshake.getResourceDescriptor();
        Map<String, String> params = parseQueryParams(resource);
        String userIdStr = params.get("userId");

        if (userIdStr == null || userIdStr.isBlank()) {
            conn.close(4001, "Missing userId parameter");
            return;
        }

        UserId userId = new UserId(userIdStr);
        registry.register(userId, conn);
        presenceManager.markOnline(userId);

        // Look up user's conversations and subscribe to their channels
        Set<ConversationId> conversations = membershipRepo.getConversationsForUser(userId);
        for (ConversationId convId : conversations) {
            subscriptionManager.subscribeToConversation(convId);
        }

        // Subscribe to presence channels of all contacts
        for (ConversationId convId : conversations) {
            Set<UserId> members = membershipRepo.getMembers(convId);
            for (UserId member : members) {
                if (!member.equals(userId)) {
                    subscriptionManager.subscribeToPresence(member);
                }
            }
        }

        // Build initial state
        List<Map<String, Object>> convList = new ArrayList<>();
        Set<UserId> allContacts = new HashSet<>();

        for (ConversationId convId : conversations) {
            Optional<Conversation> conv = conversationRepo.findById(convId);
            Set<UserId> members = membershipRepo.getMembers(convId);
            allContacts.addAll(members);

            conv.ifPresent(c -> convList.add(Map.of(
                "id", c.id().value(),
                "type", c.type().name(),
                "name", c.name() != null ? c.name() : "",
                "members", members.stream().map(UserId::value).toList()
            )));
        }

        allContacts.remove(userId);
        Map<UserId, PresenceStatus> presenceMap = presenceManager.getPresenceBatch(allContacts);
        Map<String, String> presenceOut = new HashMap<>();
        presenceMap.forEach((uid, status) -> presenceOut.put(uid.value(), status.name()));

        conn.send(JsonCodec.toJson(Map.of(
            "type", "CONNECTED",
            "userId", userId.value(),
            "conversations", convList,
            "presenceMap", presenceOut
        )));

        System.out.println("User connected: " + userId.value());
    }

    @Override
    public void onMessage(WebSocket conn, String message) {
        UserId userId = registry.getUserId(conn);
        if (userId == null) {
            conn.close(4002, "Not authenticated");
            return;
        }

        try {
            InboundCommand cmd = parser.parse(message, userId);
            dispatcher.dispatch(cmd, conn);
        } catch (IllegalArgumentException e) {
            conn.send(JsonCodec.toJson(Map.of(
                "type", "ERROR",
                "code", "INVALID_COMMAND",
                "message", e.getMessage()
            )));
        } catch (Exception e) {
            System.err.println("Error processing message: " + e.getMessage());
            conn.send(JsonCodec.toJson(Map.of(
                "type", "ERROR",
                "code", "INTERNAL_ERROR",
                "message", "An unexpected error occurred"
            )));
        }
    }

    @Override
    public void onClose(WebSocket conn, int code, String reason, boolean remote) {
        UserId userId = registry.getUserId(conn);
        registry.unregister(conn);

        if (userId != null) {
            if (registry.hasNoOtherConnections(userId)) {
                presenceManager.markOffline(userId);

                // Unsubscribe from conversation channels
                Set<ConversationId> conversations = membershipRepo.getConversationsForUser(userId);
                for (ConversationId convId : conversations) {
                    subscriptionManager.unsubscribeFromConversation(convId);
                }

                // Unsubscribe from presence channels of contacts
                for (ConversationId convId : conversations) {
                    Set<UserId> members = membershipRepo.getMembers(convId);
                    for (UserId member : members) {
                        if (!member.equals(userId)) {
                            subscriptionManager.unsubscribeFromPresence(member);
                        }
                    }
                }
            }
            System.out.println("User disconnected: " + userId.value());
        }
    }

    @Override
    public void onError(WebSocket conn, Exception ex) {
        System.err.println("WebSocket error: " + ex.getMessage());
        if (conn != null && conn.isOpen()) {
            conn.close(1011, "Internal error");
        }
    }

    @Override
    public void onStart() {
        System.out.println("WebSocket server started on port " + getPort());
    }

    private Map<String, String> parseQueryParams(String resource) {
        Map<String, String> params = new HashMap<>();
        try {
            URI uri = new URI(resource);
            String query = uri.getQuery();
            if (query == null) return params;
            for (String pair : query.split("&")) {
                String[] kv = pair.split("=", 2);
                if (kv.length == 2) params.put(kv[0], kv[1]);
            }
        } catch (Exception e) {
            // fallback: parse raw
            int qIdx = resource.indexOf('?');
            if (qIdx >= 0) {
                String query = resource.substring(qIdx + 1);
                for (String pair : query.split("&")) {
                    String[] kv = pair.split("=", 2);
                    if (kv.length == 2) params.put(kv[0], kv[1]);
                }
            }
        }
        return params;
    }
}
