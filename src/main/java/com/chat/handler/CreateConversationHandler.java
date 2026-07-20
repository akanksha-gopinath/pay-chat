package com.chat.handler;

import com.chat.command.CreateConversationCommand;
import com.chat.factory.ConversationFactory;
import com.chat.json.JsonCodec;
import com.chat.model.Conversation;
import com.chat.model.ConversationId;
import com.chat.model.ConversationType;
import com.chat.model.UserId;
import com.chat.pubsub.SubscriptionManager;
import com.chat.repository.ConversationRepository;
import com.chat.repository.DynamoConversationRepository;
import com.chat.repository.MembershipRepository;
import com.chat.websocket.ConnectionRegistry;
import org.java_websocket.WebSocket;

import java.util.*;

public final class CreateConversationHandler implements CommandHandler<CreateConversationCommand> {

    private final ConversationFactory directFactory;
    private final ConversationFactory groupFactory;
    private final ConversationRepository conversationRepo;
    private final MembershipRepository membershipRepo;
    private final SubscriptionManager subscriptionManager;
    private final ConnectionRegistry registry;

    public CreateConversationHandler(ConversationFactory directFactory,
                                     ConversationFactory groupFactory,
                                     ConversationRepository conversationRepo,
                                     MembershipRepository membershipRepo,
                                     SubscriptionManager subscriptionManager,
                                     ConnectionRegistry registry) {
        this.directFactory = directFactory;
        this.groupFactory = groupFactory;
        this.conversationRepo = conversationRepo;
        this.membershipRepo = membershipRepo;
        this.subscriptionManager = subscriptionManager;
        this.registry = registry;
    }

    @Override
    public void handle(CreateConversationCommand cmd, WebSocket sender) {
        ConversationFactory factory = switch (cmd.type()) {
            case DIRECT -> directFactory;
            case GROUP -> groupFactory;
        };

        // For direct chats, check if conversation already exists
        if (cmd.type() == ConversationType.DIRECT) {
            List<UserId> pair = new ArrayList<>(cmd.participants());
            Optional<ConversationId> existing = conversationRepo.findDirectConversation(pair.get(0), pair.get(1));
            if (existing.isPresent()) {
                sender.send(JsonCodec.toJson(Map.of(
                    "type", "CONVERSATION_CREATED",
                    "clientReqId", cmd.clientReqId(),
                    "conversation", Map.of(
                        "id", existing.get().value(),
                        "type", "DIRECT",
                        "members", cmd.participants().stream().map(UserId::value).toList()
                    )
                )));
                return;
            }
        }

        Conversation conv = factory.create(cmd.senderId(), cmd.participants(), cmd.name());

        // Persist conversation metadata
        conversationRepo.save(conv);

        // Persist membership (bidirectional)
        membershipRepo.addMembers(conv.id(), cmd.participants());

        // Save direct index for dedup
        if (cmd.type() == ConversationType.DIRECT && conversationRepo instanceof DynamoConversationRepository dynRepo) {
            List<UserId> pair = new ArrayList<>(cmd.participants());
            dynRepo.saveDirectIndex(conv.id(), pair.get(0), pair.get(1));
        }

        // Subscribe this server to the new conversation channel
        subscriptionManager.subscribeToConversation(conv.id());

        // Notify all participants who are locally connected
        List<String> memberIds = cmd.participants().stream().map(UserId::value).toList();
        String response = JsonCodec.toJson(Map.of(
            "type", "CONVERSATION_CREATED",
            "clientReqId", cmd.clientReqId(),
            "conversation", Map.of(
                "id", conv.id().value(),
                "type", conv.type().name(),
                "name", conv.name() != null ? conv.name() : "",
                "members", memberIds
            )
        ));

        for (UserId participant : cmd.participants()) {
            for (WebSocket ws : registry.getConnections(participant)) {
                ws.send(response);
            }
        }
    }
}
