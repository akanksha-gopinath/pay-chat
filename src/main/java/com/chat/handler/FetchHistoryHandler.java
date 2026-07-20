package com.chat.handler;

import com.chat.command.FetchHistoryCommand;
import com.chat.json.JsonCodec;
import com.chat.model.Message;
import com.chat.repository.MessageRepository;
import org.java_websocket.WebSocket;

import java.util.List;
import java.util.Map;

public final class FetchHistoryHandler implements CommandHandler<FetchHistoryCommand> {

    private final MessageRepository messageRepo;

    public FetchHistoryHandler(MessageRepository messageRepo) {
        this.messageRepo = messageRepo;
    }

    @Override
    public void handle(FetchHistoryCommand cmd, WebSocket sender) {
        List<Message> messages;
        if (cmd.beforeMessageId() != null) {
            messages = messageRepo.fetchMessagesBefore(cmd.conversationId(), cmd.beforeMessageId(), cmd.limit());
        } else {
            messages = messageRepo.fetchMessages(cmd.conversationId(), cmd.limit());
        }

        List<Map<String, Object>> msgList = messages.stream()
            .map(m -> Map.<String, Object>of(
                "messageId", m.id().value(),
                "senderId", m.senderId().value(),
                "body", m.body(),
                "timestamp", m.timestamp()
            ))
            .toList();

        sender.send(JsonCodec.toJson(Map.of(
            "type", "HISTORY",
            "conversationId", cmd.conversationId().value(),
            "messages", msgList,
            "hasMore", messages.size() == cmd.limit()
        )));
    }
}
