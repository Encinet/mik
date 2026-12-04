package org.encinet.mik.feature.community.chat.game;

import org.encinet.mik.feature.community.chat.model.ChatChannel;
import net.kyori.adventure.key.Key;

import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ChatRepeatActionStoreTest {

    private static final UUID ALICE = UUID.fromString("11111111-1111-1111-1111-111111111111");
    private static final UUID BOB = UUID.fromString("22222222-2222-2222-2222-222222222222");
    private static final UUID EVE = UUID.fromString("33333333-3333-3333-3333-333333333333");

    @Test
    void resolvesARepeatActionByItsCustomClickIdentifier() {
        ChatRepeatActionStore store = new ChatRepeatActionStore();
        Key pending = store.register("same", ChatChannel.PUBLIC, ALICE, null);
        ChatRepeatActionStore.RepeatAction action = store.resolve(pending).orElseThrow();

        assertEquals("same", action.message());
        assertEquals(ChatChannel.PUBLIC, action.channel());
        assertFalse(store.resolve(Key.key("other", pending.value())).isPresent());
        assertTrue(store.resolve(Key.key("mik", "menu/" + UUID.randomUUID())).isEmpty());
        assertTrue(store.resolve(Key.key("mik", "chat/repeat/not-a-uuid")).isEmpty());
        assertTrue(store.resolve(Key.key("mik", "chat/repeat/" + UUID.randomUUID())).isEmpty());
    }

    @Test
    void allowsOnlyTheOriginalPrivateConversationParticipantsToRepeat() {
        ChatRepeatActionStore store = new ChatRepeatActionStore();
        Key pending = store.register("same", ChatChannel.PRIVATE, ALICE, BOB);
        ChatRepeatActionStore.RepeatAction action = store.resolve(pending).orElseThrow();

        assertEquals(BOB, action.privateTargetFor(ALICE));
        assertEquals(ALICE, action.privateTargetFor(BOB));
        assertEquals(null, action.privateTargetFor(EVE));
    }

    @Test
    void forgetRemovesPrivateActionsForAPlayer() {
        ChatRepeatActionStore store = new ChatRepeatActionStore();
        Key privateAction = store.register("same", ChatChannel.PRIVATE, ALICE, BOB);
        Key publicAction = store.register("same", ChatChannel.PUBLIC, ALICE, null);

        store.forgetPrivateActions(ALICE);

        assertTrue(store.resolve(privateAction).isEmpty());
        assertTrue(store.resolve(publicAction).isPresent());
    }

    @Test
    void clearRemovesSharedActions() {
        var store = new ChatRepeatActionStore();
        var id = store.register("staff", ChatChannel.STAFF, ALICE, null);
        assertEquals(ChatChannel.STAFF, store.resolve(id).orElseThrow().channel());
        store.clear();
        assertTrue(store.resolve(id).isEmpty());
    }
}
