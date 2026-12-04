package org.encinet.mik.feature.community.chat.game;

import net.kyori.adventure.audience.Audience;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.HoverEvent;
import net.kyori.adventure.text.format.TextColor;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.encinet.mik.feature.community.chat.model.ChatItemSnapshot;
import org.encinet.mik.feature.community.chat.model.ChatMessage;
import org.encinet.mik.feature.community.chat.model.ChatOrigin;
import org.encinet.mik.feature.community.chat.model.ChatSender;
import org.encinet.mik.feature.community.chat.render.ChatMessageFormatter.PlayerView;
import org.encinet.mik.feature.community.chat.render.ChatMessageFormatter.Presentation;
import org.encinet.mik.feature.player.profile.PlayerNameRenderer;
import org.encinet.mik.feature.player.profile.PlayerNameTagRenderer;
import org.encinet.mik.feature.player.profile.PlayerSourceRenderer;
import org.encinet.mik.shared.i18n.Language;
import org.encinet.mik.shared.i18n.LanguageService;

import java.util.Map;
import java.util.UUID;

/** Captures current player identity and language for game rendering on the primary thread. */
final class GameChatPresentation {
    private final LanguageService language;
    private final PlayerNameTagRenderer names;
    private final PlayerSourceRenderer sources;

    GameChatPresentation(LanguageService language, PlayerNameTagRenderer names, PlayerSourceRenderer sources) {
        this.language = language;
        this.names = names;
        this.sources = sources;
    }

    Language viewerLanguage(Audience viewer) {
        return viewer instanceof Player player ? language.language(player) : Language.DEFAULT;
    }

    Presentation presentation(ChatMessage message, Map<ChatItemSnapshot, HoverEvent<HoverEvent.ShowItem>> items) {
        return new Presentation(person(message.sender(), message.origin() == ChatOrigin.Player.MINECRAFT),
                person(message.target(), false), items::get);
    }

    private PlayerView person(ChatSender identity, boolean game) {
        if (identity == null || identity.minecraftId().isEmpty()) return null;
        var id = identity.minecraftId().orElseThrow();
        var player = Bukkit.getPlayer(id);
        return player == null ? describeOffline(id, identity.minecraftName()) : describeGame(player, id, game);
    }

    private PlayerView describeGame(Player player, UUID id, boolean game) {
        return new PlayerView(player.getName(), PlayerNameRenderer.playerName(player),
                names.captureStyle(player, names.current(id)), game && sources.isBedrock(id));
    }

    private PlayerView describeOffline(UUID id, String name) {
        var tag = names.current(id);
        if (tag.prefix().isEmpty() && tag.suffix().isEmpty()) return plainName(name, tag.usernameColor());
        return new PlayerView(name, PlayerNameRenderer.clickablePlayerName(Component.text(name), name),
                names.captureStyle(Bukkit.getOfflinePlayer(id), tag), false);
    }

    private static PlayerView plainName(String name, TextColor color) {
        return new PlayerView(name, PlayerNameRenderer.clickablePlayerName(Component.text(name), name),
                PlayerNameTagRenderer.Style.plain(color), false);
    }
}
