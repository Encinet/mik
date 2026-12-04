package org.encinet.mik.feature.community.chat.game;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.encinet.mik.feature.community.chat.game.ChatRelay.Outcome;
import org.encinet.mik.feature.community.chat.model.ChatAudience;
import org.encinet.mik.feature.community.chat.model.ChatChannel;
import org.encinet.mik.feature.community.chat.model.ChatContent;
import org.encinet.mik.feature.community.chat.model.ChatDelivery;
import org.encinet.mik.feature.community.chat.model.ChatMentions;
import org.encinet.mik.feature.community.chat.model.ChatMessage;
import org.encinet.mik.feature.community.chat.model.ChatNode;
import org.encinet.mik.feature.community.chat.model.ChatPresence;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.function.BiConsumer;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.stream.Collectors;

/** Selects game delivery and the shared copy from the same audience decision. */
public final class GameChatService {
    private final GameChatDirectory directory;
    private final Function<Player, BooleanSupplier> authentication;
    private final Consumer<Runnable> primaryThread;
    private final BiConsumer<String, RuntimeException> failure;
    private volatile ChatRelay relay;
    private boolean active;

    record Scope(Optional<Set<Player>> viewers, boolean mayShare) {
        static final Scope CURRENT = new Scope(Optional.empty(), true);

        Map<UUID, Player> select(Map<UUID, Player> expected) {
            if (viewers.isEmpty()) return expected;
            var allowed = viewers.orElseThrow();
            return expected.entrySet().stream().filter(entry -> allowed.contains(entry.getValue()))
                    .collect(Collectors.toUnmodifiableMap(Map.Entry::getKey, Map.Entry::getValue));
        }

        boolean mayShareWith(Map<UUID, Player> expected) {
            return mayShare && viewers.map(actual -> sameSessions(actual, expected.values())).orElse(true);
        }
    }

    static Set<Player> sessions(Collection<Player> players) {
        var sessions = Collections.newSetFromMap(new IdentityHashMap<Player, Boolean>());
        sessions.addAll(players);
        return Collections.unmodifiableSet(sessions);
    }

    static boolean sameSessions(Set<Player> sessions, Collection<Player> candidates) {
        return sessions.size() == candidates.size() && sessions.containsAll(candidates);
    }

    record Recipients(Map<UUID, Player> players, boolean unrestricted) { }

    public GameChatService(GameChatDirectory directory, Function<Player, BooleanSupplier> authentication,
            Consumer<Runnable> primaryThread, BiConsumer<String, RuntimeException> failure) {
        this.directory = directory;
        this.authentication = authentication;
        this.primaryThread = primaryThread;
        this.failure = failure;
    }

    public void connect(ChatRelay relay) { this.relay = relay; active = true; }

    public void disconnect() { active = false; relay = null; }

    record Resolved(ChatMessage message, Recipients recipients, boolean mayShare, boolean remote,
                    Optional<Set<UUID>> visibility, BooleanSupplier connected) { }

    /** Select one route for this draft. Session and audience ceilings survive the round trip. */
    void resolve(ChatMessage draft, Player sender, Scope scope, Consumer<Resolved> ready,
            Runnable rejected) {
        UUID author = sender.getUniqueId();
        ChatRelay admitted = relay;
        if (!active || !current(sender, author) || !directory.eligible(sender)) return;
        var expected = directory.gameRecipients(draft.audience(), author, Optional.empty());
        if (expected.get(author) != sender) return;
        var original = scope.select(expected);
        var frozen = new Scope(Optional.of(sessions(original.values())), scope.mayShareWith(expected));
        var visibility = directory.visibilityLimit(draft.audience(), author);
        var targets = frozen.mayShare() ? visibility : Optional.of(original.keySet());
        var session = authentication.apply(sender);
        boolean confined = directory.gameOnly(author);
        BooleanSupplier authorized = () -> session.getAsBoolean() && confined == directory.gameOnly(author) && (confined
                ? draft.channel() == ChatChannel.PUBLIC && !frozen.mayShare()
                : directory.allowed(author, draft.sender().minecraftName()));
        if (!authorized.getAsBoolean()) return;
        BooleanSupplier connected = admitted == null ? () -> false : admitted.connection();
        if (!connected.getAsBoolean()) {
            ready.accept(finish(draft, null, sender, frozen, expected, visibility, connected));
            return;
        }
        admitted.resolve(draft, targets, directory.mayBroadcast(sender), () -> connected.getAsBoolean() && authorized.getAsBoolean())
                .whenComplete((body, error) -> primaryThread.accept(() -> {
                    if (!active || relay != admitted || !current(sender, author) || !authorized.getAsBoolean()
                            || !directory.eligible(sender) || draft.channel() == ChatChannel.STAFF && !directory.staff(sender)) return;
                    if (error != null && connected.getAsBoolean()) {
                        rejected.run();
                        return;
                    }
                    var current = directory.gameRecipients(draft.audience(), author, Optional.empty());
                    var limit = intersect(visibility, directory.visibilityLimit(draft.audience(), author));
                    ready.accept(finish(draft, connected.getAsBoolean() ? body : null, sender, frozen, current, limit, connected));
                }));
    }

    private Resolved finish(ChatMessage draft, ChatContent body, Player sender, Scope scope,
            Map<UUID, Player> expected, Optional<Set<UUID>> visibility, BooleanSupplier connected) {
        var viewers = scope.select(expected);
        boolean share = scope.mayShareWith(expected);
        if (body != null) {
            var permitted = share ? visibility : Optional.of(viewers.keySet());
            Predicate<UUID> mayMention = id -> directory.canSee(sender.getUniqueId(), id)
                    && (permitted.isEmpty() || permitted.orElseThrow().contains(id));
            draft = draft.withContent(checkMentions(body, mayMention, directory.mayBroadcast(sender)));
        }
        return new Resolved(draft, new Recipients(viewers, share && visibility.isEmpty()), share,
                draft.targetId() != null && !expected.containsKey(draft.targetId()), visibility, connected);
    }

    private static ChatContent checkMentions(ChatContent content, Predicate<UUID> mayMention, boolean broadcast) {
        var nodes = new ArrayList<ChatNode>();
        for (var node : content.nodes()) {
            if (node instanceof ChatNode.Reference ref && switch (ref.target()) {
                case ChatNode.Reference.Audience _ -> !broadcast;
                case ChatNode.Reference.Person person -> !mayMention.test(person.playerId());
                case ChatNode.Reference.Link _ -> false;
            }) nodes.addAll(ref.runs());
            else nodes.add(node);
        }
        return new ChatContent(nodes);
    }

    void publish(Resolved resolved, ChatMessage message, Player sender, Consumer<Recipients> output,
            Consumer<Outcome> feedback) {
        UUID author = sender.getUniqueId();
        ChatRelay admitted = relay;
        var session = authentication.apply(sender);
        boolean broadcast = ChatMentions.fromContent(message.content()).broadcast();
        BooleanSupplier authorized = () -> resolved.connected().getAsBoolean() && relay == admitted && session.getAsBoolean()
                && (!broadcast || directory.mayBroadcast(sender))
                && !directory.gameOnly(author) && directory.allowed(author, message.sender().minecraftName())
                && (message.channel() != ChatChannel.STAFF || directory.staff(sender));
        var visibility = resolved.visibility();
        if (!resolved.remote()) {
            deliver(message, resolved.recipients(), output);
            if (resolved.mayShare() && authorized.getAsBoolean()) submit(admitted, message, visibility, false, authorized);
            return;
        }

        UUID target = message.targetId();
        // A browser-only private route cannot inherit an unauthenticated game connection's visibility.
        BooleanSupplier maySubmit = () -> authorized.getAsBoolean() && directory.webAvailable(target);
        if (!resolved.mayShare() || !directory.canSee(null, author) || !directory.canSee(author, target)
                || (visibility.isPresent() && !visibility.orElseThrow().contains(target))
                || !maySubmit.getAsBoolean()) {
            feedback.accept(Outcome.NOT_SUBMITTED);
            return;
        }
        submit(admitted, message, visibility, true, maySubmit).whenComplete((outcome, error) -> {
            primaryThread.accept(() -> {
                if (!active || !current(sender, author) || !session.getAsBoolean()
                        || directory.gameOnly(author) || !directory.eligible(sender)) return;
                Outcome confirmed = error == null && outcome != null ? outcome : Outcome.UNCONFIRMED;
                if (confirmed == Outcome.SAVED)
                    deliver(message, new Recipients(Map.of(author, sender), false), output);
                feedback.accept(confirmed);
            });
        });
    }

    private static Optional<Set<UUID>> intersect(Optional<Set<UUID>> first, Optional<Set<UUID>> second) {
        if (first.isEmpty()) return second;
        if (second.isEmpty()) return first;
        var allowed = new java.util.HashSet<>(first.orElseThrow());
        allowed.retainAll(second.orElseThrow());
        return Optional.of(Set.copyOf(allowed));
    }

    Recipients routedRecipients(ChatDelivery delivery) {
        var message = delivery.message();
        var sender = message.sender();
        UUID author = sender.minecraftId().orElse(null);
        if (author != null && !directory.allowed(author, sender.minecraftName())) return null;
        var recipients = directory.gameRecipients(message.audience(), author, delivery.visibility());
        if (!delivery.gameSessions().isEmpty()) {
            var bound = new java.util.HashMap<>(recipients);
            bound.keySet().removeIf(id -> !directory.liveSession(id).equals(delivery.gameSessions().get(id)));
            return new Recipients(Map.copyOf(bound), false);
        }
        return new Recipients(recipients,
                delivery.visibility().isEmpty() && directory.globallyVisible(message.audience(), author));
    }

    Map<UUID, Player> presenceRecipients(ChatPresence notice, Optional<Set<UUID>> visibility) {
        return directory.gameRecipients(ChatAudience.PUBLIC, notice.player(), visibility);
    }

    void publishPresence(ChatPresence notice) {
        var admitted = relay;
        if (admitted != null) {
            admitted.publishPresence(notice, directory.visibilityLimit(ChatAudience.PUBLIC, notice.player()));
        }
    }

    private static boolean current(Player sender, UUID id) {
        return sender.isOnline() && Bukkit.getPlayer(id) == sender;
    }

    private CompletionStage<Outcome> submit(ChatRelay relay, ChatMessage message, Optional<Set<UUID>> visibility,
            boolean remote, BooleanSupplier authorized) {
        try {
            return relay.publish(message, visibility, remote, authorized);
        } catch (RuntimeException error) {
            failure.accept("publish " + message.id().value(), error);
            return CompletableFuture.completedFuture(Outcome.UNCONFIRMED);
        }
    }

    private void deliver(ChatMessage message, Recipients recipients, Consumer<Recipients> output) {
        try { output.accept(recipients); }
        catch (RuntimeException error) { failure.accept("display " + message.id().value(), error); }
    }
}
