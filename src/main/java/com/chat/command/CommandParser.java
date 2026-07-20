package com.chat.command;

import com.chat.json.JsonCodec;
import com.chat.model.ConversationId;
import com.chat.model.ConversationType;
import com.chat.model.MessageId;
import com.chat.model.UserId;
import org.json.JSONObject;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

public final class CommandParser {

    public InboundCommand parse(String json, UserId senderId) {
        JSONObject obj = JsonCodec.parse(json);
        String type = JsonCodec.getString(obj, "type");
        if (type == null) {
            throw new IllegalArgumentException("Missing 'type' field");
        }

        return switch (type) {
            case "SEND_MESSAGE" -> new SendMessageCommand(
                senderId,
                new ConversationId(requireString(obj, "conversationId")),
                requireString(obj, "body"),
                requireString(obj, "clientMsgId")
            );
            case "CREATE_CONVERSATION" -> {
                List<String> participantList = JsonCodec.getStringList(obj, "participants");
                Set<UserId> participants = new HashSet<>();
                participants.add(senderId);
                for (String p : participantList) {
                    participants.add(new UserId(p));
                }
                yield new CreateConversationCommand(
                    senderId,
                    ConversationType.valueOf(requireString(obj, "conversationType")),
                    participants,
                    JsonCodec.getString(obj, "name"),
                    requireString(obj, "clientReqId")
                );
            }
            case "MARK_READ" -> new MarkReadCommand(
                senderId,
                new ConversationId(requireString(obj, "conversationId")),
                new MessageId(requireString(obj, "lastReadMessageId"))
            );
            case "TYPING" -> new TypingCommand(
                senderId,
                new ConversationId(requireString(obj, "conversationId"))
            );
            case "FETCH_HISTORY" -> {
                String before = JsonCodec.getString(obj, "beforeMessageId");
                yield new FetchHistoryCommand(
                    senderId,
                    new ConversationId(requireString(obj, "conversationId")),
                    before != null ? new MessageId(before) : null,
                    JsonCodec.getInt(obj, "limit", 50)
                );
            }
            case "HEARTBEAT" -> new HeartbeatCommand(senderId);
            default -> throw new IllegalArgumentException("Unknown command type: " + type);
        };
    }

    private String requireString(JSONObject obj, String key) {
        String val = JsonCodec.getString(obj, key);
        if (val == null || val.isBlank()) {
            throw new IllegalArgumentException("Missing required field: " + key);
        }
        return val;
    }
}
