package com.chat.dynamo;

import com.chat.config.ServerConfig;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.dynamodb.DynamoDbClient;
import software.amazon.awssdk.services.dynamodb.model.*;

import java.net.URI;
import java.util.List;

public final class DynamoClientProvider {

    private DynamoClientProvider() {}

    public static DynamoDbClient create(ServerConfig config) {
        return DynamoDbClient.builder()
            .endpointOverride(URI.create(config.dynamoEndpoint()))
            .region(Region.of(config.dynamoRegion()))
            .credentialsProvider(StaticCredentialsProvider.create(
                AwsBasicCredentials.create("local", "local")))
            .build();
    }

    public static void ensureTableExists(DynamoDbClient client, String tableName) {
        try {
            client.describeTable(DescribeTableRequest.builder().tableName(tableName).build());
            System.out.println("Table " + tableName + " already exists");
        } catch (ResourceNotFoundException e) {
            createTable(client, tableName);
            System.out.println("Created table " + tableName);
        }
    }

    private static void createTable(DynamoDbClient client, String tableName) {
        client.createTable(CreateTableRequest.builder()
            .tableName(tableName)
            .keySchema(
                KeySchemaElement.builder().attributeName("PK").keyType(KeyType.HASH).build(),
                KeySchemaElement.builder().attributeName("SK").keyType(KeyType.RANGE).build()
            )
            .attributeDefinitions(
                AttributeDefinition.builder().attributeName("PK").attributeType(ScalarAttributeType.S).build(),
                AttributeDefinition.builder().attributeName("SK").attributeType(ScalarAttributeType.S).build(),
                AttributeDefinition.builder().attributeName("GSI1PK").attributeType(ScalarAttributeType.S).build(),
                AttributeDefinition.builder().attributeName("GSI1SK").attributeType(ScalarAttributeType.S).build()
            )
            .globalSecondaryIndexes(GlobalSecondaryIndex.builder()
                .indexName("GSI1")
                .keySchema(
                    KeySchemaElement.builder().attributeName("GSI1PK").keyType(KeyType.HASH).build(),
                    KeySchemaElement.builder().attributeName("GSI1SK").keyType(KeyType.RANGE).build()
                )
                .projection(Projection.builder().projectionType(ProjectionType.ALL).build())
                .provisionedThroughput(ProvisionedThroughput.builder()
                    .readCapacityUnits(5L).writeCapacityUnits(5L).build())
                .build())
            .provisionedThroughput(ProvisionedThroughput.builder()
                .readCapacityUnits(5L).writeCapacityUnits(5L).build())
            .build());
    }
}
