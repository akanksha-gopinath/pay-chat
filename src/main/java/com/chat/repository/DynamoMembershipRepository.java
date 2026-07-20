package com.chat.repository;

import com.chat.model.ConversationId;
import com.chat.model.UserId;
import software.amazon.awssdk.services.dynamodb.DynamoDbClient;
import software.amazon.awssdk.services.dynamodb.model.*;

import java.util.*;

public final class DynamoMembershipRepository implements MembershipRepository {

    private final DynamoDbClient client;
    private final String tableName;

    public DynamoMembershipRepository(DynamoDbClient client, String tableName) {
        this.client = client;
        this.tableName = tableName;
    }

    @Override
    public void addMembers(ConversationId convId, Set<UserId> userIds) {
        long now = System.currentTimeMillis();
        List<TransactWriteItem> items = new ArrayList<>();

        for (UserId userId : userIds) {
            // Member entry under conversation
            Map<String, AttributeValue> memberItem = new HashMap<>();
            memberItem.put("PK", attr("CONV#" + convId.value()));
            memberItem.put("SK", attr("MEMBER#" + userId.value()));
            memberItem.put("joinedAt", attrN(now));
            items.add(TransactWriteItem.builder()
                .put(Put.builder().tableName(tableName).item(memberItem).build())
                .build());

            // Conversation entry under user
            Map<String, AttributeValue> userItem = new HashMap<>();
            userItem.put("PK", attr("USER#" + userId.value()));
            userItem.put("SK", attr("CONV#" + convId.value()));
            userItem.put("joinedAt", attrN(now));
            items.add(TransactWriteItem.builder()
                .put(Put.builder().tableName(tableName).item(userItem).build())
                .build());
        }

        client.transactWriteItems(TransactWriteItemsRequest.builder()
            .transactItems(items)
            .build());
    }

    @Override
    public Set<UserId> getMembers(ConversationId convId) {
        QueryResponse response = client.query(QueryRequest.builder()
            .tableName(tableName)
            .keyConditionExpression("PK = :pk AND begins_with(SK, :skPrefix)")
            .expressionAttributeValues(Map.of(
                ":pk", attr("CONV#" + convId.value()),
                ":skPrefix", attr("MEMBER#")
            ))
            .build());

        Set<UserId> members = new HashSet<>();
        for (Map<String, AttributeValue> item : response.items()) {
            String sk = item.get("SK").s();
            members.add(new UserId(sk.substring("MEMBER#".length())));
        }
        return members;
    }

    @Override
    public Set<ConversationId> getConversationsForUser(UserId userId) {
        QueryResponse response = client.query(QueryRequest.builder()
            .tableName(tableName)
            .keyConditionExpression("PK = :pk AND begins_with(SK, :skPrefix)")
            .expressionAttributeValues(Map.of(
                ":pk", attr("USER#" + userId.value()),
                ":skPrefix", attr("CONV#")
            ))
            .build());

        Set<ConversationId> conversations = new HashSet<>();
        for (Map<String, AttributeValue> item : response.items()) {
            String sk = item.get("SK").s();
            conversations.add(new ConversationId(sk.substring("CONV#".length())));
        }
        return conversations;
    }

    private static AttributeValue attr(String value) {
        return AttributeValue.builder().s(value).build();
    }

    private static AttributeValue attrN(long value) {
        return AttributeValue.builder().n(String.valueOf(value)).build();
    }
}
