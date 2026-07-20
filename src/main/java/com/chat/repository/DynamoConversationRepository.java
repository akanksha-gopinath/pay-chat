package com.chat.repository;

import com.chat.model.Conversation;
import com.chat.model.ConversationId;
import com.chat.model.ConversationType;
import com.chat.model.UserId;
import software.amazon.awssdk.services.dynamodb.DynamoDbClient;
import software.amazon.awssdk.services.dynamodb.model.*;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

public final class DynamoConversationRepository implements ConversationRepository {

    private final DynamoDbClient client;
    private final String tableName;

    public DynamoConversationRepository(DynamoDbClient client, String tableName) {
        this.client = client;
        this.tableName = tableName;
    }

    @Override
    public void save(Conversation conversation) {
        Map<String, AttributeValue> item = new HashMap<>();
        item.put("PK", attr("CONV#" + conversation.id().value()));
        item.put("SK", attr("META"));
        item.put("type", attr(conversation.type().name()));
        item.put("createdAt", attrN(conversation.createdAt()));
        if (conversation.name() != null) {
            item.put("name", attr(conversation.name()));
        }

        client.putItem(PutItemRequest.builder()
            .tableName(tableName)
            .item(item)
            .build());
    }

    @Override
    public Optional<Conversation> findById(ConversationId id) {
        GetItemResponse response = client.getItem(GetItemRequest.builder()
            .tableName(tableName)
            .key(Map.of(
                "PK", attr("CONV#" + id.value()),
                "SK", attr("META")
            ))
            .build());

        if (!response.hasItem() || response.item().isEmpty()) {
            return Optional.empty();
        }

        Map<String, AttributeValue> item = response.item();
        return Optional.of(new Conversation(
            id,
            ConversationType.valueOf(item.get("type").s()),
            item.containsKey("name") ? item.get("name").s() : null,
            Long.parseLong(item.get("createdAt").n())
        ));
    }

    @Override
    public Optional<ConversationId> findDirectConversation(UserId user1, UserId user2) {
        String sortedPair = sortedPairKey(user1, user2);

        QueryResponse response = client.query(QueryRequest.builder()
            .tableName(tableName)
            .indexName("GSI1")
            .keyConditionExpression("GSI1PK = :pk")
            .expressionAttributeValues(Map.of(
                ":pk", attr("DIRECT#" + sortedPair)
            ))
            .limit(1)
            .build());

        if (response.items().isEmpty()) {
            return Optional.empty();
        }

        String sk = response.items().get(0).get("GSI1SK").s();
        return Optional.of(new ConversationId(sk.substring("CONV#".length())));
    }

    public void saveDirectIndex(ConversationId convId, UserId user1, UserId user2) {
        String sortedPair = sortedPairKey(user1, user2);
        Map<String, AttributeValue> item = new HashMap<>();
        item.put("PK", attr("DIRECT#" + sortedPair));
        item.put("SK", attr("CONV#" + convId.value()));
        item.put("GSI1PK", attr("DIRECT#" + sortedPair));
        item.put("GSI1SK", attr("CONV#" + convId.value()));

        client.putItem(PutItemRequest.builder()
            .tableName(tableName)
            .item(item)
            .conditionExpression("attribute_not_exists(PK)")
            .build());
    }

    private String sortedPairKey(UserId user1, UserId user2) {
        String a = user1.value();
        String b = user2.value();
        return a.compareTo(b) < 0 ? a + "#" + b : b + "#" + a;
    }

    private static AttributeValue attr(String value) {
        return AttributeValue.builder().s(value).build();
    }

    private static AttributeValue attrN(long value) {
        return AttributeValue.builder().n(String.valueOf(value)).build();
    }
}
