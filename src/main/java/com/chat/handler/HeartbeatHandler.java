package com.chat.handler;

import com.chat.command.HeartbeatCommand;
import com.chat.presence.PresenceManager;
import org.java_websocket.WebSocket;

public final class HeartbeatHandler implements CommandHandler<HeartbeatCommand> {

    private final PresenceManager presenceManager;

    public HeartbeatHandler(PresenceManager presenceManager) {
        this.presenceManager = presenceManager;
    }

    @Override
    public void handle(HeartbeatCommand cmd, WebSocket sender) {
        presenceManager.refreshHeartbeat(cmd.senderId());
    }
}
