package com.chat.ulid;

import com.chat.model.MessageId;

import java.security.SecureRandom;

public final class UlidGenerator {

    private static final char[] ENCODING = "0123456789ABCDEFGHJKMNPQRSTVWXYZ".toCharArray();
    private static final UlidGenerator INSTANCE = new UlidGenerator();
    private static final SecureRandom RANDOM = new SecureRandom();

    private long lastTimestamp = -1;
    private final byte[] lastRandomness = new byte[10];

    private UlidGenerator() {}

    public static UlidGenerator instance() {
        return INSTANCE;
    }

    public synchronized MessageId next() {
        long now = System.currentTimeMillis();
        if (now == lastTimestamp) {
            incrementRandomness();
        } else {
            lastTimestamp = now;
            RANDOM.nextBytes(lastRandomness);
        }
        return new MessageId(encode(now, lastRandomness));
    }

    private void incrementRandomness() {
        for (int i = lastRandomness.length - 1; i >= 0; i--) {
            lastRandomness[i]++;
            if (lastRandomness[i] != 0) break;
        }
    }

    private String encode(long timestamp, byte[] randomness) {
        char[] result = new char[26];

        // Encode 48-bit timestamp into 10 base32 characters (most significant first)
        for (int i = 9; i >= 0; i--) {
            result[i] = ENCODING[(int) (timestamp & 0x1F)];
            timestamp >>>= 5;
        }

        // Encode 80-bit randomness into 16 base32 characters
        // Process 5 bits at a time from the 10 bytes
        long hi = 0;
        for (int i = 0; i < 5; i++) {
            hi = (hi << 8) | (randomness[i] & 0xFF);
        }
        long lo = 0;
        for (int i = 5; i < 10; i++) {
            lo = (lo << 8) | (randomness[i] & 0xFF);
        }

        for (int i = 25; i >= 18; i--) {
            result[i] = ENCODING[(int) (lo & 0x1F)];
            lo >>>= 5;
        }
        for (int i = 17; i >= 10; i--) {
            result[i] = ENCODING[(int) (hi & 0x1F)];
            hi >>>= 5;
        }

        return new String(result);
    }
}
