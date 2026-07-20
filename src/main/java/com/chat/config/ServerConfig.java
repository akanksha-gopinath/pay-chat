package com.chat.config;

public record ServerConfig(
    int httpPort,
    int wsPort,
    String redisHost,
    int redisPort,
    String dynamoEndpoint,
    String dynamoRegion,
    String tableName
) {
    public static ServerConfig fromEnv() {
        return new ServerConfig(
            intEnv("HTTP_PORT", 8080),
            intEnv("WS_PORT", 8081),
            env("REDIS_HOST", "localhost"),
            intEnv("REDIS_PORT", 6379),
            env("DYNAMO_ENDPOINT", "http://localhost:8000"),
            env("DYNAMO_REGION", "us-east-1"),
            env("DYNAMO_TABLE", "ChatTable")
        );
    }

    private static String env(String key, String defaultValue) {
        String val = System.getenv(key);
        return val != null && !val.isBlank() ? val : defaultValue;
    }

    private static int intEnv(String key, int defaultValue) {
        String val = System.getenv(key);
        return val != null && !val.isBlank() ? Integer.parseInt(val) : defaultValue;
    }
}
