package com.chat.presence;

import com.chat.model.UserId;
import com.chat.websocket.ConnectionRegistry;

public final class PresenceHeartbeatTask implements Runnable {

    private final ConnectionRegistry registry;
    private final PresenceManager presenceManager;

    public PresenceHeartbeatTask(ConnectionRegistry registry, PresenceManager presenceManager) {
        this.registry = registry;
        this.presenceManager = presenceManager;
    }

    @Override
    public void run() {
        for (UserId userId : registry.allConnectedUsers()) {
            presenceManager.refreshHeartbeat(userId);
        }
    }
}
