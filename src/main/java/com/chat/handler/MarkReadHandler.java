package com.chat.handler;

import com.chat.command.MarkReadCommand;
import org.java_websocket.WebSocket;

public final class MarkReadHandler implements CommandHandler<MarkReadCommand> {

    @Override
    public void handle(MarkReadCommand cmd, WebSocket sender) {
        // TODO: persist last-read marker in DynamoDB
        // For now, acknowledge silently
    }
}
