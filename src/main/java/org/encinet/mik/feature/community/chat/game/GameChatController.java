package org.encinet.mik.feature.community.chat.game;

import io.papermc.paper.connection.PlayerGameConnection;
import io.papermc.paper.event.player.AbstractChatEvent;
import io.papermc.paper.event.player.AsyncChatEvent;
import io.papermc.paper.event.player.ChatEvent;
import io.papermc.paper.event.player.PlayerCustomClickEvent;
import io.papermc.paper.plugin.lifecycle.event.LifecycleEventManager;
import net.kyori.adventure.audience.Audience;
import net.kyori.adventure.chat.SignedMessage;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.Plugin;
import org.encinet.mik.feature.community.chat.game.ChatRelay.Outcome;
import org.encinet.mik.feature.community.chat.game.GameChatDirectory.Participant;
import org.encinet.mik.feature.community.chat.input.AdventureComponentImporter;
import org.encinet.mik.feature.community.chat.input.GameChatInput;
import org.encinet.mik.feature.community.chat.menu.ChatSettingsMenu;
import org.encinet.mik.feature.community.chat.model.ChatAudience;
import org.encinet.mik.feature.community.chat.model.ChatChannel;
import org.encinet.mik.feature.community.chat.model.ChatContent;
import org.encinet.mik.feature.community.chat.model.ChatDelivery;
import org.encinet.mik.feature.community.chat.model.ChatMentions;
import org.encinet.mik.feature.community.chat.model.ChatMessage;
import org.encinet.mik.feature.community.chat.model.ChatMessageId;
import org.encinet.mik.feature.community.chat.model.ChatNode;
import org.encinet.mik.feature.community.chat.model.ChatOrigin;
import org.encinet.mik.feature.community.chat.model.ChatPresence;
import org.encinet.mik.feature.community.chat.model.ChatSender;
import org.encinet.mik.feature.community.chat.model.ChatStyle;
import org.encinet.mik.feature.community.chat.render.ChatMessageFormatter.Presentation;
import org.encinet.mik.feature.community.chat.render.ChatMessageFormatter;
import org.encinet.mik.feature.community.chat.settings.ChatSettingsStore;
import org.encinet.mik.feature.player.guidance.TipScope;
import org.encinet.mik.feature.player.profile.PlayerNameTagRenderer;
import org.encinet.mik.feature.player.profile.PlayerSourceRenderer;
import org.encinet.mik.shared.i18n.Language;
import org.encinet.mik.shared.i18n.LanguageService;
import org.encinet.mik.shared.i18n.Message;
import org.encinet.mik.shared.menu.MenuPanel;
import org.encinet.mik.shared.role.RolePermissions;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiConsumer;
import java.util.function.BiPredicate;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.logging.Level;

public final class GameChatController implements Listener {

    private final GameChatDirectory directory;
    private final Predicate<UUID> allowance;
    private final GameChatService messages;
    private final AdventureComponentImporter componentImporter = new AdventureComponentImporter();
    private final GameChatInput input = new GameChatInput();
    private final Set<Player> announced = Collections.newSetFromMap(new IdentityHashMap<>());

    private final Plugin plugin;
    private final LanguageService languageService;
    private final GameMentionNotifier mentionNotifier;
    private final ChatSettingsStore settingsStore;
    private final GameChatPresentation gamePresentation;
    private final ChatSettingsMenu settingsMenu;
    private final ChatMessageFormatter formatter;
    private final ChatDelayScheduler delayScheduler;
    private final ChatRepeatTracker repeatTracker = new ChatRepeatTracker();
    private final ChatRepeatActionStore repeatActionStore = new ChatRepeatActionStore();
    private final Consumer<Player> privateCommandSent;
    private final BiPredicate<UUID, String> menuChatInput;
    private final Map<SignedMessage, NativeRoute> pendingTransactions =
            Collections.synchronizedMap(new WeakHashMap<>());
    private final Map<UUID, ChatChannelState> channelStates =
            new ConcurrentHashMap<>();
    private final Map<UUID, UUID> lastPrivatePartner = new ConcurrentHashMap<>();
    private boolean active;

    public GameChatController(Plugin plugin, GameChatDirectory directory, GameMentionNotifier mentionNotifier,
                      LanguageService languageService,
                      ChatSettingsStore settingsStore,
                      PlayerNameTagRenderer nameTags, PlayerSourceRenderer sources,
                      GameChatService messages,
                      TipScope tips, BiPredicate<UUID, String> menuChatInput, Predicate<UUID> allowance) {
        this.plugin = plugin;
        this.directory = directory;
        this.allowance = allowance;
        this.languageService = languageService;
        this.mentionNotifier = mentionNotifier;
        this.settingsStore = settingsStore;
        this.menuChatInput = java.util.Objects.requireNonNull(menuChatInput, "menuChatInput");
        this.gamePresentation = new GameChatPresentation(languageService, nameTags, sources);
        this.messages = java.util.Objects.requireNonNull(messages, "messages");
        this.settingsMenu = new ChatSettingsMenu(languageService, settingsStore);
        this.formatter = new ChatMessageFormatter(languageService, sources);
        this.delayScheduler = new ChatDelayScheduler(plugin, languageService, settingsStore);
        privateCommandSent = ChatTips.privateChannel(plugin, tips, this::isPublicChannel);
    }

    public void enable() {
        delayScheduler.enable();
        for (Player player : Bukkit.getOnlinePlayers()) {
            if (directory.eligible(player)) announced.add(player);
        }
        Bukkit.getPluginManager().registerEvents(this, plugin);
        active = true;
        plugin.getLogger().info("ChatModule enabled");
    }

    public void disable() {
        active = false;
        HandlerList.unregisterAll(this);
        delayScheduler.close();
        pendingTransactions.clear();
        repeatActionStore.clear();
        repeatTracker.clear();
        channelStates.clear();
        lastPrivatePartner.clear();
        announced.clear();
    }

    public void registerCommands(LifecycleEventManager<Plugin> lifecycleManager) {
        new GameChatCommands(this, languageService).register(lifecycleManager);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onChatRoute(AsyncChatEvent event) {
        Player sender = event.getPlayer();
        boolean gameOnly = directory.gameOnly(sender.getUniqueId());
        String original = PlainTextComponentSerializer.plainText().serialize(event.originalMessage());
        if (!gameOnly && menuChatInput.test(sender.getUniqueId(), original)) {
            event.setCancelled(true);
            return;
        }
        if (!directory.eligible(sender)) {
            event.setCancelled(true);
            return;
        }
        ChatChannelState state = gameOnly ? ChatChannelState.publicChannel()
                : channelStates.getOrDefault(sender.getUniqueId(), ChatChannelState.publicChannel());
        var route = resolveChannel(sender, state);
        if (route == null) {
            event.setCancelled(true);
            return;
        }
        var expected = directory.gameRecipients(route.audience(), sender.getUniqueId(), Optional.empty());
        Set<Player> channelAudience = GameChatService.sessions(expected.values());
        event.viewers().removeIf(viewer -> viewer instanceof Player
                ? !channelAudience.contains(viewer)
                : state.channel() != ChatChannel.PUBLIC || !directory.canSee(null, sender.getUniqueId()));
        Set<Player> viewers = playersIn(event.viewers());
        if (!allowGameMessage(sender)) {
            event.setCancelled(true);
            return;
        }
        pendingTransactions.put(event.signedMessage(), new NativeRoute(sender, state, channelAudience, viewers, gameOnly));
    }

    /** Compatibility hook for Paper's final synchronous chat event, fired after AsyncChatEvent. */
    @Deprecated
    @EventHandler(priority = EventPriority.HIGHEST)
    public void onSynchronousChat(ChatEvent event) {
        acceptNative(event);
    }

    void acceptNative(AbstractChatEvent event) {
        var route = pendingTransactions.remove(event.signedMessage());
        if (event.isCancelled()) return;
        if (route == null || event.getPlayer() != route.sender()) {
            event.setCancelled(true);
            return;
        }
        NativeChatDelivery.handoff(event, (body, delivery) -> {
            var finalViewers = playersIn(delivery.viewers());
            var permitted = GameChatService.sessions(finalViewers.stream().filter(route.viewers()::contains).toList());
            boolean share = !route.gameOnly() && GameChatService.sameSessions(route.viewers(), route.channelAudience())
                    && GameChatService.sameSessions(finalViewers, route.channelAudience());
            submit(route.sender(), body, route.state(), new GameChatService.Scope(Optional.of(permitted), share), null, delivery);
        });
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onPlayerJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        if (directory.eligible(player) && announced.add(player)) publishPresence(player, true);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onPlayerQuit(PlayerQuitEvent event) {
        Player player = event.getPlayer();
        UUID playerId = player.getUniqueId();
        if (announced.remove(player)) publishPresence(player, false);
        channelStates.remove(playerId);
        lastPrivatePartner.remove(playerId);
        settingsStore.forget(playerId);
        delayScheduler.cancel(playerId);
        repeatTracker.forget(playerId);
        repeatActionStore.forgetPrivateActions(playerId);
        plugin.getServer().getScheduler().runTask(plugin, () -> informPrivateChannelsTargeting(playerId));
    }

    private void publishPresence(Player player, boolean joined) {
        if (!directory.allowed(player.getUniqueId(), player.getName())) return;
        messages.publishPresence(new ChatPresence(ChatMessageId.random(), Instant.now(), player.getUniqueId(),
                player.getName(), joined));
    }

    public MenuPanel settingsPanel(Player player, Runnable redraw) {
        return settingsMenu.panel(player, redraw);
    }

    private ResolvedChannel resolveChannel(Player sender, ChatChannelState state) {
        if (state.channel() == ChatChannel.STAFF && !directory.staff(sender)) {
            replyToCurrentSession(sender, Message.CHAT_STAFF_PERMISSION_MISSING, NamedTextColor.RED);
            return null;
        }
        UUID author = sender.getUniqueId();
        if (state.channel() != ChatChannel.PRIVATE) return new ResolvedChannel(ChatAudience.of(state.channel(), author, null), null);
        var peer = directory.peer(author, state.targetId());
        if (peer == null) {
            replyToCurrentSession(sender, Message.CHAT_PRIVATE_TARGET_OFFLINE, NamedTextColor.RED);
            return null;
        }
        return new ResolvedChannel(ChatAudience.of(state.channel(), author, peer.playerUuid()),
                ChatSender.minecraft(peer.playerUuid(), peer.name()));
    }

    void toggleStaff(Player player) {
        ChatChannelState current = channelStates.getOrDefault(player.getUniqueId(), ChatChannelState.publicChannel());
        if (current.channel() == ChatChannel.STAFF) {
            switchPublic(player);
            return;
        }
        channelStates.put(player.getUniqueId(), ChatChannelState.staff());
        player.sendMessage(Component.text(languageService.t(player, Message.STAFFCHAT_ENTER), NamedTextColor.GREEN));
    }

    void switchPublic(Player player) {
        channelStates.put(player.getUniqueId(), ChatChannelState.publicChannel());
        player.sendMessage(Component.text(languageService.t(player, Message.CHAT_PUBLIC_ENTER), NamedTextColor.YELLOW));
    }

    void switchPrivateOrShowUsage(Player player) {
        ChatChannelState current = channelStates.get(player.getUniqueId());
        if (current != null && current.channel() == ChatChannel.PRIVATE) {
            switchPublic(player);
            return;
        }
        player.sendMessage(Component.text("/msg <player> [message]", NamedTextColor.YELLOW));
    }

    void switchPrivate(Player sender, String targetName) {
        Participant target = directory.findPeer(sender.getUniqueId(), targetName);
        if (target == null) {
            sender.sendMessage(Component.text(languageService.t(sender, Message.CHAT_PRIVATE_TARGET_NOT_FOUND, targetName), NamedTextColor.RED)); return;
        }
        if (target.playerUuid().equals(sender.getUniqueId())) {
            sender.sendMessage(Component.text(languageService.t(sender, Message.CHAT_PRIVATE_SELF), NamedTextColor.RED)); return;
        }
        ChatChannelState current = channelStates.get(sender.getUniqueId());
        if (current != null && current.channel() == ChatChannel.PRIVATE && target.playerUuid().equals(current.targetId())) {
            switchPublic(sender); return;
        }
        channelStates.put(sender.getUniqueId(), ChatChannelState.privateChannel(target.playerUuid()));
        sender.sendMessage(Component.text(languageService.t(sender, Message.CHAT_PRIVATE_ENTER, target.name()), NamedTextColor.GREEN));
    }

    void sendTemporaryPrivateCommand(Player sender, String targetName, String plainMessage) {
        Participant target = directory.findPeer(sender.getUniqueId(), targetName);
        if (target == null) {
            sender.sendMessage(Component.text(languageService.t(sender, Message.CHAT_PRIVATE_TARGET_NOT_FOUND, targetName), NamedTextColor.RED)); return;
        }
        if (target.playerUuid().equals(sender.getUniqueId())) {
            sender.sendMessage(Component.text(languageService.t(sender, Message.CHAT_PRIVATE_SELF), NamedTextColor.RED)); return;
        }
        submitCommand(sender, plainMessage, ChatChannelState.privateChannel(target.playerUuid()),
                isPublicChannel(sender) ? privateCommandSent : null);
    }

    private boolean isPublicChannel(Player player) {
        ChatChannelState state = channelStates.get(player.getUniqueId());
        return state == null || state.channel() == ChatChannel.PUBLIC;
    }

    void sendTemporaryPublicCommand(Player sender, String plainMessage) {
        submitCommand(sender, plainMessage, ChatChannelState.publicChannel(), null);
    }


    void sendStaffCommand(Player sender, String plainMessage) {
        if (!directory.staff(sender)) {
            sender.sendMessage(Component.text(languageService.t(sender, Message.CHAT_STAFF_PERMISSION_MISSING), NamedTextColor.RED));
            return;
        }
        submitCommand(sender, plainMessage, ChatChannelState.staff(), null);
    }


    void switchReply(Player sender) {
        UUID targetId = lastPrivatePartner.get(sender.getUniqueId());
        Participant target = targetId == null ? null : directory.peer(sender.getUniqueId(), targetId);
        if (target == null) {
            sender.sendMessage(Component.text(languageService.t(sender, Message.CHAT_PRIVATE_NO_REPLY_TARGET), NamedTextColor.RED));
            return;
        }
        switchPrivate(sender, target.name());
    }

    void sendReplyCommand(Player sender, String plainMessage) {
        UUID targetId = lastPrivatePartner.get(sender.getUniqueId());
        Participant target = targetId == null ? null : directory.peer(sender.getUniqueId(), targetId);
        if (target == null) {
            sender.sendMessage(Component.text(languageService.t(sender, Message.CHAT_PRIVATE_NO_REPLY_TARGET), NamedTextColor.RED));
            return;
        }
        submitCommand(sender, plainMessage, ChatChannelState.privateChannel(target.playerUuid()), null);
    }

    private PreparedChat prepareMessage(Player sender, Component body, ResolvedChannel route) {
        var imported = componentImporter.importComponent(body);
        String source = imported.plainText().strip();
        if (source.isEmpty() || source.length() > 4_000) return null;
        boolean confined = directory.gameOnly(sender.getUniqueId());
        var content = confined ? new ChatContent(List.of(new ChatNode.Text(source,
                ChatStyle.EMPTY, true))) : input.markup(imported, RolePermissions.isMember(sender));
        if (content.plainText().isBlank()) return null;
        var message = new ChatMessage(ChatMessageId.random(), ChatOrigin.Player.MINECRAFT,
                ChatSender.minecraft(sender.getUniqueId(), sender.getName()), route.audience().channel(), route.target(),
                Instant.now(), content);
        var inventory = input.inventory(sender, content);
        return new PreparedChat(message, source, gamePresentation.presentation(message, inventory.hovers()), inventory);
    }

    private Set<Player> playersIn(Set<Audience> viewers) {
        return GameChatService.sessions(viewers.stream().filter(Player.class::isInstance).map(Player.class::cast).toList());
    }

    private void recordPrivatePartners(UUID sender, UUID target) {
        lastPrivatePartner.put(sender, target);
        lastPrivatePartner.put(target, sender);
        if (lastPrivatePartner.size() > 2048) lastPrivatePartner.keySet().removeIf(id -> Bukkit.getPlayer(id) == null);
    }

    private void sendDelayedPreview(Player sender, Component body, ChatChannelState state, GameChatService.Scope scope,
            BooleanSupplier pending) {
        var route = resolveChannel(sender, state);
        if (route == null) return;
        var draft = prepareMessage(sender, body, route);
        if (draft == null) return;
        resolve(sender, draft, scope, (message, _) -> {
            if (pending.getAsBoolean()) sender.sendMessage(Component.text(languageService.t(sender, Message.CHAT_DELAY_PREVIEW_MARKER) + " ", NamedTextColor.YELLOW)
                        .append(formatter.message(message, draft.presentation(), gamePresentation.viewerLanguage(sender), null, draft.source())));
        });
    }

    private void submitCommand(Player player, String text, ChatChannelState state, Consumer<Player> onAccepted) {
        if (directory.gameOnly(player.getUniqueId()) || !directory.eligible(player) || !allowGameMessage(player)) return;
        submit(player, Component.text(text), state, GameChatService.Scope.CURRENT, onAccepted, null);
    }

    private void submit(Player sender, Component body, ChatChannelState state, GameChatService.Scope scope,
            Consumer<Player> onAccepted, NativeChatDelivery nativeDelivery) {
        delayScheduler.submit(sender, pending -> sendDelayedPreview(sender, body, state, scope, pending),
                () -> sendMessage(sender, body, state, scope, onAccepted, nativeDelivery));
    }

    private void sendMessage(Player sender, Component body, ChatChannelState state, GameChatService.Scope scope,
            Consumer<Player> onAccepted, NativeChatDelivery nativeDelivery) {
        if (!directory.eligible(sender)) return;
        if (directory.gameOnly(sender.getUniqueId()) && (state.channel() != ChatChannel.PUBLIC || scope.mayShare())) return;
        var route = resolveChannel(sender, state);
        if (route == null) return;
        var draft = prepareMessage(sender, body, route);
        if (draft == null) return;
        resolve(sender, draft, scope, (message, resolved) ->
                messages.publish(resolved, message, sender, recipients -> {
                    display(message, draft.presentation(), recipients, ChatMentions.fromContent(message.content()),
                            draft.source(), nativeDelivery, sender);
                    if (onAccepted != null && !recipients.players().isEmpty()) onAccepted.accept(sender);
                }, outcome -> sendPrivateWebResult(sender, message.target(), outcome)));
    }

    private void resolve(Player sender, PreparedChat draft, GameChatService.Scope scope,
            BiConsumer<ChatMessage, GameChatService.Resolved> ready) {
        messages.resolve(draft.message(), sender, scope, resolved -> {
            var message = resolved.message();
            ready.accept(message.withContent(input.items(message.content(), draft.inventory())), resolved);
        }, () -> replyToCurrentSession(sender, Message.CHAT_PROCESSING_FAILED, NamedTextColor.RED));
    }

    private void sendPrivateWebResult(Player sender, ChatSender target, Outcome outcome) {
        if (outcome == Outcome.SAVED)
            recordPrivatePartners(sender.getUniqueId(), target.minecraftId().orElseThrow());
        Message message = switch (outcome) {
            case SAVED -> Message.CHAT_PRIVATE_WEB_FORWARDED;
            case NOT_SUBMITTED -> Message.CHAT_PRIVATE_WEB_NOT_SUBMITTED;
            case UNCONFIRMED -> Message.CHAT_PRIVATE_WEB_UNCONFIRMED;
        };
        var color = outcome == Outcome.SAVED ? NamedTextColor.GREEN : NamedTextColor.YELLOW;
        sender.sendMessage(Component.text(languageService.t(sender, message, target.minecraftName()), color));
    }

    @EventHandler
    public void onCustomClick(PlayerCustomClickEvent event) {
        if (!(event.getCommonConnection() instanceof PlayerGameConnection connection)
                || repeatActionStore.resolve(event.getIdentifier()).isEmpty()) return;
        Runnable repeat = () -> {
            if (!plugin.isEnabled() || !connection.isConnected()) return;
            Player player = connection.getPlayer();
            if (!player.isOnline() || directory.gameOnly(player.getUniqueId())) return;
            repeatActionStore.resolve(event.getIdentifier()).ifPresent(action -> {
                switch (action.channel()) {
                    case PUBLIC -> sendTemporaryPublicCommand(player, action.message());
                    case STAFF -> sendStaffCommand(player, action.message());
                    case PRIVATE -> repeatPrivateMessage(player, action);
                }
            });
        };
        if (Bukkit.isPrimaryThread()) repeat.run();
        else Bukkit.getScheduler().runTask(plugin, repeat);
    }

    private void repeatPrivateMessage(Player player, ChatRepeatActionStore.RepeatAction action) {
        UUID targetId = action.privateTargetFor(player.getUniqueId());
        if (targetId == null) {
            return;
        }
        Participant target = directory.peer(player.getUniqueId(), targetId);
        if (target == null) {
            player.sendMessage(Component.text(languageService.t(player, Message.CHAT_PRIVATE_TARGET_OFFLINE), NamedTextColor.RED));
            return;
        }
        submitCommand(player, action.message(), ChatChannelState.privateChannel(target.playerUuid()), null);
    }

    void cancelDelayedMessages(Player player) {
        int count = delayScheduler.cancel(player.getUniqueId());
        Message message = count > 0 ? Message.CHAT_DELAY_CANCELLED : Message.CHAT_DELAY_NOTHING_TO_CANCEL;
        NamedTextColor color = count > 0 ? NamedTextColor.GREEN : NamedTextColor.GRAY;
        player.sendMessage(Component.text(languageService.t(player, message), color));
    }

    private void informPrivateChannelsTargeting(UUID quitterId) {
        if (directory.peer(quitterId, quitterId) != null) return;
        for (var entry : channelStates.entrySet()) {
            if (entry.getValue().channel() != ChatChannel.PRIVATE || !quitterId.equals(entry.getValue().targetId())) continue;
            Player player = Bukkit.getPlayer(entry.getKey());
            if (player != null) player.sendMessage(Component.text(languageService.t(player, Message.CHAT_PRIVATE_TARGET_OFFLINE), NamedTextColor.RED));
        }
    }

    private boolean allowGameMessage(Player player) {
        if (allowance.test(player.getUniqueId())) return true;
        replyToCurrentSession(player, Message.CHAT_RATE_LIMITED, NamedTextColor.YELLOW);
        return false;
    }

    private void replyToCurrentSession(Player player, Message text, NamedTextColor color) {
        UUID id = player.getUniqueId();
        Runnable reply = () -> {
            if (active && Bukkit.getPlayer(id) == player && player.isOnline())
                player.sendMessage(languageService.text(player, text, color));
        };
        if (Bukkit.isPrimaryThread()) reply.run();
        else Bukkit.getScheduler().runTask(plugin, reply);
    }

    List<String> onlinePeerNames(CommandSender viewer) {
        return viewer instanceof Player player
                ? directory.peers(player.getUniqueId()).stream().map(Participant::name).toList()
                : List.of();
    }

    /** The bridge only decodes. The game rechecks current sessions and visibility before display. */
    public void deliverRouted(ChatDelivery delivery) {
        var recipients = messages.routedRecipients(delivery);
        if (recipients == null) return;
        var message = delivery.message();
        if (message.isEncryptedPrivateNotice()) {
            for (Player viewer : recipients.players().values()) {
                try {
                    viewer.sendMessage(formatter.encryptedPrivateNotice(message, gamePresentation.viewerLanguage(viewer)));
                } catch (RuntimeException failed) {
                    plugin.getLogger().log(Level.WARNING, "Could not show encrypted private chat notice " + message.id().value(), failed);
                }
            }
            return;
        }
        display(message, gamePresentation.presentation(message, Map.of()), recipients, delivery.mentions(), null, null, null);
    }

    public void deliverWebPresence(ChatPresence notice, Optional<Set<UUID>> visibility) {
        Message message = notice.joined() ? Message.WEBCHAT_JOINED : Message.WEBCHAT_LEFT;
        for (var viewer : messages.presenceRecipients(notice, visibility).values()) {
            viewer.sendMessage(Component.text(languageService.t(viewer, message, notice.name()), NamedTextColor.AQUA));
        }
    }

    private void display(ChatMessage message, Presentation presentation, GameChatService.Recipients recipients,
            ChatMentions mentions, String original, NativeChatDelivery nativeDelivery, Player sender) {
        var viewers = recipients.players().values();
        boolean consoleOutput = recipients.unrestricted() && message.channel() == ChatChannel.PUBLIC;
        if (viewers.isEmpty() && !consoleOutput) return;
        rememberPrivateConversation(message, recipients);
        String repeatText = original == null ? message.content().plainText() : original;
        Key repeat = recipients.unrestricted() && message.origin() instanceof ChatOrigin.Player
                && recordRepeat(message, repeatText)
                ? repeatActionStore.register(repeatText, message.channel(), message.sender().minecraftId().orElseThrow(), message.targetId())
                : null;
        if (nativeDelivery != null) {
            var notified = new ArrayList<Player>();
            for (Audience viewer : nativeDelivery.viewers()) {
                if (viewer instanceof Player player) {
                    if (recipients.players().get(player.getUniqueId()) != player) continue;
                } else if (message.channel() != ChatChannel.PUBLIC || !directory.canSee(null, sender.getUniqueId())) continue;
                try {
                    var language = gamePresentation.viewerLanguage(viewer);
                    Component line = nativeDelivery.customRenderer()
                            ? nativeDelivery.render(sender, formatter.content(message.content(), presentation, language), viewer)
                            : formatter.message(message, presentation, language, repeat, original);
                    if (nativeDelivery.send(sender, viewer, line) && viewer instanceof Player player) notified.add(player);
                } catch (RuntimeException failed) {
                    plugin.getLogger().log(Level.WARNING, "Could not render native chat " + message.id().value(), failed);
                }
            }
            viewers = notified;
        } else {
            if (consoleOutput) plugin.getServer().getConsoleSender()
                    .sendMessage(formatter.message(message, presentation, Language.DEFAULT, repeat, original));
            for (Player viewer : viewers) {
                try { viewer.sendMessage(formatter.message(message, presentation, gamePresentation.viewerLanguage(viewer), repeat, original)); }
                catch (RuntimeException failed) {
                    plugin.getLogger().log(Level.WARNING, "Could not render chat " + message.id().value(), failed);
                }
            }
        }
        mentionNotifier.notifyRecipients(message.sender(), presentation.authorColor(), mentions, viewers);
    }

    private void rememberPrivateConversation(ChatMessage message, GameChatService.Recipients recipients) {
        if (message.channel() == ChatChannel.PRIVATE
                && (recipients.players().containsKey(message.targetId()) || message.origin() == ChatOrigin.Player.WEB))
            recordPrivatePartners(message.sender().minecraftId().orElseThrow(), message.targetId());
    }

    private boolean recordRepeat(ChatMessage message, String source) {
        UUID sender = message.sender().minecraftId().orElseThrow();
        return switch (message.channel()) {
            case PUBLIC -> repeatTracker.recordPublic(sender, source);
            case STAFF -> repeatTracker.recordStaff(sender, source);
            case PRIVATE -> repeatTracker.recordPrivate(sender, message.targetId(), source);
        };
    }

    Player requirePlayer(CommandSender sender) {
        if (sender instanceof Player player) {
            return player;
        }
        sender.sendMessage(Component.text(languageService.t(Language.DEFAULT, Message.PLAYER_ONLY), NamedTextColor.RED));
        return null;
    }

    private record ResolvedChannel(ChatAudience audience, ChatSender target) { }
    private record PreparedChat(ChatMessage message, String source, Presentation presentation, GameChatInput.Inventory inventory) { }
    private record NativeRoute(Player sender, ChatChannelState state, Set<Player> channelAudience,
                               Set<Player> viewers, boolean gameOnly) { }
}
