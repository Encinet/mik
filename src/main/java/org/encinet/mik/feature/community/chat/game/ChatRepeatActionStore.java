package org.encinet.mik.feature.community.chat.game;

import org.encinet.mik.feature.community.chat.model.ChatChannel;
import net.kyori.adventure.key.Key;

import java.time.Duration;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

final class ChatRepeatActionStore {

    private static final long ACTION_LIFETIME_MILLIS = Duration.ofMinutes(10).toMillis();

    private final Map<Key, RepeatAction> actions = new ConcurrentHashMap<>();

    public Key register(String message, ChatChannel channel, UUID senderId, UUID targetId) {
        long now = System.currentTimeMillis();
        actions.entrySet().removeIf(entry -> entry.getValue().expiredAtMillis() <= now);
        Key id = Key.key("mik", "chat/repeat/" + UUID.randomUUID());
        actions.put(id, new RepeatAction(message, channel, senderId, targetId, now + ACTION_LIFETIME_MILLIS));
        return id;
    }

    public Optional<RepeatAction> resolve(Key identifier) {
        RepeatAction action = actions.get(identifier);
        if (action == null) {
            return Optional.empty();
        }
        if (action.expiredAtMillis() > System.currentTimeMillis()) {
            return Optional.of(action);
        }
        actions.remove(identifier, action);
        return Optional.empty();
    }

    public void forgetPrivateActions(UUID playerId) {
        actions.entrySet().removeIf(entry -> entry.getValue().includesPrivateParticipant(playerId));
    }

    public void clear() {
        actions.clear();
    }

    record RepeatAction(String message, ChatChannel channel, UUID senderId, UUID targetId, long expiredAtMillis) {

        UUID privateTargetFor(UUID playerId) {
            if (channel != ChatChannel.PRIVATE) {
                return null;
            }
            if (senderId.equals(playerId)) {
                return targetId;
            }
            if (targetId.equals(playerId)) {
                return senderId;
            }
            return null;
        }

        boolean includesPrivateParticipant(UUID playerId) {
            return channel == ChatChannel.PRIVATE && (senderId.equals(playerId) || targetId.equals(playerId));
        }
    }
}
