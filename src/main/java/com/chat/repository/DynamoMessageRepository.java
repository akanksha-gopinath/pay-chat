package com.chat.repository;

import com.chat.model.ConversationId;
import com.chat.model.Message;
import com.chat.model.MessageId;
import com.chat.model.UserId;
import software.amazon.awssdk.services.dynamodb.DynamoDbClient;
import software.amazon.awssdk.services.dynamodb.model.AttributeValue;
import software.amazon.awssdk.services.dynamodb.model.PutItemRequest;
import software.amazon.awssdk.services.dynamodb.model.QueryRequest;
import software.amazon.awssdk.services.dynamodb.model.QueryResponse;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public final class DynamoMessageRepository implements MessageRepository {

    private final DynamoDbClient client;
    private final String tableName;

    public DynamoMessageRepository(DynamoDbClient client, String tableName) {
        this.client = client;
        this.tableName = tableName;
    }

    @Override
    public void save(Message message) {
        Map<String, AttributeValue> item = new HashMap<>();
        item.put("PK", attr("CONV#" + message.conversationId().value()));
        item.put("SK", attr("MSG#" + message.id().value()));
        item.put("senderId", attr(message.senderId().value()));
        item.put("body", attr(message.body()));
        item.put("timestamp", attrN(message.timestamp()));

        client.putItem(PutItemRequest.builder()
            .tableName(tableName)
            .item(item)
            .build());
    }

    @Override
    public List<Message> fetchMessages(ConversationId convId, int limit) {
        QueryResponse response = client.query(QueryRequest.builder()
            .tableName(tableName)
            .keyConditionExpression("PK = :pk AND begins_with(SK, :skPrefix)")
            .expressionAttributeValues(Map.of(
                ":pk", attr("CONV#" + convId.value()),
                ":skPrefix", attr("MSG#")
            ))
            .scanIndexForward(false)
            .limit(limit)
            .build());

        return toMessages(response, convId);
    }

    @Override
    public List<Message> fetchMessagesBefore(ConversationId convId, MessageId before, int limit) {
        QueryResponse response = client.query(QueryRequest.builder()
            .tableName(tableName)
            .keyConditionExpression("PK = :pk AND SK < :beforeSk")
            .expressionAttributeValues(Map.of(
                ":pk", attr("CONV#" + convId.value()),
                ":beforeSk", attr("MSG#" + before.value())
            ))
            .scanIndexForward(false)
            .limit(limit)
            .build());

        return toMessages(response, convId);
    }

    private List<Message> toMessages(QueryResponse response, ConversationId convId) {
        List<Message> messages = new ArrayList<>();
        for (Map<String, AttributeValue> item : response.items()) {
            String sk = item.get("SK").s();
            String msgId = sk.substring("MSG#".length());
            messages.add(new Message(
                new MessageId(msgId),
                convId,
                new UserId(item.get("senderId").s()),
                item.get("body").s(),
                Long.parseLong(item.get("timestamp").n())
            ));
        }
        return messages;
    }

    private static AttributeValue attr(String value) {
        return AttributeValue.builder().s(value).build();
    }

    private static AttributeValue attrN(long value) {
        return AttributeValue.builder().n(String.valueOf(value)).build();
    }
}
