package com.chat;

import com.chat.command.*;
import com.chat.config.ServerConfig;
import com.chat.delivery.CompositeDeliveryStrategy;
import com.chat.delivery.DeliveryStrategy;
import com.chat.delivery.RedisDeliveryStrategy;
import com.chat.dynamo.DynamoClientProvider;
import com.chat.factory.DirectConversationFactory;
import com.chat.factory.GroupConversationFactory;
import com.chat.handler.*;
import com.chat.presence.PresenceHeartbeatTask;
import com.chat.presence.PresenceManager;
import com.chat.pubsub.IncomingMessageRouter;
import com.chat.pubsub.RedisSubscriber;
import com.chat.pubsub.SubscriptionManager;
import com.chat.redis.RedisConnectionPool;
import com.chat.repository.*;
import com.chat.ulid.UlidGenerator;
import com.chat.websocket.ChatWebSocketServer;
import com.chat.websocket.ConnectionRegistry;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import software.amazon.awssdk.services.dynamodb.DynamoDbClient;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

public final class ChatServer {

    private static ChatWebSocketServer wsServer;
    private static RedisSubscriber redisSubscriber;
    private static RedisConnectionPool redisPool;
    private static DynamoDbClient dynamoClient;
    private static ScheduledExecutorService heartbeatScheduler;

    public static void main(String[] args) throws Exception {
        ServerConfig config = ServerConfig.fromEnv();
        System.out.println("Starting PayChat server...");
        System.out.println("  HTTP port: " + config.httpPort());
        System.out.println("  WS port:   " + config.wsPort());
        System.out.println("  Redis:     " + config.redisHost() + ":" + config.redisPort());
        System.out.println("  DynamoDB:  " + config.dynamoEndpoint());

        // Initialize infrastructure
        redisPool = new RedisConnectionPool(config.redisHost(), config.redisPort());
        dynamoClient = DynamoClientProvider.create(config);
        DynamoClientProvider.ensureTableExists(dynamoClient, config.tableName());

        // Repositories
        MessageRepository messageRepo = new DynamoMessageRepository(dynamoClient, config.tableName());
        ConversationRepository conversationRepo = new DynamoConversationRepository(dynamoClient, config.tableName());
        MembershipRepository membershipRepo = new DynamoMembershipRepository(dynamoClient, config.tableName());

        // Singletons
        ConnectionRegistry registry = ConnectionRegistry.instance();
        PresenceManager presenceManager = PresenceManager.instance();
        presenceManager.initialize(redisPool);

        // Pub/sub
        var routerExecutor = Executors.newFixedThreadPool(4, r -> {
            Thread t = new Thread(r, "msg-router");
            t.setDaemon(true);
            return t;
        });
        IncomingMessageRouter router = new IncomingMessageRouter(registry, membershipRepo);
        redisSubscriber = new RedisSubscriber(redisPool, router, presenceManager, routerExecutor);
        SubscriptionManager subscriptionManager = new SubscriptionManager(redisSubscriber);

        // Delivery
        RedisDeliveryStrategy redisDelivery = new RedisDeliveryStrategy(redisPool);
        DeliveryStrategy deliveryStrategy = new CompositeDeliveryStrategy(redisDelivery);

        // Command handlers
        CommandDispatcher dispatcher = new CommandDispatcher();
        dispatcher.register(SendMessageCommand.class,
            new SendMessageHandler(messageRepo, membershipRepo, deliveryStrategy, UlidGenerator.instance()));
        dispatcher.register(CreateConversationCommand.class,
            new CreateConversationHandler(
                new DirectConversationFactory(),
                new GroupConversationFactory(),
                conversationRepo, membershipRepo, subscriptionManager, registry));
        dispatcher.register(FetchHistoryCommand.class, new FetchHistoryHandler(messageRepo));
        dispatcher.register(TypingCommand.class, new TypingHandler(redisPool));
        dispatcher.register(HeartbeatCommand.class, new HeartbeatHandler(presenceManager));
        dispatcher.register(MarkReadCommand.class, new MarkReadHandler());

        // WebSocket server
        CommandParser parser = new CommandParser();
        wsServer = new ChatWebSocketServer(
            config.wsPort(), dispatcher, parser, registry,
            presenceManager, membershipRepo, conversationRepo, subscriptionManager);
        presenceManager.addObserver(wsServer);
        wsServer.start();

        // Redis subscriber
        redisSubscriber.start();

        // Heartbeat scheduler
        heartbeatScheduler = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r, "heartbeat");
            t.setDaemon(true);
            return t;
        });
        heartbeatScheduler.scheduleAtFixedRate(
            new PresenceHeartbeatTask(registry, presenceManager),
            15, 15, TimeUnit.SECONDS);

        // HTTP server for static files
        startHttpServer(config.httpPort());

        // Shutdown hook
        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            System.out.println("Shutting down...");
            try { wsServer.stop(1000); } catch (Exception e) { /* ignore */ }
            redisSubscriber.stop();
            for (var userId : registry.allConnectedUsers()) {
                presenceManager.markOffline(userId);
            }
            heartbeatScheduler.shutdown();
            routerExecutor.shutdown();
            redisPool.close();
            dynamoClient.close();
            System.out.println("Shutdown complete");
        }, "shutdown-hook"));

        System.out.println("PayChat server ready!");
        Thread.currentThread().join();
    }

    private static void startHttpServer(int port) throws IOException {
        HttpServer http = HttpServer.create(new InetSocketAddress(port), 0);
        http.createContext("/", ChatServer::serveStaticFile);
        http.setExecutor(Executors.newFixedThreadPool(2));
        http.start();
        System.out.println("HTTP server started on port " + port);
    }

    private static void serveStaticFile(HttpExchange exchange) throws IOException {
        String path = exchange.getRequestURI().getPath();
        if ("/".equals(path)) path = "/index.html";

        String resourcePath = "/static" + path;
        try (InputStream is = ChatServer.class.getResourceAsStream(resourcePath)) {
            if (is == null) {
                String msg = "Not found";
                exchange.sendResponseHeaders(404, msg.length());
                exchange.getResponseBody().write(msg.getBytes());
                exchange.getResponseBody().close();
                return;
            }
            byte[] content = is.readAllBytes();
            exchange.getResponseHeaders().set("Content-Type", mimeType(path));
            exchange.sendResponseHeaders(200, content.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(content);
            }
        }
    }

    private static String mimeType(String path) {
        if (path.endsWith(".html")) return "text/html; charset=utf-8";
        if (path.endsWith(".js")) return "application/javascript; charset=utf-8";
        if (path.endsWith(".css")) return "text/css; charset=utf-8";
        return "application/octet-stream";
    }
}
