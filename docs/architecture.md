# PayChat Architecture

## Overview

PayChat is a horizontally-scalable real-time chat system. Multiple server nodes share
state through Redis Pub/Sub (real-time messaging) and DynamoDB (persistence). A user
can connect to any node and communicate with users on any other node.

## Core Concepts

### Node

A single running instance of the chat server JVM. Each node has its own:
- WebSocket server (accepts client connections)
- RedisSubscriber (2 daemon threads listening to Redis)
- SubscriptionManager (ref-counted channel subscriptions)
- ConnectionRegistry (tracks which users are connected to THIS node)

In docker-compose, `chat-server-1` and `chat-server-2` are two separate nodes.

### Channel

A Redis Pub/Sub channel. Messages published to a channel are delivered to all
subscribers in real-time. Channels are just strings — they're created implicitly
when someone subscribes or publishes to them.

## Message Flow

```
┌─────────────────────────────────────────────────────────────────────────┐
│                           Redis Server                                   │
│                                                                         │
│  Channels:                                                              │
│    chat:conv:<id>        ← chat messages                                │
│    chat:typing:<id>      ← typing indicators                            │
│    chat:presence:<uid>   ← online/offline notifications                 │
│    chat:events           ← cluster-wide events (new conversations)      │
│    __keyevent@0__:expired ← Redis notifies when any key's TTL expires   │
└──────────────────────────────────┬──────────────────────────────────────┘
                                   │
              ┌────────────────────┼────────────────────┐
              │                    │                     │
              ▼                    ▼                     ▼
┌──────────────────────┐  ┌──────────────────────┐  ┌──────────────────────┐
│   chat-server-1      │  │   chat-server-2      │  │   chat-server-N      │
│                      │  │                      │  │                      │
│ Thread 1: msg sub    │  │ Thread 1: msg sub    │  │ Thread 1: msg sub    │
│ Thread 2: presence   │  │ Thread 2: presence   │  │ Thread 2: presence   │
│                      │  │                      │  │                      │
│ Users: Alice, Bob    │  │ Users: Charlie       │  │ Users: ...           │
└──────────────────────┘  └──────────────────────┘  └──────────────────────┘
```

### Sending a Message

1. **Alice** types a message and her browser sends it over WebSocket to **chat-server-1**
2. `SendMessageHandler` persists it to DynamoDB
3. `RedisDeliveryStrategy` publishes it to `chat:conv:<conversationId>`
4. **All nodes** subscribed to that channel receive it via their `RedisSubscriber` (Thread 1)
5. Each node's `IncomingMessageRouter` checks its `ConnectionRegistry` for local members
6. The message is pushed to matching WebSocket connections

```
Alice (WS on node 1) → SendMessageHandler → DynamoDB (persist)
                                           → Redis PUBLISH "chat:conv:X" payload
                                                    ↓
                        Node 1 receives it → pushes to Alice + Bob (local)
                        Node 2 receives it → pushes to Charlie (local)
```

### Creating a Conversation

1. Client sends `CREATE_CONVERSATION` command over WebSocket
2. `CreateConversationHandler`:
   - Persists to DynamoDB (conversation + membership)
   - Subscribes **this node** to `chat:conv:<newId>` + `chat:typing:<newId>`
   - Publishes `CONVERSATION_CREATED` to `chat:events`
3. **All other nodes** receive the event on their always-subscribed `chat:events` channel
4. Each node checks: "do I have any of these participants connected locally?"
   - YES → subscribe to the new conversation's channels
   - NO → ignore (no wasted subscriptions)

### Presence Detection

Uses Redis key TTL as a heartbeat mechanism — no explicit "I'm offline" messages needed.

```
User connects:
  → SETEX "presence:alice" 30 "ONLINE"   (key with 30s TTL)
  → PUBLISH "chat:presence:alice" "ONLINE"

Every ~15s (heartbeat):
  → SETEX "presence:alice" 30 "ONLINE"   (refreshes TTL)

User disconnects (or server crashes):
  → No more heartbeats
  → After 30s, Redis expires the key
  → Redis fires keyspace notification: __keyevent@0__:expired → "presence:alice"
  → Thread 2 on some node picks it up
  → PresenceManager publishes "chat:presence:alice" "OFFLINE"
  → All nodes with interested users get notified
```

This is **self-healing**: if a server crashes without cleanup, presence corrects itself
within 30 seconds.

## Subscription Lifecycle

### On WebSocket Connect

```
User connects to this node
  ├── ConnectionRegistry: register(userId, webSocket)
  ├── PresenceManager: markOnline(userId)
  ├── For each conversation the user belongs to:
  │     └── SubscriptionManager: subscribeToConversation(convId)
  │           └── refCount++ → if was 0, actually subscribe at Redis level
  └── For each contact (member of shared conversations):
        └── SubscriptionManager: subscribeToPresence(contactId)
              └── refCount++ → if was 0, actually subscribe at Redis level
```

### On WebSocket Disconnect

```
User disconnects
  ├── ConnectionRegistry: unregister(webSocket)
  └── If no other connections remain for this user on this node:
        ├── PresenceManager: markOffline(userId)
        ├── For each conversation:
        │     └── SubscriptionManager: unsubscribeFromConversation(convId)
        │           └── refCount-- → if now 0, actually unsubscribe at Redis level
        └── For each contact:
              └── SubscriptionManager: unsubscribeFromPresence(contactId)
                    └── refCount-- → if now 0, actually unsubscribe at Redis level
```

## Key Design Decisions

### Why Redis Pub/Sub (not Streams)?

- Messages are ephemeral — if no one is listening, they're lost (acceptable for real-time chat;
  messages are persisted to DynamoDB separately)
- Simpler model: no consumer groups, no offsets, no acknowledgments
- Lower latency for real-time delivery

### Why ref-counted subscriptions?

A node with 100 users in the same conversation should subscribe to that channel once,
not 100 times. The `SubscriptionManager` ensures exactly one Redis subscription per
channel per node.

### Why two subscriber threads?

The keyspace notification channel (`__keyevent@0__:expired`) is static — it never changes.
The message channels are dynamic — they're added/removed as users connect/disconnect.
Separating them keeps the logic simple and avoids edge cases around the dynamic
subscribe/unsubscribe interfering with the presence listener.

### Why dedicated (non-pooled) connections for subscribers?

`jedis.subscribe()` hijacks the connection permanently — it enters a blocking read loop
and can't be used for anything else. Pooled connections are meant to be borrowed and
returned quickly. Subscriber connections live for the lifetime of the server.

### Why DynamoDB for persistence?

- Horizontally scalable (matches the multi-node design)
- Single-table design with composite keys for efficient access patterns
- No connection pooling complexity (HTTP-based)

## Thread Model (per node)

| Thread(s) | Purpose |
|-----------|---------|
| `redis-msg-subscriber` (1) | Blocked in Redis read loop for chat/typing/presence/events |
| `redis-presence-subscriber` (1) | Blocked in Redis read loop for keyspace notifications |
| `msg-router` pool (4) | Routes received messages to local WebSockets |
| WebSocket threads (managed by Java-WebSocket) | Accept connections, read frames, call onMessage |
| HTTP threads (2) | Serve static files |
