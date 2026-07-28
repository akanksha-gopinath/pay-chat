package com.chat.websocket;

import com.chat.model.UserId;
import org.java_websocket.WebSocket;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Tracks the mapping between users and their open WebSocket connections on THIS node only.
 *
 * A user can have multiple connections (multiple tabs/devices), so it's UserId → Set<WebSocket>.
 * This is purely local — it has no awareness of connections on other chat-server nodes.
 * Used by IncomingMessageRouter to determine which local sockets to push messages to.
 */
public final class ConnectionRegistry {

    private static final ConnectionRegistry INSTANCE = new ConnectionRegistry();

    private final ConcurrentHashMap<UserId, Set<WebSocket>> connections = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<WebSocket, UserId> reverseMap = new ConcurrentHashMap<>();

    private ConnectionRegistry() {}

    public static ConnectionRegistry instance() {
        return INSTANCE;
    }

    public void register(UserId userId, WebSocket conn) {
        connections.computeIfAbsent(userId, k -> ConcurrentHashMap.newKeySet()).add(conn);
        reverseMap.put(conn, userId);
    }

    public void unregister(WebSocket conn) {
        UserId userId = reverseMap.remove(conn);
        if (userId != null) {
            Set<WebSocket> userConns = connections.get(userId);
            if (userConns != null) {
                userConns.remove(conn);
                if (userConns.isEmpty()) {
                    connections.remove(userId);
                }
            }
        }
    }

    public UserId getUserId(WebSocket conn) {
        return reverseMap.get(conn);
    }

    public Set<WebSocket> getConnections(UserId userId) {
        return connections.getOrDefault(userId, Set.of());
    }

    public boolean isLocallyConnected(UserId userId) {
        Set<WebSocket> conns = connections.get(userId);
        return conns != null && !conns.isEmpty();
    }

    public Set<UserId> allConnectedUsers() {
        return connections.keySet();
    }

    public boolean hasNoOtherConnections(UserId userId) {
        Set<WebSocket> conns = connections.get(userId);
        return conns == null || conns.isEmpty();
    }
}
