class ChatClient {
    constructor() {
        this.ws = null;
        this.userId = null;
        this.conversations = [];
        this.presenceMap = {};
        this.activeConversationId = null;
        this.seenMessageIds = new Set();
        this.messagesByConversation = {};
        this.reconnectAttempts = 0;
        this.typingTimers = {};
        this.heartbeatInterval = null;
    }

    connect(userId) {
        this.userId = userId;
        const wsPort = parseInt(location.port) + 1;
        const wsUrl = `ws://${location.hostname}:${wsPort}/ws?userId=${userId}`;
        this.ws = new WebSocket(wsUrl);

        this.ws.onopen = () => {
            this.reconnectAttempts = 0;
            document.getElementById('connection-status').className = 'status-dot online';
        };

        this.ws.onmessage = (event) => {
            const msg = JSON.parse(event.data);
            this.handleServerMessage(msg);
        };

        this.ws.onclose = (event) => {
            document.getElementById('connection-status').className = 'status-dot offline';
            if (event.code !== 4001) {
                this.scheduleReconnect();
            }
        };

        this.ws.onerror = () => {};

        this.startHeartbeat();
    }

    scheduleReconnect() {
        const delay = Math.min(
            1000 * Math.pow(2, this.reconnectAttempts) + Math.random() * 1000,
            30000
        );
        this.reconnectAttempts++;
        setTimeout(() => this.connect(this.userId), delay);
    }

    startHeartbeat() {
        if (this.heartbeatInterval) clearInterval(this.heartbeatInterval);
        this.heartbeatInterval = setInterval(() => {
            if (this.ws && this.ws.readyState === WebSocket.OPEN) {
                this.send({ type: 'HEARTBEAT' });
            }
        }, 15000);
    }

    send(obj) {
        if (this.ws && this.ws.readyState === WebSocket.OPEN) {
            this.ws.send(JSON.stringify(obj));
        }
    }

    handleServerMessage(msg) {
        switch (msg.type) {
            case 'CONNECTED':
                this.onConnected(msg);
                break;
            case 'MESSAGE':
                this.onMessage(msg);
                break;
            case 'MESSAGE_ACK':
                this.onMessageAck(msg);
                break;
            case 'CONVERSATION_CREATED':
                this.onConversationCreated(msg);
                break;
            case 'HISTORY':
                this.onHistory(msg);
                break;
            case 'PRESENCE':
                this.onPresence(msg);
                break;
            case 'TYPING':
                this.onTyping(msg);
                break;
            case 'ERROR':
                console.error('Server error:', msg.code, msg.message);
                break;
        }
    }

    onConnected(msg) {
        this.conversations = msg.conversations || [];
        this.presenceMap = msg.presenceMap || {};
        renderConversationList();
    }

    onMessage(msg) {
        if (this.seenMessageIds.has(msg.messageId)) return;
        this.seenMessageIds.add(msg.messageId);

        const convId = msg.conversationId;
        if (!this.messagesByConversation[convId]) {
            this.messagesByConversation[convId] = [];
        }
        this.messagesByConversation[convId].push(msg);

        if (convId === this.activeConversationId) {
            appendMessage(msg);
            scrollToBottom();
        }
    }

    onMessageAck(msg) {
        // Register the real messageId so the Redis echo gets deduped
        this.seenMessageIds.add(msg.messageId);

        const pending = document.querySelector(`[data-client-id="${msg.clientMsgId}"]`);
        if (pending) {
            pending.removeAttribute('data-client-id');
            pending.classList.remove('pending');
        }
    }

    onConversationCreated(msg) {
        const conv = msg.conversation;
        const exists = this.conversations.find(c => c.id === conv.id);
        if (!exists) {
            this.conversations.push(conv);
            renderConversationList();
        }
        this.selectConversation(conv.id);
        closeModal();
    }

    onHistory(msg) {
        const convId = msg.conversationId;
        if (!this.messagesByConversation[convId]) {
            this.messagesByConversation[convId] = [];
        }
        // Prepend history (older messages first)
        const newMsgs = msg.messages.filter(m => !this.seenMessageIds.has(m.messageId));
        newMsgs.forEach(m => this.seenMessageIds.add(m.messageId));
        // History comes newest-first from server, reverse for display
        newMsgs.reverse();
        this.messagesByConversation[convId] = [...newMsgs, ...this.messagesByConversation[convId]];

        if (convId === this.activeConversationId) {
            renderMessages(convId);
        }
    }

    onPresence(msg) {
        this.presenceMap[msg.userId] = msg.status;
        updatePresenceUI();
    }

    onTyping(msg) {
        if (msg.conversationId !== this.activeConversationId) return;
        if (msg.userId === this.userId) return;

        const indicator = document.getElementById('typing-indicator');
        indicator.textContent = `${msg.userId} is typing...`;
        indicator.classList.remove('hidden');

        if (this.typingTimers[msg.userId]) clearTimeout(this.typingTimers[msg.userId]);
        this.typingTimers[msg.userId] = setTimeout(() => {
            indicator.classList.add('hidden');
        }, 3000);
    }

    sendMessage(body) {
        if (!this.activeConversationId || !body.trim()) return;

        const clientMsgId = crypto.randomUUID();
        this.send({
            type: 'SEND_MESSAGE',
            conversationId: this.activeConversationId,
            body: body.trim(),
            clientMsgId
        });

        // Optimistic render
        const optimistic = {
            messageId: clientMsgId,
            senderId: this.userId,
            body: body.trim(),
            timestamp: Date.now(),
            clientMsgId
        };
        appendMessage(optimistic, true);
        scrollToBottom();
    }

    sendTyping() {
        if (!this.activeConversationId) return;
        this.send({
            type: 'TYPING',
            conversationId: this.activeConversationId
        });
    }

    selectConversation(convId) {
        this.activeConversationId = convId;
        document.getElementById('message-input-area').classList.remove('hidden');

        // Update sidebar active state
        document.querySelectorAll('#conversation-list li').forEach(li => {
            li.classList.toggle('active', li.dataset.convId === convId);
        });

        // Update header
        const conv = this.conversations.find(c => c.id === convId);
        if (conv) {
            document.getElementById('chat-title').textContent = getConversationName(conv);
            updatePresenceUI();
        }

        // Render existing messages or fetch history
        if (this.messagesByConversation[convId] && this.messagesByConversation[convId].length > 0) {
            renderMessages(convId);
        } else {
            document.getElementById('messages').innerHTML = '';
            this.send({
                type: 'FETCH_HISTORY',
                conversationId: convId,
                limit: 50
            });
        }
    }

    createConversation(type, participants, name) {
        this.send({
            type: 'CREATE_CONVERSATION',
            conversationType: type,
            participants,
            name,
            clientReqId: crypto.randomUUID()
        });
    }
}

// UI rendering functions
function renderConversationList() {
    const list = document.getElementById('conversation-list');
    list.innerHTML = '';
    for (const conv of client.conversations) {
        const li = document.createElement('li');
        li.dataset.convId = conv.id;
        if (conv.id === client.activeConversationId) li.classList.add('active');

        const name = document.createElement('span');
        name.className = 'conv-name';
        name.textContent = getConversationName(conv);
        li.appendChild(name);

        if (conv.type === 'DIRECT') {
            const other = conv.members.find(m => m !== client.userId);
            if (other) {
                const dot = document.createElement('span');
                dot.className = `status-dot ${client.presenceMap[other] === 'ONLINE' ? 'online' : 'offline'}`;
                dot.dataset.userId = other;
                li.appendChild(dot);
            }
        }

        li.onclick = () => client.selectConversation(conv.id);
        list.appendChild(li);
    }
}

function getConversationName(conv) {
    if (conv.type === 'GROUP') return conv.name || 'Group';
    const other = conv.members.find(m => m !== client.userId);
    return other || 'Direct Message';
}

function renderMessages(convId) {
    const container = document.getElementById('messages');
    container.innerHTML = '';
    const msgs = client.messagesByConversation[convId] || [];
    for (const msg of msgs) {
        appendMessage(msg);
    }
    scrollToBottom();
}

function appendMessage(msg, optimistic = false) {
    const container = document.getElementById('messages');
    const div = document.createElement('div');
    div.className = `message ${msg.senderId === client.userId ? 'mine' : 'theirs'}`;
    if (optimistic) {
        div.dataset.clientId = msg.clientMsgId;
        div.classList.add('pending');
    }

    if (msg.senderId !== client.userId) {
        const sender = document.createElement('div');
        sender.className = 'sender';
        sender.textContent = msg.senderId;
        div.appendChild(sender);
    }

    const body = document.createElement('div');
    body.textContent = msg.body;
    div.appendChild(body);

    const time = document.createElement('div');
    time.className = 'timestamp';
    time.textContent = new Date(msg.timestamp).toLocaleTimeString();
    div.appendChild(time);

    container.appendChild(div);
}

function scrollToBottom() {
    const container = document.getElementById('messages');
    container.scrollTop = container.scrollHeight;
}

function updatePresenceUI() {
    // Update sidebar dots
    document.querySelectorAll('#conversation-list .status-dot[data-user-id]').forEach(dot => {
        const userId = dot.dataset.userId;
        dot.className = `status-dot ${client.presenceMap[userId] === 'ONLINE' ? 'online' : 'offline'}`;
    });

    // Update chat header presence
    if (client.activeConversationId) {
        const conv = client.conversations.find(c => c.id === client.activeConversationId);
        if (conv && conv.type === 'DIRECT') {
            const other = conv.members.find(m => m !== client.userId);
            if (other) {
                const presenceEl = document.getElementById('chat-presence');
                presenceEl.className = `status-dot ${client.presenceMap[other] === 'ONLINE' ? 'online' : 'offline'}`;
            }
        }
    }
}

function closeModal() {
    document.getElementById('new-chat-modal').classList.add('hidden');
}

// Initialize
const client = new ChatClient();

// Login
document.getElementById('login-btn').onclick = () => {
    const userId = document.getElementById('login-user-id').value.trim();
    if (!userId) return;
    client.connect(userId);
    document.getElementById('login-screen').classList.add('hidden');
    document.getElementById('chat-screen').classList.remove('hidden');
    document.getElementById('current-user').textContent = userId;
};

document.getElementById('login-user-id').onkeydown = (e) => {
    if (e.key === 'Enter') document.getElementById('login-btn').click();
};

// Send message
document.getElementById('send-btn').onclick = () => {
    const input = document.getElementById('message-input');
    client.sendMessage(input.value);
    input.value = '';
};

document.getElementById('message-input').onkeydown = (e) => {
    if (e.key === 'Enter') {
        document.getElementById('send-btn').click();
    } else {
        client.sendTyping();
    }
};

// New chat modal
document.getElementById('new-chat-btn').onclick = () => {
    document.getElementById('new-chat-modal').classList.remove('hidden');
};

document.getElementById('cancel-conv-btn').onclick = closeModal;

document.getElementById('conv-type').onchange = (e) => {
    document.getElementById('group-name-group').classList.toggle('hidden', e.target.value !== 'GROUP');
};

document.getElementById('create-conv-btn').onclick = () => {
    const type = document.getElementById('conv-type').value;
    const participantsStr = document.getElementById('conv-participants').value;
    const name = document.getElementById('conv-name').value;

    const participants = participantsStr.split(',').map(s => s.trim()).filter(Boolean);
    if (participants.length === 0) return;

    client.createConversation(type, participants, name || null);
};
