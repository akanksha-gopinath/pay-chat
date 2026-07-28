package com.chat.handler;

import com.chat.command.CreateConversationCommand;
import com.chat.factory.ConversationFactory;
import com.chat.json.JsonCodec;
import com.chat.model.Conversation;
import com.chat.model.ConversationId;
import com.chat.model.ConversationType;
import com.chat.model.UserId;
import com.chat.pubsub.SubscriptionManager;
import com.chat.redis.RedisConnectionPool;
import com.chat.repository.ConversationRepository;
import com.chat.repository.DynamoConversationRepository;
import com.chat.repository.MembershipRepository;
import com.chat.websocket.ConnectionRegistry;
import org.java_websocket.WebSocket;
import redis.clients.jedis.Jedis;

import java.util.*;

/**
 * Handles conversation creation (direct or group).
 *
 * Flow:
 *   1. For direct chats, checks if conversation already exists (dedup).
 *   2. Persists conversation + membership to DynamoDB.
 *   3. Subscribes this node to the new conversation's Redis channels.
 *   4. Publishes CONVERSATION_CREATED to "chat:events" so other nodes can
 *      auto-subscribe if they have participants connected locally.
 */
public final class CreateConversationHandler implements CommandHandler<CreateConversationCommand> {

    private final ConversationFactory directFactory;
    private final ConversationFactory groupFactory;
    private final ConversationRepository conversationRepo;
    private final MembershipRepository membershipRepo;
    private final SubscriptionManager subscriptionManager;
    private final ConnectionRegistry registry;
    private final RedisConnectionPool redisPool;

    public CreateConversationHandler(ConversationFactory directFactory,
                                     ConversationFactory groupFactory,
                                     ConversationRepository conversationRepo,
                                     MembershipRepository membershipRepo,
                                     SubscriptionManager subscriptionManager,
                                     ConnectionRegistry registry,
                                     RedisConnectionPool redisPool) {
        this.directFactory = directFactory;
        this.groupFactory = groupFactory;
        this.conversationRepo = conversationRepo;
        this.membershipRepo = membershipRepo;
        this.subscriptionManager = subscriptionManager;
        this.registry = registry;
        this.redisPool = redisPool;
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

        // Publish to global events channel so all nodes can subscribe and notify their local users
        List<String> memberIds = cmd.participants().stream().map(UserId::value).toList();
        String event = JsonCodec.toJson(Map.of(
            "type", "CONVERSATION_CREATED",
            "clientReqId", cmd.clientReqId(),
            "conversation", Map.of(
                "id", conv.id().value(),
                "type", conv.type().name(),
                "name", conv.name() != null ? conv.name() : "",
                "members", memberIds
            )
        ));

        try (Jedis jedis = redisPool.getConnection()) {
            jedis.publish("chat:events", event);
        }
    }
}
