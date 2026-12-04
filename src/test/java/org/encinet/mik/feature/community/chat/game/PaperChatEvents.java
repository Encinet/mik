package org.encinet.mik.feature.community.chat.game;

import io.papermc.paper.chat.ChatRenderer;
import io.papermc.paper.event.player.AsyncChatEvent;
import io.papermc.paper.event.player.AbstractChatEvent;
import net.kyori.adventure.audience.Audience;
import net.kyori.adventure.chat.ChatType;
import net.kyori.adventure.text.Component;
import java.util.HashSet;
import java.util.function.Consumer;

/** Follow the two Paper event stages and let native delivery begin only for an accepted final event. */
final class PaperChatEvents {
    private PaperChatEvents() {}

    static void finish(GameChatController game, AsyncChatEvent source) {
        finish(game, source, _ -> {});
    }

    static void finish(GameChatController game, AsyncChatEvent source, Consumer<AbstractChatEvent> edit) {
        finish(game, source, edit, _ -> {});
    }

    static void finish(GameChatController game, AsyncChatEvent source, Consumer<AbstractChatEvent> edit,
            Consumer<AbstractChatEvent> afterHandoff) {
        var event = new AsyncChatEvent(false, source.getPlayer(), new HashSet<>(source.viewers()), source.renderer(), source.message(),
                source.originalMessage(), source.signedMessage());
        event.setCancelled(source.isCancelled());
        edit.accept(event);
        game.acceptNative(event);
        afterHandoff.accept(event);
        if (!event.isCancelled()) {
            var name = Component.text(source.getPlayer().getName());
            ((ChatRenderer.ViewerUnaware) event.renderer()).render(source.getPlayer(), name, event.message());
            var type = ChatType.CHAT.bind(name);
            for (Audience viewer : event.viewers()) viewer.sendMessage(event.signedMessage(), type);
        }
    }
}
