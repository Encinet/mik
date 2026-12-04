package org.encinet.mik.feature.community.chat.game;

import io.papermc.paper.chat.ChatRenderer;
import io.papermc.paper.event.player.AsyncChatEvent;
import net.kyori.adventure.audience.Audience;
import net.kyori.adventure.chat.SignedMessage;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.object.ObjectContents;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.Server;
import org.bukkit.command.ConsoleCommandSender;
import org.bukkit.entity.Player;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.PluginManager;
import org.bukkit.scheduler.BukkitScheduler;
import org.bukkit.scheduler.BukkitTask;
import org.encinet.mik.feature.community.chat.ChatModule;
import org.encinet.mik.feature.community.chat.bridge.PaperChatBridge;
import org.encinet.mik.feature.community.chat.bridge.GamePrivateExchange;
import org.encinet.mik.feature.community.chat.model.ChatChannel;
import org.encinet.mik.feature.community.chat.model.ChatContent;
import org.encinet.mik.feature.community.chat.model.ChatDelivery;
import org.encinet.mik.feature.community.chat.model.ChatMentions;
import org.encinet.mik.feature.community.chat.model.ChatMessage;
import org.encinet.mik.feature.community.chat.model.ChatMessageId;
import org.encinet.mik.feature.community.chat.model.ChatNode;
import org.encinet.mik.feature.community.chat.model.ChatOrigin;
import org.encinet.mik.feature.community.chat.model.ChatPlaceholder;
import org.encinet.mik.feature.community.chat.model.ChatSender;
import org.encinet.mik.feature.community.chat.model.ChatStyle;
import org.encinet.mik.feature.community.chat.settings.ChatDelayOption;
import org.encinet.mik.feature.community.chat.settings.ChatSettingsStore;
import org.encinet.mik.feature.player.guidance.TipTestScope;
import org.encinet.mik.feature.player.profile.PlayerNameTagRenderer;
import org.encinet.mik.feature.player.profile.PlayerSourceRenderer;
import org.encinet.mik.integration.geyser.BedrockPlayerDetector;
import org.encinet.mik.integration.mikd.RequestPort;
import org.encinet.mik.protocol.ChatPublication;
import org.encinet.mik.shared.i18n.Language;
import org.encinet.mik.shared.i18n.LanguageService;
import org.encinet.mik.shared.i18n.Message;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;

import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BooleanSupplier;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class PrivateWebChatTest {
    private final UUID recipientId = UUID.randomUUID();
    private final Map<UUID, Player> online = new HashMap<>();
    private final Map<Player, AtomicBoolean> sessions = new HashMap<>();
    private final Map<Player, List<String>> lines = new HashMap<>();
    private final Set<UUID> blocked = new HashSet<>();
    private final List<Write> requests = new ArrayList<>();
    private final List<Runnable> scheduled = new ArrayList<>();
    private final ConsoleCommandSender console = mock(ConsoleCommandSender.class);
    private final ChatSettingsStore settings = new ChatSettingsStore(null);
    private final TipTestScope tips = new TipTestScope();
    private MockedStatic<Bukkit> bukkit;
    private boolean primary = true;
    private ChatModule chat;
    private GameChatController game;
    private GameChatDirectory directory;
    private Player sender;

    @BeforeEach void setUp() {
        bukkit = mockStatic(Bukkit.class);
        bukkit.when(Bukkit::isPrimaryThread).thenAnswer(_ -> primary);
        bukkit.when(Bukkit::getOnlinePlayers).thenAnswer(_ -> online.values());
        bukkit.when(() -> Bukkit.getPlayer(any(UUID.class))).thenAnswer(call -> online.get(call.getArgument(0)));
        var offlinePlayer = mock(OfflinePlayer.class);
        bukkit.when(() -> Bukkit.getOfflinePlayer(recipientId)).thenReturn(offlinePlayer);
        bukkit.when(Bukkit::getPluginManager).thenReturn(mock(PluginManager.class));
        var scheduler = mock(BukkitScheduler.class);
        when(scheduler.runTask(any(Plugin.class), any(Runnable.class))).thenAnswer(call -> {
            scheduled.add(call.getArgument(1));
            return mock(BukkitTask.class);
        });
        when(scheduler.runTaskLater(any(Plugin.class), any(Runnable.class), anyLong())).thenAnswer(call -> {
            scheduled.add(call.getArgument(1));
            return mock(BukkitTask.class);
        });
        bukkit.when(Bukkit::getScheduler).thenReturn(scheduler);
        var plugin = mock(Plugin.class);
        var server = mock(Server.class);
        when(plugin.getServer()).thenReturn(server);
        when(server.getScheduler()).thenReturn(scheduler);
        when(server.getConsoleSender()).thenReturn(console);
        when(plugin.getName()).thenReturn("mik");
        when(plugin.namespace()).thenReturn("mik");
        when(plugin.isEnabled()).thenReturn(true);
        when(plugin.getLogger()).thenReturn(Logger.getAnonymousLogger());
        var language = new LanguageService(null) {
            @Override public Language language(Player player) { return Language.EN_US; }
            @Override public String t(Player player, Message message, Object... args) { return message.name(); }
            @Override public String t(Language locale, Message message, Object... args) { return message.name(); }
        };
        var daemon = mock(RequestPort.class);
        when(daemon.chatConnection()).thenReturn(() -> true);
        when(daemon.resolveChat(any(), any(BooleanSupplier.class))).thenAnswer(call -> {
            org.encinet.mik.protocol.ChatResolution request = call.getArgument(0);
            var result = org.encinet.mik.protocol.ChatResolved.newBuilder();
            for (var group : request.getGroupsList()) {
                var body = org.encinet.mik.protocol.ChatBody.newBuilder();
                for (var run : group.getRunsList()) body.addParts(org.encinet.mik.protocol.ChatPart.newBuilder().setText(run));
                result.addGroups(body);
            }
            return CompletableFuture.completedFuture(result.build());
        });
        when(daemon.publishChat(any(ChatPublication.class), any(BooleanSupplier.class))).thenAnswer(call -> {
            var request = new Write(call.getArgument(0), call.getArgument(1), new CompletableFuture<>());
            requests.add(request);
            return request.response();
        });
        directory = new GameChatDirectory(player -> sessions.get(player).get(), (id, _) -> !blocked.contains(id));
        chat = new ChatModule(plugin, directory, player -> sessions.get(player)::get,
                new GameMentionNotifier(null, language, settings), language, settings, new PlayerNameTagRenderer(plugin),
                new PlayerSourceRenderer(mock(BedrockPlayerDetector.class), language), tips, (_, _) -> false);
        game = chat.game();
        var bridge = new PaperChatBridge(plugin, daemon, game::deliverRouted, game::deliverWebPresence);
        directory.replaceWebPeers(List.of(new GameChatDirectory.WebPeer(recipientId, "Reader", 1)));
        sender = player(UUID.randomUUID(), "Writer");
        chat.enable(bridge);
        game.switchPrivate(sender, "Reader");
        lines.get(sender).clear();
    }

    @AfterEach void tearDown() {
        try {
            if (chat != null) chat.disable();
            tips.close();
        } finally {
            if (bukkit != null) bukkit.close();
        }
    }

    @Test void gameCopyIsBoundToTheSpecificLoginAndOneTimeKey() throws Exception {
        var query = org.encinet.mik.protocol.GamePrivateQuery.newBuilder().setScope(
                org.encinet.mik.protocol.GamePrivateScope.newBuilder()
                        .setConnectionId("browser").setRequestId(UUID.randomUUID().toString())
                        .setSenderUuid(sender.getUniqueId().toString()).setTargetUuid(recipientId.toString())
                        .setSessions(org.encinet.mik.protocol.ChatGameSessions.newBuilder()
                                .setSender(directory.liveSession(sender.getUniqueId())))).build();
        var scope = GamePrivateExchange.scope(query);
        byte[] key = GamePrivateExchange.finish(query, directory.privateKey(scope, true)).getKey().toByteArray();
        assertEquals(32, key.length);
        var cipher = javax.crypto.Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(javax.crypto.Cipher.ENCRYPT_MODE, new javax.crypto.spec.SecretKeySpec(key, "AES"));
        var sealed = query.toBuilder().setSealed(com.google.protobuf.ByteString.copyFrom(cipher.getIV())
                .concat(com.google.protobuf.ByteString.copyFrom(cipher.doFinal("game copy".getBytes(java.nio.charset.StandardCharsets.UTF_8))))).build();
        var other = sealed.toBuilder().setScope(query.getScope().toBuilder().setRequestId("different")).build();
        assertNull(directory.privateKey(GamePrivateExchange.scope(other), false));
        assertEquals("game copy", GamePrivateExchange.finish(sealed, directory.privateKey(scope, false)).getText());
        assertNull(directory.privateKey(scope, false));
        assertNotNull(directory.privateKey(scope, true));
        UUID id = sender.getUniqueId();
        online.remove(id);
        assertNull(directory.privateKey(scope, false));
        player(id, "Writer");
        assertNull(directory.privateKey(scope, false));
        directory.refresh();
        assertNull(directory.privateKey(scope, false));
        assertNotEquals(query.getScope().getSessions().getSender(), directory.liveSession(id));
    }

    @Test void commandWaitsForPersistenceBeforeShowingTheLocalEcho() {
        game.sendTemporaryPrivateCommand(sender, "Reader", "only one copy");
        assertTrue(lines.get(sender).isEmpty(), "A local echo must not look like successful web delivery");
        var request = requests.getFirst();
        var entry = request.publication();
        assertEquals(sender.getUniqueId().toString(), entry.getPost().getAuthor().getId());
        assertTrue(entry.getPost().getDirect().getRequireRemoteRecipient());
        assertEquals(recipientId.toString(), entry.getPost().getDirect().getRecipient().getId());
        request.response().complete(null);
        assertTrue(lines.get(sender).getFirst().endsWith("only one copy"));
        assertEquals(Message.CHAT_PRIVATE_WEB_FORWARDED.name(), lines.get(sender).getLast());
        assertEquals(1, requests.size());
        game.sendReplyCommand(sender, "follow up");
        assertEquals(recipientId.toString(), requests.getLast().publication().getPost().getDirect().getRecipient().getId());
        verifyNoInteractions(console);
    }

    @ParameterizedTest @ValueSource(booleans = {true, false})
    void unsuccessfulWebSubmissionDoesNotEchoRetryOrChangeTheReplyPartner(boolean definite) {
        // The new sender has no selected conversation or existing reply partner.
        var otherSender = player(UUID.randomUUID(), "AnotherWriter");
        var data = mock(PersistentDataContainer.class);
        when(data.getOrDefault(any(), eq(PersistentDataType.BYTE), anyByte())).thenReturn((byte) 0);
        when(otherSender.getPersistentDataContainer()).thenReturn(data);
        game.sendTemporaryPrivateCommand(otherSender, "Reader", "not confirmed");
        requests.getFirst().response().completeExceptionally(definite
                ? new RequestPort.NotSubmitted("before write") : new TimeoutException("lost reply"));
        assertEquals(List.of((definite ? Message.CHAT_PRIVATE_WEB_NOT_SUBMITTED : Message.CHAT_PRIVATE_WEB_UNCONFIRMED).name()),
                lines.get(otherSender));
        game.sendReplyCommand(otherSender, "must not be sent");
        assertEquals(Message.CHAT_PRIVATE_NO_REPLY_TARGET.name(), lines.get(otherSender).getLast());
        assertEquals(1, requests.size());
        verifyNoInteractions(console);
    }

    @Test void nativeChannelDoesNotEchoOrSubmitAnEmptyFinalAudience() {
        var event = event("private draft");
        game.onChatRoute(event);
        PaperChatEvents.finish(game, event, finalEvent -> finalEvent.viewers().clear());
        assertTrue(requests.isEmpty());
        assertTrue(lines.get(sender).isEmpty());
        verifyNoInteractions(console);
    }

    @Test void nativeChannelPublishesTheFinalBody() {
        var event = event("original");
        game.onChatRoute(event);
        event.message(Component.text("edited by another plugin"));
        PaperChatEvents.finish(game, event);
        var request = requests.getFirst();
        assertEquals("edited by another plugin", request.publication().getPost().getBody().getParts(0).getText().getText());
        assertEquals(1, requests.size());
    }

    @Test void browserOnlyRecipientCannotSeeAConcealedAuthor() {
        when(sender.isVisibleByDefault()).thenReturn(false);
        game.sendTemporaryPrivateCommand(sender, "Reader", "must not leave Paper");
        assertTrue(requests.isEmpty());
        assertEquals(List.of(Message.CHAT_PRIVATE_WEB_NOT_SUBMITTED.name()), lines.get(sender));
        verifyNoInteractions(console);
    }

    @Test void localDirectoryPublishesItsOwnSnapshotWithoutAnyIpcExchange() {
        var subject = player(UUID.randomUUID(), "Concealed");
        UUID writer = sender.getUniqueId();
        UUID hidden = subject.getUniqueId();
        when(subject.isVisibleByDefault()).thenReturn(false);
        directory.refresh();
        var peers = directory.gamePeers();
        var roster = PaperChatBridge.encodeRoster(peers);
        int index = peers.getFirst().id().equals(hidden) ? 0 : 1;
        assertFalse(roster.getPlayers(1 - index).hasVisibleTo());
        assertEquals(0b11, roster.getPlayers(index).getVisibleTo().byteAt(0));
        assertTrue(requests.isEmpty(), "The local directory is independent of the IPC projection");
        primary = false;
        bukkit.when(Bukkit::getOnlinePlayers).thenThrow(new AssertionError("async Bukkit roster read"));
        bukkit.when(() -> Bukkit.getPlayer(any(UUID.class))).thenThrow(new AssertionError("async Bukkit player read"));
        assertNotNull(directory.peer(writer, hidden));
        assertNull(directory.peer(recipientId, hidden));
        assertNotNull(directory.peer(recipientId, writer));
        assertFalse(directory.canSee(null, hidden));
    }

    @Test void revokedRecipientAuthorizationStopsAQueuedWebOnlyWrite() {
        game.sendTemporaryPrivateCommand(sender, "Reader", "spans revocation");
        var request = requests.getFirst();
        assertTrue(request.authorized().getAsBoolean());
        blocked.add(recipientId);
        assertFalse(request.authorized().getAsBoolean());
        request.response().completeExceptionally(new RequestPort.NotSubmitted("recipient no longer admitted"));
        assertEquals(List.of(Message.CHAT_PRIVATE_WEB_NOT_SUBMITTED.name()), lines.get(sender));
        assertEquals(1, requests.size());
    }

    @Test void gameRecipientGetsLocalDeliveryWithoutWaitingForTheSharedCopy() {
        var recipient = player(recipientId, "Reader");
        game.sendTemporaryPrivateCommand(sender, "Reader", "direct");
        assertTrue(lines.get(recipient).getFirst().endsWith("direct"));
        assertTrue(lines.get(sender).getFirst().endsWith("direct"));
        requests.getFirst().response().completeExceptionally(new RequestPort.NotSubmitted("daemon down"));
        assertEquals(1, lines.get(sender).size());
        assertEquals(1, lines.get(recipient).size());
        verifyNoInteractions(console);
    }

    @Test void onlyTheRoutedEncryptedNoticeCarriesTheKeySprite() {
        var recipient = player(recipientId, "Reader");
        var bystander = player(UUID.randomUUID(), "Bystander");
        directory.refresh();
        var author = ChatSender.minecraft(sender.getUniqueId(), sender.getName());
        var target = ChatSender.minecraft(recipientId, recipient.getName());
        var noticeBody = new ChatContent(List.of(new ChatNode.Placeholder(ChatPlaceholder.ENCRYPTED_PRIVATE, ChatStyle.EMPTY)));
        var notice = new ChatMessage(ChatMessageId.random(), ChatOrigin.Player.WEB, author, ChatChannel.PRIVATE,
                target, Instant.now(), noticeBody);
        var noMentions = new ChatMentions(Set.of(), false);

        game.deliverRouted(new ChatDelivery(notice, Optional.empty(), noMentions, Map.of()));

        var chatLine = ArgumentCaptor.forClass(Component.class);
        verify(recipient).sendMessage(chatLine.capture());
        var rendered = chatLine.getValue();
        verify(sender).sendMessage(rendered);
        var keyIcon = Component.object(ObjectContents.sprite(Key.key("minecraft:items"), Key.key("minecraft:item/trial_key")));
        assertEquals(keyIcon, rendered.children().getFirst());
        String officialUrl = "https://mcmik.top/chat";
        String copiedText = plain(rendered).strip();
        assertTrue(copiedText.endsWith(Message.CHAT_CONTENT_ENCRYPTED_PRIVATE.name() + " Writer → Reader · " + officialUrl));
        var link = rendered.children().stream()
                .filter(child -> plain(child).equals(officialUrl)).findFirst().orElseThrow();
        assertEquals(ClickEvent.openUrl(officialUrl), link.clickEvent());

        game.sendTemporaryPrivateCommand(sender, "Reader", copiedText);
        var webText = new ChatMessage(ChatMessageId.random(), ChatOrigin.Player.WEB, author, ChatChannel.PRIVATE,
                target, Instant.now(), ChatContent.plain(copiedText));
        game.deliverRouted(new ChatDelivery(webText, Optional.empty(), noMentions,
                Map.of(recipientId, directory.liveSession(recipientId))));
        var deliveries = ArgumentCaptor.forClass(Component.class);
        verify(recipient, times(3)).sendMessage(deliveries.capture());
        for (var ordinary : deliveries.getAllValues().subList(1, 3)) {
            assertTrue(plain(ordinary).endsWith(copiedText));
            assertFalse(ordinary.contains(keyIcon, Component.EQUALS));
        }
        assertTrue(lines.get(bystander).isEmpty());
        verifyNoInteractions(console);
    }

    @Test void nativeFilterDoesNotTurnALocalPrivateMessageIntoAWebDelivery() {
        var recipient = player(recipientId, "Reader");
        var event = event("should not cross the event audience");
        game.onChatRoute(event);
        event.viewers().remove(recipient);
        PaperChatEvents.finish(game, event);

        assertTrue(requests.isEmpty());
        assertTrue(lines.get(sender).stream().noneMatch(line -> line.contains("FORWARDED")));
        game.sendReplyCommand(recipient, "no unseen message may change the reply target");
        assertEquals(List.of(Message.CHAT_PRIVATE_NO_REPLY_TARGET.name()), lines.get(recipient));
        assertTrue(requests.isEmpty());
        verifyNoInteractions(console);
    }

    @Test void neitherAnInFlightReceiptNorADelayedDraftMovesToAReplacementSession() {
        game.sendTemporaryPrivateCommand(sender, "Reader", "in flight");
        var request = requests.getFirst();
        settings.setDelay(sender.getUniqueId(), ChatDelayOption.THREE_SECONDS);
        game.sendTemporaryPrivateCommand(sender, "Reader", "queued draft");
        lines.get(sender).clear();
        primary = false;
        request.response().complete(null);
        primary = true;
        sessions.get(sender).set(false);
        var replacement = player(sender.getUniqueId(), "Writer");
        assertFalse(request.authorized().getAsBoolean());
        assertEquals(2, scheduled.size());
        scheduled.forEach(Runnable::run);
        assertEquals(1, requests.size());
        assertTrue(lines.get(sender).isEmpty());
        assertTrue(lines.get(replacement).isEmpty());
    }

    private Player player(UUID id, String name) {
        var player = mock(Player.class);
        when(player.getUniqueId()).thenReturn(id);
        when(player.getName()).thenReturn(name);
        when(player.displayName()).thenReturn(Component.text(name));
        when(player.getInventory()).thenReturn(mock(PlayerInventory.class));
        when(player.isOnline()).thenReturn(true);
        when(player.isVisibleByDefault()).thenReturn(true);
        when(player.canSee(any(Player.class))).thenReturn(true);
        lines.put(player, new ArrayList<>());
        doAnswer(call -> { lines.get(player).add(plain(call.getArgument(0))); return null; })
                .when(player).sendMessage(any(Component.class));
        online.put(id, player);
        sessions.put(player, new AtomicBoolean(true));
        return player;
    }

    private AsyncChatEvent event(String text) {
        var component = Component.text(text);
        return new AsyncChatEvent(false, sender, new HashSet<Audience>(online.values()), ChatRenderer.defaultRenderer(),
                component, component, SignedMessage.system(text, component));
    }

    private static String plain(Component component) { return PlainTextComponentSerializer.plainText().serialize(component); }

    private record Write(ChatPublication publication, BooleanSupplier authorized, CompletableFuture<Void> response) { }
}
