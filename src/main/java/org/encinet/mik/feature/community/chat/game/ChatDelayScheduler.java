package org.encinet.mik.feature.community.chat.game;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitTask;
import org.encinet.mik.feature.community.chat.settings.ChatDelayOption;
import org.encinet.mik.feature.community.chat.settings.ChatSettingsStore;
import org.encinet.mik.shared.i18n.LanguageService;
import org.encinet.mik.shared.i18n.Message;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

final class ChatDelayScheduler {

    private final Plugin plugin;
    private final LanguageService languageService;
    private final ChatSettingsStore settingsStore;
    private final Map<UUID, List<BukkitTask>> pendingDelayedMessages = new HashMap<>();
    private boolean active;

    public ChatDelayScheduler(Plugin plugin, LanguageService languageService, ChatSettingsStore settingsStore) {
        this.plugin = plugin;
        this.languageService = languageService;
        this.settingsStore = settingsStore;
    }

    void enable() { active = true; }

    void close() {
        active = false;
        pendingDelayedMessages.values().forEach(tasks -> tasks.forEach(BukkitTask::cancel));
        pendingDelayedMessages.clear();
    }

    void submit(Player player, Consumer<BooleanSupplier> preview, Runnable deliver) {
        if (!active) return;
        var id = player.getUniqueId();
        ChatDelayOption option = settingsStore.get(id).delay();
        if (option.delaySeconds() <= 0) {
            deliver.run();
            return;
        }
        BukkitTask[] scheduled = new BukkitTask[1];
        scheduled[0] = Bukkit.getScheduler().runTaskLater(plugin, () -> {
            remove(id, scheduled[0]);
            if (active && current(player, id)) deliver.run();
        }, option.delaySeconds() * 20L);
        pendingDelayedMessages.computeIfAbsent(id, _ -> new ArrayList<>()).add(scheduled[0]);
        player.sendActionBar(Component.text(languageService.t(player, Message.CHAT_DELAY_QUEUED, option.id()), NamedTextColor.YELLOW));
        preview.accept(() -> pendingDelayedMessages.getOrDefault(id, List.of()).contains(scheduled[0]));
    }

    int cancel(UUID playerId) {
        List<BukkitTask> tasks = pendingDelayedMessages.remove(playerId);
        if (tasks == null) return 0;
        tasks.forEach(BukkitTask::cancel);
        return tasks.size();
    }

    private void remove(UUID playerId, BukkitTask task) {
        List<BukkitTask> tasks = pendingDelayedMessages.get(playerId);
        if (tasks == null) {
            return;
        }
        tasks.remove(task);
        if (tasks.isEmpty()) {
            pendingDelayedMessages.remove(playerId, tasks);
        }
    }

    private static boolean current(Player player, UUID id) {
        return Bukkit.getPlayer(id) == player && player.isOnline();
    }

}
