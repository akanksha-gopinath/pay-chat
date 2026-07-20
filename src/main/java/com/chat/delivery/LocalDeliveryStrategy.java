package com.chat.delivery;

import com.chat.json.JsonCodec;
import com.chat.model.ConversationId;
import com.chat.model.Message;
import com.chat.model.UserId;
import com.chat.repository.MembershipRepository;
import com.chat.websocket.ConnectionRegistry;
import org.java_websocket.WebSocket;

import java.util.Map;
import java.util.Set;

public final class LocalDeliveryStrategy implements DeliveryStrategy {

    private final ConnectionRegistry registry;
    private final MembershipRepository membershipRepo;

    public LocalDeliveryStrategy(ConnectionRegistry registry, MembershipRepository membershipRepo) {
        this.registry = registry;
        this.membershipRepo = membershipRepo;
    }

    @Override
    public void deliver(Message message, ConversationId convId) {
        Set<UserId> members = membershipRepo.getMembers(convId);
        String json = JsonCodec.toJson(Map.of(
            "type", "MESSAGE",
            "conversationId", convId.value(),
            "messageId", message.id().value(),
            "senderId", message.senderId().value(),
            "body", message.body(),
            "timestamp", message.timestamp()
        ));

        for (UserId member : members) {
            for (WebSocket ws : registry.getConnections(member)) {
                ws.send(json);
            }
        }
    }
}
