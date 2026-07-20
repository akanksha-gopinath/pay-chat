package com.chat.pubsub;

import com.chat.json.JsonCodec;
import com.chat.model.ConversationId;
import com.chat.model.Message;
import com.chat.model.MessageId;
import com.chat.model.UserId;
import com.chat.repository.MembershipRepository;
import com.chat.websocket.ConnectionRegistry;
import org.java_websocket.WebSocket;
import org.json.JSONObject;

import java.util.Map;
import java.util.Set;

public final class IncomingMessageRouter {

    private final ConnectionRegistry registry;
    private final MembershipRepository membershipRepo;

    public IncomingMessageRouter(ConnectionRegistry registry, MembershipRepository membershipRepo) {
        this.registry = registry;
        this.membershipRepo = membershipRepo;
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
        UserId sender = new UserId(senderId);
        for (UserId member : members) {
            if (member.equals(sender)) continue;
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
}
