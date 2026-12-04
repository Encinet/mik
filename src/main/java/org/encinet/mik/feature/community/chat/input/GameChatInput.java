package org.encinet.mik.feature.community.chat.input;

import net.kyori.adventure.text.event.HoverEvent;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.encinet.mik.feature.community.chat.model.ChatContent;
import org.encinet.mik.feature.community.chat.model.ChatItemSnapshot;
import org.encinet.mik.feature.community.chat.model.ChatNode;
import org.encinet.mik.feature.community.chat.model.ChatStyle;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.BiConsumer;
import java.util.regex.MatchResult;
import java.util.regex.Pattern;

/** Game markup precedes remote resolution. Item placeholders apply only to the remaining editable text. */
public final class GameChatInput {
    private static final int MAIN_HAND = -1;
    private static final Pattern SLOT = Pattern.compile("(?i)\\[(?:item|i)]|%i|%([1-9]|[12][0-9]|3[0-6])(?![0-9])");
    private static final ChatStyle ITEM = ChatStyle.EMPTY.withColor(0x8BD450);
    private static final ChatStyle EMPTY = new ChatStyle(0xAAAAAA, null, false, true, false, false);
    private final AuthorizedChatMarkup markup = new AuthorizedChatMarkup();

    public ChatContent markup(ChatContent content, boolean authorized) {
        if (!authorized) return content;
        return edit(content, (runs, output) -> {
            if (runs.size() == 1 && runs.getFirst().style().equals(ChatStyle.EMPTY))
                output.addAll(markup.parse(runs.getFirst().text()));
            else output.addAll(runs);
        });
    }

    public record Inventory(Map<Integer, ChatItemSnapshot> slots,
                            Map<ChatItemSnapshot, HoverEvent<HoverEvent.ShowItem>> hovers) { }

    /** Capture only slots named by the draft, before it leaves the game thread. */
    public Inventory inventory(Player player, ChatContent draft) {
        var requested = new HashSet<Integer>();
        draft.visitTextGroups(runs -> {
            String text = join(runs);
            SLOT.matcher(text).results().filter(match -> !insidePath(text, match.start()))
                    .forEach(match -> requested.add(slot(match)));
        }, _ -> {});
        if (requested.isEmpty()) return new Inventory(Map.of(), Map.of());
        var slots = new HashMap<Integer, ChatItemSnapshot>();
        // Equal display names and amounts can have different native hover data.
        var hovers = new IdentityHashMap<ChatItemSnapshot, HoverEvent<HoverEvent.ShowItem>>();
        var inventory = player.getInventory();
        for (int index : requested) {
            var facts = item(index == MAIN_HAND ? inventory.getItemInMainHand() : inventory.getItem(index), hovers);
            if (facts != null) slots.put(index, facts);
        }
        return new Inventory(Map.copyOf(slots), Collections.unmodifiableMap(hovers));
    }

    private static ChatItemSnapshot item(ItemStack item, Map<ChatItemSnapshot, HoverEvent<HoverEvent.ShowItem>> hovers) {
        if (item == null || item.getType() == Material.AIR || item.isEmpty()) return null;
        String name = PlainTextComponentSerializer.plainText().serialize(item.effectiveName());
        if (name.isBlank() || name.length() > 512 || name.codePoints().anyMatch(Character::isISOControl))
            name = item.getType().getKey().asString();
        var facts = new ChatItemSnapshot(name, item.getAmount());
        try {
            hovers.put(facts, item.asHoverEvent());
        } catch (RuntimeException unsupported) {
            // The visible item label is still valid if its native data cannot be shown.
        }
        return facts;
    }

    private static int slot(MatchResult match) {
        return match.group(1) == null ? MAIN_HAND : Integer.parseInt(match.group(1)) - 1;
    }

    public ChatContent items(ChatContent content, Inventory inventory) {
        return edit(content, (runs, output) -> {
            String text = join(runs);
            var match = SLOT.matcher(text);
            int from = 0;
            while (match.find()) {
                // Keep path and query data intact when delivering an unexpanded token offline.
                if (insidePath(text, match.start())) continue;
                slice(runs, from, match.start(), output);
                ChatItemSnapshot item = inventory.slots().get(slot(match));
                output.add(item == null ? new ChatNode.Item("[empty]", Optional.empty(), EMPTY)
                        : ChatNode.Item.snapshot(item, ITEM));
                from = match.end();
            }
            if (from == 0) output.addAll(runs);
            else slice(runs, from, text.length(), output);
        });
    }

    private static String join(List<ChatNode.Text> runs) {
        if (runs.size() == 1) return runs.getFirst().text();
        var text = new StringBuilder();
        runs.forEach(run -> text.append(run.text()));
        return text.toString();
    }

    private static boolean insidePath(String text, int offset) {
        boolean path = false;
        for (int i = offset - 1; i >= 0; i--) {
            char ch = text.charAt(i);
            if (Character.isWhitespace(ch) || "（【《「『，。！？、；：".indexOf(ch) >= 0) break;
            if (ch == ':' && text.startsWith("://", i)) return true;
            if (ch == '.' && path) return true;
            if ("/?#".indexOf(ch) >= 0) path = true;
        }
        return false;
    }

    private static ChatContent edit(ChatContent content, BiConsumer<List<ChatNode.Text>, List<ChatNode>> edit) {
        List<ChatNode> output = new ArrayList<>();
        content.visitTextGroups(runs -> edit.accept(runs, output), output::add);
        return new ChatContent(output);
    }

    private static void slice(List<ChatNode.Text> runs, int start, int end, List<ChatNode> output) {
        int offset = 0;
        for (var run : runs) {
            int next = offset + run.text().length();
            int first = Math.max(start, offset), last = Math.min(end, next);
            if (first < last) output.add(new ChatNode.Text(run.text().substring(first - offset, last - offset), run.style()));
            if (next >= end) break;
            offset = next;
        }
    }
}
