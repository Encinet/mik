package org.encinet.mik.shared.menu.ui;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import java.util.List;
import java.util.Objects;
import org.encinet.mik.shared.menu.FloatingMenuTextWidth;

/** Structural recipes for pages assembled through named content ports. */
public final class UiTemplates {
    private UiTemplates() { }

    public static UiContainer menu(UiNode... sections) {
        return Ui.column().gap(UiLength.ui(12)).children(List.of(sections)).build();
    }

    /** A detail view gives identity and facts separate columns before stacking complete sections on narrow hosts. */
    public static UiNode detail(UiNode overview, UiNode facts, UiNode primary, UiNode secondary, UiNode feedback) {
        var top = Ui.layout(detailLayout(28,20))
                .key("overview").child(UiKey.named("identity"),overview,LinearSlot.fit(LinearSlot.Alignment.START));
        if (facts != null) top.child(UiKey.named("facts"),facts,LinearSlot.fit(LinearSlot.Alignment.START));
        var body = Ui.column().key("detail").gap(UiLength.ui(20)).child(top.build(),LinearSlot.fit(LinearSlot.Alignment.START));
        if (primary != null || secondary != null) {
            var actions = Ui.layout(detailLayout(24,12)).key("actions");
            if (primary != null) actions.child(UiKey.named("primary"),primary,LinearSlot.fit(LinearSlot.Alignment.START));
            if (secondary != null) actions.child(UiKey.named("secondary"),secondary,LinearSlot.fit(LinearSlot.Alignment.START));
            body.child(actions.build(),LinearSlot.fit(LinearSlot.Alignment.START));
        }
        if (feedback != null) body.child(UiKey.named("feedback"),feedback,LinearSlot.fit(LinearSlot.Alignment.START));
        return body.build();
    }

    private static UiLayout detailLayout(double horizontalGap, double verticalGap) {
        var column = UiLayouts.column(UiLength.ui(verticalGap));
        var horizontal = UiLayouts.firstFit(UiLayouts.row(UiLength.ui(horizontalGap)),column);
        // Preserve useful section widths instead of squeezing each section into a thin column.
        return (children,limits) -> (limits.maxWidth() < 560 ? column : horizontal).layout(children,limits);
    }

    public static UiNode facts(List<? extends UiNode> values) {
        return Ui.layout(UiLayouts.firstFit(UiLayouts.grid(2,UiLength.ui(24),UiLength.ui(16)),UiLayouts.column(UiLength.ui(12))))
                .key("facts-grid").children(values).build();
    }

    /** A field label stays quiet; its value carries the reading weight. */
    public static UiNode fact(UiKey key, Component label, Component value) {
        return Ui.column().key(key).gap(UiLength.ui(4))
                .child(Ui.text(label).key("label").singleLine().textWidth(120)
                        .alignment(org.encinet.mik.shared.menu.FloatingMenuDecoration.Alignment.LEFT).build(),LinearSlot.fit(LinearSlot.Alignment.START))
                .child(Ui.heading(value).key("value").summaryLines(2).textWidth(150)
                        .alignment(org.encinet.mik.shared.menu.FloatingMenuDecoration.Alignment.LEFT).build(),LinearSlot.fit(LinearSlot.Alignment.START)).build();
    }

    /** Controlled expansion: hidden content is neither constructed, measured nor indexed for input. */
    public static UiContainer disclosure(UiKey key, UiNode summary, UiElement toggle, boolean expanded,
                                         java.util.function.Supplier<? extends UiNode> body) {
        java.util.Objects.requireNonNull(body);
        if (!toggle.role().supportsActions()) throw new IllegalArgumentException("A disclosure needs an action control");
        var group = Ui.column().key(key).gap(UiLength.ui(8))
                .child(UiKey.named("header"), actionRow(summary, toggle));
        if (expanded) group.child(UiKey.named("body"), java.util.Objects.requireNonNull(body.get()));
        return group.build();
    }

    /** Reading content on the left, related actions on the right; narrow hosts stack the two regions. */
    public static UiContainer actionRow(UiNode content, UiNode actions) {
        double minimum = Math.max(content == null ? 0 : content.sizing().minimum().width(),
                actions == null ? 0 : actions.sizing().minimum().width());
        var row = Ui.layout(new UiActionRowLayout()).key("action-row").sizing(UiSizing.atLeast(new UiSize(minimum, 0)));
        if (content != null) row.child(UiKey.named("content"), content, new LinearSlot(1, LinearSlot.Alignment.START));
        if (actions != null) row.child(UiKey.named("actions"), actions, new LinearSlot(0, LinearSlot.Alignment.END));
        return row.build();
    }

    /** A panel-centered title with trailing tools; narrow hosts keep the tools on a separate row. */
    public static UiContainer titleBar(UiNode title, UiNode actions) {
        var bar = Ui.layout(new UiCenteredBarLayout(UiKey.named("title"), UiKey.named("leading"), UiKey.named("actions")))
                .key("title-bar").child(UiKey.named("title"), title);
        if (actions != null) bar.child(UiKey.named("actions"), actions);
        return bar.build();
    }

    /** Center content on the whole bar, independently of optional and unequal edge groups. */
    public static UiContainer centeredBar(UiNode center, UiNode leading, UiNode trailing) {
        return centeredBar("centered-bar", center, leading, trailing);
    }

    private static UiContainer centeredBar(String key, UiNode center, UiNode leading, UiNode trailing) {
        var bar = Ui.layout(new UiCenteredBarLayout(UiKey.named("center"), UiKey.named("leading"), UiKey.named("trailing")))
                .key(key).child(UiKey.named("center"), center);
        if (leading != null) bar.child(UiKey.named("leading"), leading);
        if (trailing != null) bar.child(UiKey.named("trailing"), trailing);
        return bar.build();
    }

    /** One title row for light companions; its owner supplies the scoped dismissal command. */
    public static UiNode popoverHeader(Component title, UiNode actions, Component closeLabel,
                                       org.encinet.mik.shared.menu.FloatingMenuCommand close) {
        var tools = Ui.row().key("header-actions").gap(UiLength.ui(6));
        if (actions != null) tools.child(actions);
        tools.child(Ui.button(UiIcons.CROSS, closeLabel).key("close").primary(close).build());
        return titleBar(Ui.heading(title).key("title").summaryLines(1).build(), tools.build());
    }

    public static UiPort heading(String id) {
        return new UiPort(UiKey.named(id), UiLayouts.column(UiLength.ui(4)), UiTheme.HEADING,
                UiSizing.CONTENT, List.of(id), UiRole.HEADING);
    }

    public static UiPort title(String id) {
        return new UiPort(UiKey.named(id), UiLayouts.column(UiLength.ui(4)), UiTheme.TITLE,
                UiSizing.CONTENT, List.of(id), UiRole.HEADING);
    }

    /** A single aligned column whose controls share the widest item's allocated width. */
    public static UiPort list(String id) {
        return new UiPort(UiKey.named(id), UiLayouts.column(UiLength.ui(8)), UiStyle.PLAIN, UiSizing.CONTENT)
                .withItemSlot(LinearSlot.stretch());
    }

    public static UiPort information(String id) { return Ui.port(id, UiLayouts.column(UiLength.ui(6))); }
    public static UiPort actions(String id, int columns) {
        return Ui.port(id, UiLayouts.adaptiveGrid(columns, UiLength.ui(10), UiLength.ui(8), UiLayouts.GridAlignment.CENTER));
    }
    /** Content-width action labels with a compact grid fallback after the natural flow grows too tall. */
    public static UiPort contentActions(String id, int compactColumns, int maximumNaturalRows) {
        UiLength gap = UiLength.ui(10), rowGap = UiLength.ui(8);
        UiLayout compact = UiLayouts.adaptiveGrid(compactColumns, gap, rowGap, UiLayouts.GridAlignment.CENTER);
        return Ui.port(id, UiLayouts.adaptiveWrap(maximumNaturalRows, gap, rowGap, compact))
                .withItemTextWidth(FloatingMenuTextWidth.CONTENT);
    }
    public static UiPagedPort pagedActions(String id, int rows, int page, java.util.function.IntConsumer select) {
        return new UiPagedPort(Ui.port(id, UiLayouts.wrap(UiLength.ui(10), UiLength.ui(8)))
                .withItemTextWidth(FloatingMenuTextWidth.CONTENT), rows, page, select);
    }
    public static UiPagedLayoutPort pagedActions(String id, UiLayout layout, int page, java.util.function.IntConsumer select) {
        return new UiPagedLayoutPort(Ui.port(id, layout), page, select, false);
    }
    public static UiPort navigation(String id) {
        return Ui.port(id, UiLayouts.wrap(UiLength.ui(10), UiLength.ui(8)))
                .withItemTextWidth(FloatingMenuTextWidth.CONTENT);
    }
    /** Owns the conventional nodes declared by MenuScene.Builder.pagination, including absent edge buttons. */
    public static UiNode pagination(String id) {
        return Ui.port(id, new UiCenteredBarLayout(UiKey.item("page"), UiKey.item("page:previous"), UiKey.item("page:next")));
    }
    public static UiNode actions(int columns) {
        return all(UiLayouts.adaptiveGrid(columns, UiLength.ui(10), UiLength.ui(8), UiLayouts.GridAlignment.CENTER));
    }
    public static UiNode canvas(UiSize viewport, java.util.Map<String, UiLayout.Position> centers) {
        java.util.Map<UiKey, UiLayout.Position> positions = new java.util.LinkedHashMap<>();
        centers.forEach((key, value) -> positions.put(UiKey.named(key), value));
        return all(UiLayouts.canvas(viewport, positions));
    }
    public static UiPort cards(String id, int columns, int maximumRows) {
        if (columns < 1 || maximumRows < 1) throw new IllegalArgumentException("Invalid card capacity");
        return new UiPort(UiKey.named(id), (scope, constraints) -> {
            if (scope.count() > (long) columns * maximumRows) throw new UiOverflowException("Card page exceeds its capacity");
            return UiLayouts.adaptiveGrid(columns, UiLength.ui(10), UiLength.ui(8)).layout(scope, constraints);
        }, UiStyle.PLAIN, UiSizing.CONTENT);
    }
    public static UiNode slot(String id, UiNode template) {
        if (!(template instanceof UiPort port)) throw new IllegalArgumentException("A named port needs an independent child layout");
        return new UiPort(UiKey.named(id), port.layout(), port.style(), port.sizing(), List.of(id), port.textRole(),
                port.itemSlot(), port.summaryLines(), port.itemTextWidth());
    }

    public static UiSurface panel(String id, UiNode content, String... sources) {
        UiTree.check(content);
        UiNode child = content;
        if (content instanceof UiPort port && port.sources().contains("*") && sources.length > 0) {
            child = new UiPort(UiKey.named("body"), port.layout(), UiStyle.PLAIN, UiSizing.CONTENT,
                    List.of(sources), port.textRole(), port.itemSlot(), port.summaryLines(), port.itemTextWidth());
        } else if (sources.length > 0) {
            java.util.Set<String> declared = new java.util.LinkedHashSet<>();
            sources(content, declared);
            if (!declared.equals(new java.util.LinkedHashSet<>(List.of(sources))))
                throw new IllegalArgumentException("Panel source list does not match its content: " + id);
        }
        return Ui.surface(child).key(id).facing(UiSurfaceFacing.VIEWER).build();
    }
    private static void sources(UiNode node, java.util.Set<String> result) {
        UiTree.visit(node, (_, child) -> {
            if (child instanceof UiPort port) result.addAll(port.sources());
            else if (child instanceof UiPagedPort port) result.addAll(port.content().sources());
            else if (child instanceof UiPagedLayoutPort port) result.addAll(port.content().sources());
            else if (child instanceof UiDocumentPort port) result.addAll(port.content().sources());
            else if (child instanceof UiAlternative alternative) {
                var preferred = new java.util.LinkedHashSet<String>();
                var fallback = new java.util.LinkedHashSet<String>();
                sources(alternative.preferred(),preferred); sources(alternative.fallback(),fallback);
                if (!preferred.equals(fallback)) throw new IllegalArgumentException("Panel alternatives need the same content sources");
                result.addAll(preferred);
            }
        });
    }

    public static UiSurface window(String id, UiNode content) {
        return Ui.surface(content).key(id).style(UiTheme.WINDOW).facing(UiSurfaceFacing.VIEWER).build();
    }

    public static UiSurface sidebar(String id, UiNode content) {
        return Ui.surface(content).key(id).style(UiTheme.SIDEBAR).facing(UiSurfaceFacing.HORIZONTAL).build();
    }

    public static UiSurface toolbar(String id, UiNode content) {
        return Ui.surface(content).key(id).style(UiTheme.TOOLBAR).facing(UiSurfaceFacing.VERTICAL)
                .elevation(UiLength.ui(4)).build();
    }

    /** Content and its controls remain separate planes; the reading focus stays in the content. */
    public static UiNode sheet(UiNode content, UiNode tools) {
        return focus(Ui.layout(UiLayouts.contentColumn(UiKey.named("body"), UiLength.ui(12))).key("sheet")
                .child(UiKey.named("body"), content)
                .child(UiKey.named("tools"), tools).build(), UiKey.named("body"));
    }

    /** Adds the standard return action when otherwise embeddable content is opened on its own. */
    public static UiNode withBack(UiNode content, Component label) {
        return sheet(content, toolbar("navigation", Ui.button(label).key("back").role(UiRole.NAVIGATION)
                .primary((_, handle) -> handle.back()).build()));
    }

    /** Compact collection navigation; a collection that fits has no redundant controls. */
    public static UiNode pager(org.encinet.mik.shared.menu.FloatingMenuPage page, java.util.function.IntConsumer select) {
        return pager(page, select, UiStyle.PLAIN);
    }

    public static UiNode pager(org.encinet.mik.shared.menu.FloatingMenuPage page, java.util.function.IntConsumer select,
                               UiStyle style) {
        if (page.count() <= 1) return new UiPager(Ui.column().key("pagination").build(), page, select);
        return pager(page, Ui.button(UiIcons.CHEVRON_LEFT, Component.translatable("spectatorMenu.previous_page")),
                Component.text((page.index() + 1) + " / " + page.count()),
                Ui.button(UiIcons.CHEVRON_RIGHT, Component.translatable("spectatorMenu.next_page")), select, style);
    }

    /** Localized text controls and a page summary use the same centered geometry as the compact icon pager. */
    public static UiNode pager(org.encinet.mik.shared.menu.FloatingMenuPage page, Component previous,
                               Component summary, Component next, java.util.function.IntConsumer select) {
        return pager(page, Ui.button(previous), summary, Ui.button(next), select, UiStyle.PLAIN);
    }

    private static UiNode pager(org.encinet.mik.shared.menu.FloatingMenuPage page, Ui.ElementBuilder previous,
                                Component summary, Ui.ElementBuilder next, java.util.function.IntConsumer select, UiStyle style) {
        java.util.Objects.requireNonNull(select);
        UiNode before = page.hasPrevious() ? previous.key("previous")
                .primary((_, _) -> select.accept(page.previous().index())).build() : null;
        UiNode after = page.hasNext() ? next.key("next")
                .primary((_, _) -> select.accept(page.next().index())).build() : null;
        var controls = Ui.layout(new UiCenteredBarLayout(UiKey.named("center"), UiKey.named("leading"), UiKey.named("trailing"), true))
                .key("pagination").style(style)
                .child(UiKey.named("center"), Ui.text(summary).key("page").summaryLines(1).tooltip(summary).build());
        if (before != null) controls.child(UiKey.named("leading"), before);
        if (after != null) controls.child(UiKey.named("trailing"), after);
        return new UiPager(controls.build(), page, select);
    }

    /** Two-column workspace, falling back to a vertical arrangement without losing either region. */
    public static UiNode split(UiNode sidebar, UiNode content) {
        return split(sidebar,content,UiLayouts.Axis.HORIZONTAL);
    }

    /** Prefer a reading direction, falling back only when the complete composition does not fit. */
    public static UiNode split(UiNode sidebar, UiNode content, UiLayouts.Axis preferred) {
        return focus(Ui.layout(new UiSplitLayout(preferred)).key("split")
                .child(UiKey.named("sidebar"),sidebar,new LinearSlot(0,LinearSlot.Alignment.START))
                .child(UiKey.named("main"),content,new LinearSlot(0,LinearSlot.Alignment.START)).build(),UiKey.named("main"));
    }

    public static UiNode workspace(UiNode navigation, UiNode content, UiNode tools) {
        return workspace(navigation, sheet(window("content", content), toolbar("actions", tools)));
    }

    /** A stable reading region with a bounded, content-sized category rail and feature-owned content. */
    public static UiNode workspace(UiNode navigation, UiNode content) {
        UiNode rail = sidebar("navigation", navigation)
                .withSizing(UiSizing.width(UiLength.ZERO, UiLength.ui(240)));
        UiContainer row = Ui.layout(UiLayouts.contentRow(UiKey.named("main"),UiLength.ui(16))).key("workspace")
                .child(UiKey.named("sidebar"), rail, new LinearSlot(0, LinearSlot.Alignment.START))
                .child(UiKey.named("main"), content, new LinearSlot(0, LinearSlot.Alignment.START)).build();
        return focus(row, UiKey.named("main"));
    }

    public static UiNode horizontalPanels(UiLength spacing, UiNode... panels) {
        return Ui.row().gap(spacing).children(List.of(panels)).build();
    }
    public static UiNode panoramicPanels(String centerPanel, UiLength spacing, UiNode... panels) {
        if (java.util.Arrays.stream(panels).noneMatch(panel -> panel.key().value().equals(centerPanel)))
            throw new IllegalArgumentException("Missing central panel: " + centerPanel);
        UiContainer row = new UiContainer(UiKey.AUTO, UiLayouts.row(spacing), java.util.Arrays.stream(panels)
                .map(panel -> UiChild.linear(panel.key(), panel, new LinearSlot(0, LinearSlot.Alignment.CENTER))).toList(),
                UiStyle.PLAIN, UiSizing.CONTENT);
        return focus(row, UiKey.named(centerPanel));
    }

    /** Persistent sections are measured before the designated reading content. */
    public static UiContainer reading(UiKey content, UiNode... sections) {
        return focus(Ui.layout(UiLayouts.contentColumn(content,UiLength.ui(12)))
                .children(List.of(sections)).build(),content);
    }

    /** Applies the reading-column policy after a feature has chosen its content region. */
    public static UiContainer reading(UiContainer sections, UiKey content, UiLength gap) {
        return focus(new UiContainer(sections.key(),UiLayouts.contentColumn(content,gap),
                sections.children(),sections.style(),sections.sizing()),content);
    }

    /** The focus of a nested viewport propagates through its parent without positional assumptions. */
    public static UiContainer focus(UiContainer container, UiKey target) {
        if (container.children().stream().noneMatch(child -> child.scope().equals(target)))
            throw new IllegalArgumentException("Missing reading region: " + target);
        return new UiContainer(container.key(), new UiFocusLayout(container.layout(), target),
                container.children(), container.style(), container.sizing());
    }

    /** An explicit model viewport surrounded by header, inspector, controls and footer. */
    public static UiNode workbench(UiSize modelSize, UiNode inspector, UiNode header, UiNode controls, UiNode footer) {
        return workbench(Ui.stack().key("model-space").size(modelSize).build(), inspector, header, controls, footer);
    }

    /** The model viewport can own a declared component subtree or reserve space for a feature's world preview. */
    public static UiNode workbench(UiNode viewport, UiNode inspector, UiNode header, UiNode controls, UiNode footer) {
        UiLayout layout = (scope, constraints) -> {
            try { return UiLayouts.grid(3, UiLength.ui(16), UiLength.ui(12)).layout(scope, constraints); }
            catch (UiOverflowException error) { return UiLayouts.column(UiLength.ui(12)).layout(scope, constraints); }
        };
        // Parent-specific grid parameters belong to the parent, while all cells remain ordinary component trees.
        java.util.List<UiChild> children = java.util.List.of(
                UiChild.grid(UiKey.named("header"), header, GridSlot.cell(0, 0).withColumnSpan(3)),
                UiChild.grid(UiKey.named("inspector"), inspector, GridSlot.cell(1, 0)),
                UiChild.grid(UiKey.named("model-space"), viewport, GridSlot.cell(1, 1)),
                UiChild.grid(UiKey.named("controls"), controls, GridSlot.cell(1, 2)),
                UiChild.grid(UiKey.named("footer"), footer, GridSlot.cell(2, 0).withColumnSpan(3)));
        return focus(new UiContainer(UiKey.named("workbench"), layout, children, UiStyle.PLAIN, UiSizing.CONTENT), UiKey.named("model-space"));
    }
    /**
     * A leading checkbox is the only reliable reading of a two-state switch: the shared surface highlight
     * already means selection, and adaptive summaries truncate a label's tail once it stops fitting.
     */
    public static Component toggleLabel(Component label, boolean checked) {
        return Component.text(checked ? "[√] " : "[  ] ", checked ? NamedTextColor.GREEN : NamedTextColor.GRAY)
                .append(Objects.requireNonNull(label, "label"));
    }

    private static UiNode all(UiLayout layout) {
        return new UiPort(UiKey.named("content"), layout, UiStyle.PLAIN, UiSizing.CONTENT, List.of("*"), UiRole.TEXT);
    }
}
