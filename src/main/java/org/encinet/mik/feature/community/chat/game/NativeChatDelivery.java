package org.encinet.mik.feature.community.chat.game;

import io.papermc.paper.adventure.PaperAdventure;
import io.papermc.paper.chat.ChatRenderer;
import io.papermc.paper.event.player.AbstractChatEvent;
import net.kyori.adventure.audience.Audience;
import net.kyori.adventure.chat.ChatType;
import net.kyori.adventure.chat.SignedMessage;
import net.kyori.adventure.text.Component;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.OutgoingChatMessage;
import net.minecraft.network.chat.PlayerChatMessage;
import net.minecraft.resources.ResourceKey;
import org.bukkit.craftbukkit.entity.CraftPlayer;
import org.bukkit.entity.Player;

import java.util.Set;
import java.util.function.BiConsumer;

/** Transfers final native delivery to the asynchronous chat workflow, retaining its signature and renderer. */
record NativeChatDelivery(ChatRenderer renderer, SignedMessage signed, ChatType.Bound type, Set<Audience> viewers) {
    static void handoff(AbstractChatEvent event, BiConsumer<Component, NativeChatDelivery> accepted) {
        var renderer = event.renderer();
        // Paper invokes a viewer-unaware renderer once, after final cancellation and before iterating viewers.
        // Leave the real audience available for event listeners until that point.
        event.renderer(ChatRenderer.viewerUnaware((_, _, body) -> {
            var viewers = Set.copyOf(event.viewers());
            event.viewers().clear();
            if (!viewers.isEmpty()) event.viewers().add(new Audience() {
                @Override public void sendMessage(SignedMessage signed, ChatType.Bound type) {
                    accepted.accept(body, new NativeChatDelivery(renderer, signed, type, viewers));
                }
            });
            return body;
        }));
    }

    boolean send(Player sender, Audience viewer, Component line) {
        if (signed instanceof PlayerChatMessage.AdventureView nativeMessage) {
            var message = nativeMessage.playerChatMessage();
            var unsigned = PaperAdventure.asVanilla(line);
            if (sender instanceof CraftPlayer source && viewer instanceof CraftPlayer recipient) {
                var player = recipient.getHandle();
                boolean filter = source.getHandle().shouldFilterMessageTo(player);
                if (message.filter(filter).isFullyFiltered()) return false;
                var key = ResourceKey.create(Registries.CHAT_TYPE, PaperAdventure.asVanilla(type.type().key()));
                var bound = net.minecraft.network.chat.ChatType.bind(key, player.level().registryAccess(), PaperAdventure.asVanilla(type.name()));
                player.sendChatMessage(OutgoingChatMessage.create(message), filter, bound, unsigned);
            } else viewer.sendMessage(message.withUnsignedContent(unsigned).adventureView(), type);
        } else viewer.sendMessage(line);
        return true;
    }

    boolean customRenderer() { return !(renderer instanceof ChatRenderer.Default); }

    Component render(Player sender, Component body, Audience viewer) {
        return renderer.render(sender, type.name(), body, viewer);
    }
}
