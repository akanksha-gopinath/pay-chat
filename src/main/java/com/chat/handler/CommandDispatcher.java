package com.chat.handler;

import com.chat.command.InboundCommand;
import org.java_websocket.WebSocket;

import java.util.HashMap;
import java.util.Map;

public final class CommandDispatcher {

    private final Map<Class<? extends InboundCommand>, CommandHandler<?>> handlers = new HashMap<>();

    public <T extends InboundCommand> void register(Class<T> type, CommandHandler<T> handler) {
        handlers.put(type, handler);
    }

    @SuppressWarnings("unchecked")
    public void dispatch(InboundCommand command, WebSocket sender) {
        CommandHandler handler = handlers.get(command.getClass());
        if (handler == null) {
            throw new IllegalStateException("No handler registered for " + command.getClass().getSimpleName());
        }
        handler.handle(command, sender);
    }
}
