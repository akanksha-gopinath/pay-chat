package com.chat.handler;

import com.chat.command.InboundCommand;
import org.java_websocket.WebSocket;

public interface CommandHandler<T extends InboundCommand> {
    void handle(T command, WebSocket sender);
}
