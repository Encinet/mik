package org.encinet.mik.feature.community.chat.game;

import java.security.SecureRandom;
import java.time.Duration;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** The game thread owns short-lived keys for opt-in game delivery. */
public final class GamePrivateKeys {
    public record Scope(String connection, String request, UUID sender, UUID target, String senderSession, String targetSession) { }
    private static final long LIFETIME = Duration.ofSeconds(10).toNanos();
    private final SecureRandom random = new SecureRandom();
    private final Map<Scope, Pending> keys = new HashMap<>();
    private record Pending(byte[] key, long created) { }

    void expire() {
        long now = System.nanoTime();
        keys.values().removeIf(p -> {
            if (now - p.created() < LIFETIME) return false;
            Arrays.fill(p.key(), (byte) 0);
            return true;
        });
    }

    public void clear() {
        keys.values().forEach(p -> Arrays.fill(p.key(), (byte) 0));
        keys.clear();
    }

    public byte[] key(Scope scope, boolean issue) {
        expire();
        if (!issue) {
            var pending = keys.remove(scope);
            return pending == null ? null : pending.key();
        }
        var pending = keys.get(scope);
        if (pending == null) {
            if (keys.size() >= 128) return null;
            var key = new byte[32];
            random.nextBytes(key);
            pending = new Pending(key, System.nanoTime());
            keys.put(scope, pending);
        }
        return pending.key().clone();
    }
}
