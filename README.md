# PayChat

A multi-node real-time chat server built with Java 17, WebSockets, Redis Pub/Sub, and DynamoDB.

## Architecture

Multiple chat-server instances coordinate through Redis Pub/Sub, enabling horizontal scaling. Users connect via WebSocket to any node; messages are delivered across the cluster in real-time.

See [docs/architecture.md](docs/architecture.md) for a detailed explanation of the system design.

## Tech Stack

- **Java 17** with no framework (plain sockets + threads)
- **Java-WebSocket 1.5.6** for client connections
- **Jedis 5.1.0** for Redis communication
- **AWS DynamoDB** for persistence (conversations, messages, membership)
- **Redis 7** for Pub/Sub messaging and presence TTL

## Prerequisites

- Java 17+
- Docker & Docker Compose (for Redis and DynamoDB Local)

## Running Locally

### Start infrastructure (Redis + DynamoDB Local):

```bash
docker-compose up redis dynamodb-local -d
```

### Run a single server instance:

```bash
./gradlew run
```

Default ports: HTTP 9080, WebSocket 9081.

### Run the full multi-node cluster:

```bash
docker-compose up --build
```

This starts:
- Redis on port 6379
- DynamoDB Local on port 8000
- chat-server-1 on ports 9080 (HTTP) / 9081 (WS)
- chat-server-2 on ports 9082 (HTTP) / 9083 (WS)

### Access the UI:

Open `http://localhost:9080` in a browser tab. Open `http://localhost:9082` in another to test cross-node messaging.

## Environment Variables

| Variable | Default | Description |
|----------|---------|-------------|
| `HTTP_PORT` | 9080 | Static file server port |
| `WS_PORT` | 9081 | WebSocket server port |
| `REDIS_HOST` | localhost | Redis host |
| `REDIS_PORT` | 6379 | Redis port |
| `DYNAMO_ENDPOINT` | http://localhost:8000 | DynamoDB endpoint |
| `DYNAMO_TABLE` | PayChat | DynamoDB table name |

## Testing

### Unit Tests

```bash
./gradlew test
```

### Manual Integration Testing

1. Start the full cluster:
   ```bash
   docker-compose up --build
   ```

2. Open two browser tabs:
   - Tab 1: `http://localhost:9080` (connects to chat-server-1)
   - Tab 2: `http://localhost:9082` (connects to chat-server-2)

3. Test scenarios:

   **Cross-node messaging:**
   - Log in as different users in each tab
   - Create a conversation between them
   - Send messages — they should appear in both tabs in real-time

   **Typing indicators:**
   - Start typing in one tab — the other should show a typing indicator

   **Presence:**
   - Both users should show as "online"
   - Close one tab — the other should show them as "offline" within ~30s (TTL expiry)

   **Multi-tab (same node):**
   - Open two tabs both on `localhost:9080` with the same userId
   - Messages should appear in both tabs

   **Server crash recovery:**
   - Kill one docker container (`docker-compose stop chat-server-1`)
   - The user's presence key will expire after 30s
   - Users on chat-server-2 will see them go offline automatically

### Verifying Redis Pub/Sub

Monitor all Redis messages in real-time:

```bash
docker-compose exec redis redis-cli MONITOR
```

Or subscribe to specific channels:

```bash
docker-compose exec redis redis-cli SUBSCRIBE chat:events
docker-compose exec redis redis-cli PSUBSCRIBE "chat:conv:*"
```

### Verifying Presence Keys

```bash
docker-compose exec redis redis-cli KEYS "presence:*"
docker-compose exec redis redis-cli TTL "presence:<userId>"
```

## Project Structure

```
src/main/java/com/chat/
├── ChatServer.java              # Entry point, wires everything together
├── websocket/
│   ├── ChatWebSocketServer.java # Handles WS connect/disconnect/message
│   └── ConnectionRegistry.java  # Tracks userId ↔ WebSocket mappings (node-local)
├── pubsub/
│   ├── RedisSubscriber.java     # 2 daemon threads listening to Redis channels
│   ├── SubscriptionManager.java # Ref-counted subscribe/unsubscribe
│   └── IncomingMessageRouter.java # Routes Redis messages → local WebSockets
├── delivery/
│   ├── DeliveryStrategy.java    # Interface
│   ├── RedisDeliveryStrategy.java # Publishes messages to Redis
│   └── CompositeDeliveryStrategy.java # Wraps delivery strategies
├── presence/
│   └── PresenceManager.java     # Online/offline via Redis TTL keys
├── handler/                     # Command handlers (send, create, typing, etc.)
├── command/                     # Command types + parser + dispatcher
├── model/                       # Domain objects (Message, Conversation, UserId, etc.)
├── repository/                  # DynamoDB persistence
├── redis/
│   └── RedisConnectionPool.java # Pooled + dedicated Redis connections
└── config/
    └── ServerConfig.java        # Reads environment variables
```
