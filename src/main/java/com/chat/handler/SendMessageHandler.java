package com.chat.handler;

import com.chat.command.SendMessageCommand;
import com.chat.delivery.DeliveryStrategy;
import com.chat.json.JsonCodec;
import com.chat.model.Message;
import com.chat.model.MessageId;
import com.chat.repository.MessageRepository;
import com.chat.repository.MembershipRepository;
import com.chat.ulid.UlidGenerator;
import org.java_websocket.WebSocket;

import java.util.Map;

public final class SendMessageHandler implements CommandHandler<SendMessageCommand> {

    private final MessageRepository messageRepo;
    private final MembershipRepository membershipRepo;
    private final DeliveryStrategy deliveryStrategy;
    private final UlidGenerator ulidGen;

    public SendMessageHandler(MessageRepository messageRepo,
                              MembershipRepository membershipRepo,
                              DeliveryStrategy deliveryStrategy,
                              UlidGenerator ulidGen) {
        this.messageRepo = messageRepo;
        this.membershipRepo = membershipRepo;
        this.deliveryStrategy = deliveryStrategy;
        this.ulidGen = ulidGen;
    }

    @Override
    public void handle(SendMessageCommand cmd, WebSocket sender) {
        // Verify sender is a member
        var members = membershipRepo.getMembers(cmd.conversationId());
        if (!members.contains(cmd.senderId())) {
            sender.send(JsonCodec.toJson(Map.of(
                "type", "ERROR",
                "code", "NOT_A_MEMBER",
                "message", "You are not a member of this conversation",
                "refClientMsgId", cmd.clientMsgId()
            )));
            return;
        }

        MessageId msgId = ulidGen.next();
        long timestamp = System.currentTimeMillis();

        Message message = new Message(
            msgId,
            cmd.conversationId(),
            cmd.senderId(),
            cmd.body(),
            timestamp
        );

        // Persist
        messageRepo.save(message);

        // ACK to sender
        sender.send(JsonCodec.toJson(Map.of(
            "type", "MESSAGE_ACK",
            "clientMsgId", cmd.clientMsgId(),
            "messageId", msgId.value(),
            "timestamp", timestamp
        )));

        // Deliver to all (via Redis pub/sub)
        deliveryStrategy.deliver(message, cmd.conversationId());
    }
}
