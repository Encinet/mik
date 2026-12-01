package org.encinet.mik.shared.menu.runtime;

import org.encinet.mik.shared.menu.runtime.input.MenuInputEditor;
import org.encinet.mik.shared.menu.runtime.input.MenuInputGate;
import org.encinet.mik.shared.menu.runtime.input.MenuInputSessions;
import org.encinet.mik.shared.menu.runtime.input.MenuInteractionProxy;
import org.encinet.mik.shared.menu.runtime.input.MenuPaginationInput;
import org.encinet.mik.shared.menu.runtime.input.MenuPopoverInput;
import org.encinet.mik.shared.menu.runtime.input.MenuQueryEditor;
import org.encinet.mik.shared.menu.runtime.input.MenuWindowInput;
import org.encinet.mik.shared.menu.runtime.layout.ComponentSceneProjector;
import org.encinet.mik.shared.menu.runtime.layout.FloatingMenuNodeGeometry;
import org.encinet.mik.shared.menu.runtime.layout.FloatingMenuNodeSizing;
import org.encinet.mik.shared.menu.runtime.layout.FloatingMenuViewProjection;
import org.encinet.mik.shared.menu.runtime.layout.MenuEntityBudget;
import org.encinet.mik.shared.menu.runtime.layout.MenuViewportLayout;
import org.encinet.mik.shared.menu.runtime.layout.SceneGeometry;
import org.encinet.mik.shared.menu.runtime.motion.FloatingMenuAnchorMotion;
import org.encinet.mik.shared.menu.runtime.motion.FloatingMenuMotion;
import org.encinet.mik.shared.menu.runtime.motion.InertialMenuAnchor;
import org.encinet.mik.shared.menu.runtime.motion.MenuFrameSampling;
import org.encinet.mik.shared.menu.runtime.motion.MenuLayoutMotion;
import org.encinet.mik.shared.menu.runtime.motion.MenuPoseTransition;
import org.encinet.mik.shared.menu.runtime.motion.MenuPressFeedback;
import org.encinet.mik.shared.menu.runtime.render.MenuExitVisuals;
import org.encinet.mik.shared.menu.runtime.render.MenuIconRenderer;
import org.encinet.mik.shared.menu.runtime.render.MenuImageRenderer;
import org.encinet.mik.shared.menu.runtime.render.MenuMetadataState;
import org.encinet.mik.shared.menu.runtime.render.MenuNodeFeedback;
import org.encinet.mik.shared.menu.runtime.render.MenuNodeSurface;
import org.encinet.mik.shared.menu.runtime.render.MenuRangeRenderer;
import org.encinet.mik.shared.menu.runtime.render.MenuSharedElements;
import org.encinet.mik.shared.menu.runtime.render.MenuSoundFeedback;
import org.encinet.mik.shared.menu.runtime.render.MenuUsageDisplayController;
import org.encinet.mik.shared.menu.runtime.render.MenuVisualSnapshot;
import org.encinet.mik.shared.menu.runtime.render.MenuWorldOverlayMask;
import org.encinet.mik.shared.menu.runtime.render.VirtualMenuEntityRenderer;
import org.encinet.mik.shared.menu.runtime.settings.FloatingMenuSettingsPanel;
import org.encinet.mik.shared.menu.runtime.settings.FloatingMenuSettingsStore;
import org.encinet.mik.shared.menu.runtime.space.FloatingMenuAnchorResolver;
import org.encinet.mik.shared.menu.runtime.space.FloatingMenuSurfaceGeometry;
import org.encinet.mik.shared.menu.runtime.space.FloatingMenuWorldInteractionGuard;
import org.encinet.mik.shared.menu.runtime.space.FloatingMenuWorldOcclusion;
import org.encinet.mik.shared.menu.runtime.space.MenuAnchorView;
import org.encinet.mik.shared.menu.runtime.space.MenuPopoverWorldPlacement;
import org.encinet.mik.shared.menu.runtime.space.MenuSpaceRefits;
import org.encinet.mik.shared.menu.runtime.diagnostics.MenuTiming;
import org.encinet.mik.shared.menu.runtime.space.MenuTrackedModels;
import org.encinet.mik.shared.menu.runtime.space.MenuSurfaceAttachment;
import org.encinet.mik.shared.menu.runtime.tooltip.MenuTooltipContent;
import org.encinet.mik.shared.menu.runtime.tooltip.MenuTooltipController;
import org.encinet.mik.shared.menu.runtime.window.MenuPopoverAttachment;
import org.encinet.mik.shared.menu.runtime.window.MenuPopoverPanel;
import org.encinet.mik.shared.menu.runtime.window.MenuSearchWindow;
import org.encinet.mik.shared.menu.runtime.window.MenuWindowDrag;
import org.encinet.mik.shared.menu.runtime.window.MenuWindowObserver;
import org.encinet.mik.shared.menu.runtime.window.MenuWorkspaceSession;
import org.encinet.mik.shared.menu.runtime.window.MenuWorldPanels;
import org.encinet.mik.shared.menu.runtime.window.MenuWorldPresentation;

import org.encinet.mik.shared.menu.UiSceneContent;
import org.encinet.mik.shared.menu.MenuInputForm;
import org.encinet.mik.shared.menu.FloatingMenuAction;
import org.encinet.mik.shared.menu.FloatingMenuAnchorMode;
import org.encinet.mik.shared.menu.FloatingMenuAnimation;
import org.encinet.mik.shared.menu.FloatingMenuAppearance;
import org.encinet.mik.shared.menu.ui.UiPointerBehavior;
import org.encinet.mik.shared.menu.runtime.motion.MenuTransition;

import org.encinet.mik.shared.menu.FloatingMenuCloseReason;
import org.encinet.mik.shared.menu.FloatingMenuCommand;
import org.encinet.mik.shared.menu.FloatingMenuDecoration;
import org.encinet.mik.shared.menu.MenuScene;
import org.encinet.mik.shared.menu.MenuSearch;
import org.encinet.mik.shared.menu.MenuPanel;
import org.encinet.mik.shared.menu.WorldMenuScope;
import org.encinet.mik.shared.menu.MenuPopover;
import org.encinet.mik.shared.menu.MenuWindowSpec;
import org.encinet.mik.shared.menu.MenuWindowContext;
import org.encinet.mik.shared.menu.MenuWindowHandle;
import org.encinet.mik.shared.menu.MenuWindowResult;
import org.encinet.mik.shared.menu.FloatingMenuEasing;
import org.encinet.mik.shared.menu.FloatingMenuElementState;
import org.encinet.mik.shared.menu.FloatingMenuElementStyle;
import org.encinet.mik.shared.menu.FloatingMenuFeedback;
import org.encinet.mik.shared.menu.FloatingMenuFeedbackKind;
import org.encinet.mik.shared.menu.FloatingMenuFocusAction;
import org.encinet.mik.shared.menu.FloatingMenuFraming;
import org.encinet.mik.shared.menu.FloatingMenuHandle;
import org.encinet.mik.shared.menu.FloatingMenuInteraction;
import org.encinet.mik.shared.menu.FloatingMenuLifecycle;
import org.encinet.mik.shared.menu.FloatingMenuPlacement;
import org.encinet.mik.shared.menu.FloatingMenuPoint;
import org.encinet.mik.shared.menu.FloatingMenuPose;
import org.encinet.mik.shared.menu.FloatingMenuRefresh;
import org.encinet.mik.shared.menu.FloatingMenuScale;
import org.encinet.mik.shared.menu.FloatingMenuPreferences;
import org.encinet.mik.shared.menu.FloatingMenuFieldOfView;
import org.encinet.mik.shared.menu.MenuInputLease;
import org.encinet.mik.shared.menu.MenuQuerySession;
import org.encinet.mik.shared.menu.FloatingMenuSize;
import org.encinet.mik.shared.menu.FloatingMenuSpatialFrame;
import org.encinet.mik.shared.menu.FloatingMenuState;

import com.destroystokyo.paper.event.player.PlayerUseUnknownEntityEvent;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockDamageEvent;
import org.bukkit.event.block.BlockExplodeEvent;
import org.bukkit.event.block.BlockPistonExtendEvent;
import org.bukkit.event.block.BlockPistonRetractEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityChangeBlockEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerItemHeldEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.event.player.PlayerSwapHandItemsEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.BoundingBox;
import org.bukkit.util.Vector;
import org.encinet.mik.shared.menu.runtime.space.MenuOcclusionGeometry;
import org.encinet.mik.shared.i18n.LanguageChangeListener;
import org.encinet.mik.shared.i18n.LanguageService;
import org.encinet.mik.shared.i18n.Message;
import org.encinet.mik.shared.i18n.RichArg;
import org.encinet.mik.integration.axiom.AxiomGizmoService;
import org.encinet.mik.integration.axiom.AxiomImage;
import org.encinet.mik.integration.axiom.AxiomImageService;
import org.encinet.mik.shared.util.ShutdownSequence;
import org.encinet.mik.shared.menu.ui.UiRotation;
import org.encinet.mik.shared.menu.ui.UiVector3;
import org.encinet.mik.shared.menu.ui.UiKey;
import org.encinet.mik.shared.menu.ui.UiLength;
import org.encinet.mik.shared.menu.ui.UiTransform;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Predicate;

/** Owns one declarative menu lifecycle and projects it to the viewer's client UI. */
public final class FloatingMenuService implements Listener, LanguageChangeListener {
    private static final double HOVER_SURFACE_MARGIN = 0.04D;
    private static final double SURFACE_DISTANCE_EPSILON = 1.0E-4D;
    private static final int MENU_STATUS_SYNC_INTERVAL_TICKS = 5;
    private static final FloatingMenuWorldInteractionGuard WORLD_INTERACTION_GUARD =
            FloatingMenuWorldInteractionGuard.UNIFIED;
    private final JavaPlugin plugin;
    private final VirtualMenuEntityRenderer virtualEntities = new VirtualMenuEntityRenderer();
    private final MenuSoundFeedback sounds = new MenuSoundFeedback();
    private final MenuTooltipController tooltips;
    private final AxiomGizmoService.Scope axiomGizmos;
    private final AxiomImageService axiomImages;
    private final MenuImageRenderer images;
    private final MenuUsageDisplayController menuStatusDisplays;
    private final LanguageService languageService;
    private final Predicate<Player> externalUiOpen;
    private final FloatingMenuSettingsStore settings;
    private final Map<UUID, Session> sessions = new HashMap<>();
    private final MenuWorldPanels<Session> worldPanels;
    private final Map<UUID, MenuInputGate> inputGates = new HashMap<>();
    private final Map<UUID, UUID> pointerOwners = new HashMap<>();
    private final Map<Integer, Target> targets = new HashMap<>();
    private final Set<UUID> scrollCaptures = new HashSet<>();
    private final MenuInputSessions inputs = new MenuInputSessions(this::inputFinished);
    private final MenuSpaceRefits spaceRefits = new MenuSpaceRefits();
    private final MenuTrackedModels trackedModels = new MenuTrackedModels();
    private BukkitTask animationTask;
    private int menuStatusSyncTicks;
    private Consumer<Player> mainMenuOpener;
    private volatile boolean disabled;

    public FloatingMenuService(JavaPlugin plugin, AxiomGizmoService axiomGizmoService, AxiomImageService axiomImages,
                               LanguageService languageService) {
        this(plugin,axiomGizmoService,axiomImages,languageService,FloatingMenuService::inventoryOpen);
    }

    FloatingMenuService(JavaPlugin plugin, AxiomGizmoService axiomGizmoService, AxiomImageService axiomImages,
                        LanguageService languageService, Predicate<Player> externalUiOpen) {
        this.plugin = plugin;
        this.externalUiOpen = java.util.Objects.requireNonNull(externalUiOpen);
        AxiomGizmoService gizmoService = java.util.Objects.requireNonNull(
                axiomGizmoService, "axiomGizmoService");
        this.axiomGizmos = gizmoService.scope("floating-menu");
        this.axiomImages = java.util.Objects.requireNonNull(axiomImages, "axiomImages");
        this.images = new MenuImageRenderer(virtualEntities, axiomImages);
        this.tooltips = new MenuTooltipController(virtualEntities, gizmoService.scope("floating-menu-tooltips"));
        this.languageService = java.util.Objects.requireNonNull(
                languageService, "languageService");
        this.menuStatusDisplays = new MenuUsageDisplayController(
                this.languageService, gizmoService.scope("floating-menu-status"));
        this.settings = new FloatingMenuSettingsStore(plugin);
        this.worldPanels = new MenuWorldPanels<>(new MenuWorldPanels.Host<>() {
            public void requireThread(String operation) { requirePrimaryThread(operation); }
            public boolean enabled() { return !disabled; }
            public Session create(Player player, MenuScene scene, MenuWorldPanels.Mount mount) {
                return Session.create(player,UUID.randomUUID(),scene,List.of(),preferences(player),
                        new MenuPresentation(),mount,gate(player.getUniqueId()),spaceRefits);
            }
            public void update(Session session, Player player, MenuScene scene, MenuWorldPanels.Mount mount) {
                session.inputGate.contentChanged();
                FloatingMenuService.this.update(session,player,scene,mount);
            }
            public void open(Session session, Player player) {
                session.inputGate.contentChanged();
                session.hostPaused = sessions.containsKey(session.playerId) || !MenuWorldPresentation.nearby(session.mount.surface(),player);
                if (!session.hostPaused) synchronizePlacementVisibility(session,player);
                transition(session,FloatingMenuState.CLOSED,FloatingMenuState.OPENING,null);
            }
            public void close(Session session, FloatingMenuCloseReason reason) { closeMounted(session,reason); }
            public FloatingMenuHandle handle(Session session) { return new Handle(session.id,session.playerId); }
        });
    }

    public void enable() {
        if (disabled) throw new IllegalStateException("Floating menu service has been disabled");
        if (animationTask != null) return;
        try {
            settings.enable().thenRun(() -> execute(() -> {
                for (Session session : allSessions()) {
                    Player player = Bukkit.getPlayer(session.playerId);
                    if (player == null) continue;
                    update(session, player, session.definition);
                }
            }));
            Bukkit.getPluginManager().registerEvents(this, plugin);
            trackedModels.seed(Bukkit.getOnlinePlayers());
            languageService.addLanguageChangeListener(this);
            animationTask = Bukkit.getScheduler().runTaskTimer(plugin, (Runnable) this::tick, 1L, 1L);
            plugin.getLogger().info("Floating menu renderer: virtual entities");
        } catch (RuntimeException | LinkageError error) {
            try {
                disable();
            } catch (RuntimeException | LinkageError cleanupError) {
                error.addSuppressed(cleanupError);
            }
            throw error;
        }
    }

    public void disable() {
        if (disabled) return;
        disabled = true;
        ShutdownSequence shutdown = new ShutdownSequence();
        BukkitTask task = animationTask;
        animationTask = null;
        if (task != null) shutdown.attempt("floating menu animation task", task::cancel);
        shutdown.attempt("floating menu geometry worker", spaceRefits::close);
        trackedModels.clear();
        shutdown.attempt("floating menu listeners", () -> HandlerList.unregisterAll(this));
        shutdown.attempt("floating menu language listener", () ->
                languageService.removeLanguageChangeListener(this));
        closeAllImmediately(FloatingMenuCloseReason.PLUGIN_DISABLE, shutdown);
        shutdown.attempt("world menu scopes",worldPanels::close);
        shutdown.attempt("menu status displays", menuStatusDisplays::disable);
        shutdown.attempt("floating menu Axiom gizmo scope", axiomGizmos::close);
        shutdown.attempt("tooltip Axiom gizmo scope", tooltips::close);
        shutdown.attempt("menu preference writer", settings::close);
        shutdown.finish("floating menu service");
    }

    public WorldMenuScope worldPanels() {
        return worldPanels.scope();
    }

    private MenuInputGate gate(UUID viewer) { return inputGates.computeIfAbsent(viewer,_ -> new MenuInputGate(System::nanoTime)); }

    private MenuWorkspaceSession.Labels windowLabels(Player player) {
        return new MenuWorkspaceSession.Labels(languageService.text(player, Message.BACK, NamedTextColor.WHITE), languageService.text(player, Message.CLOSE, NamedTextColor.WHITE),
                languageService.text(player, Message.MENU_WINDOW_MINIMIZE, NamedTextColor.WHITE), languageService.text(player, Message.MENU_WINDOW_RESTORE, NamedTextColor.WHITE),
                languageService.text(player, Message.MENU_WINDOW_BLOCKED, NamedTextColor.WHITE),
                languageService.text(player, Message.MENU_WINDOW_MOVE, NamedTextColor.WHITE));
    }

    private MenuWorkspaceSession createWorkspace(Session session) {
        return new MenuWorkspaceSession(session.id, new MenuWorkspaceSession.Host() {
            public void requireThread(String operation) { requirePrimaryThread(operation); }
            public void execute(Runnable action) { FloatingMenuService.this.execute(action); }
            public FloatingMenuHandle root() { return new Handle(session.id, session.playerId); }
            public void changed() {
                if (!active(session)) return;
                Player viewer = Bukkit.getPlayer(session.playerId);
                if (viewer != null) {
                    update(session, viewer, session.requestedScene());
                    synchronizePlacementVisibility(session, viewer);
                }
            }
            public void focusChanged() {
                if (!active(session)) return;
                inputs.invalidate(session.playerId);
                tooltips.clear(session.playerId);
                session.clearPressFeedback();
                session.inputGate.consume();
                if (session.requestedPopover() != null && session.popoverOwner != null
                        && !session.popoverOwner.equals(session.workspace.focused())) {
                    Player viewer = Bukkit.getPlayer(session.playerId);
                    if (!session.workspace.contains(session.popoverOwner)) {
                        disposePopoverPanel(session);
                        var next = session.requestedScene().toBuilder().popover(null).build();
                        session.discardPendingLayout();
                        session.authored = next;
                    } else if (viewer != null) dismissPopover(session,viewer);
                }
            }
            public boolean cancelInput(UUID owner) {
                if (!owner.equals(session.workspace.focused()) || !inputs.active(session.playerId)) return false;
                inputs.invalidate(session.playerId); session.inputGate.consume(); return true;
            }
            public void lifecycle(MenuScene scene, FloatingMenuHandle handle, FloatingMenuState before,
                                  FloatingMenuState after, FloatingMenuCloseReason reason) {
                Player viewer = Bukkit.getPlayer(session.playerId);
                if (viewer != null) notifyLifecycle(scene, viewer, handle, before, after, reason);
            }
            public void rootClosed(FloatingMenuCloseReason reason) {
                Player viewer = Bukkit.getPlayer(session.playerId);
                if (viewer != null && active(session)) FloatingMenuService.this.close(viewer, reason);
            }
            public void failure(RuntimeException error) {
                plugin.getLogger().log(java.util.logging.Level.WARNING, "Window close decision failed", error);
            }
            public MenuInputLease suspend(UUID owner) { return session.workspace.suspend(owner); }
            public void move(UUID owner) {
                Player viewer = Bukkit.getPlayer(session.playerId);
                if (viewer != null) beginWindowMove(session,viewer,owner);
            }
            public void popover(UUID owner, UiKey source, Function<Runnable, MenuPanel> content) {
                Player viewer = Bukkit.getPlayer(session.playerId);
                if (viewer != null) new Handle(session.id,session.playerId).openManagedPopover(source, content,
                        languageService.text(viewer, Message.CLOSE, NamedTextColor.WHITE),false,(_,_) -> {},owner);
            }
            public void popover(UUID owner, MenuPopover content) {
                new Handle(session.id,session.playerId).openManagedPopover(content.source(), _ -> new MenuPanel() {
                    public MenuScene render() { return MenuScene.screen("popover-content",content.title()).content(content.content()).build(); }
                    public org.encinet.mik.shared.menu.ui.UiNode headerActions() { return content.actions(); }
                },content.closeLabel(),content.modal(),content.dismissed(),owner);
            }
            public boolean closePopover(UUID owner, MenuPopover expected) {
                Player viewer = Bukkit.getPlayer(session.playerId);
                if (viewer == null || !owner.equals(session.popoverOwner)
                        || expected != null && !expected.sameScope(session.requestedPopover())) return false;
                return dismissPopover(session,viewer);
            }
        });
    }

    private FloatingMenuHandle actionHandle(Session session, String path) {
        if (session.workspace == null) return new Handle(session.id,session.playerId);
        UUID owner = MenuPopover.owns(path) && session.popoverOwner != null ? session.popoverOwner : session.workspace.ownerOf(path);
        return session.workspace.contains(owner) ? session.workspace.handle(owner) : new Handle(session.id,session.playerId);
    }

    /** The entire published window plane protects its background, including transparent and disabled content. */
    private UUID pointedWindow(Session session, Location eye) {
        if (session.workspace == null || session.workspace.empty()) return session.id;
        var path = MenuWindowInput.frontmost(session.layoutSnapshot.panels(), eye.toVector(), eye.getDirection(),
                pose -> session.position(pose).toVector(), session.orientation, session.spatialScale);
        return path == null ? session.id : session.workspace.ownerOf(path);
    }

    private List<Session> allSessions() {
        var result = new ArrayList<>(sessions.values()); result.addAll(worldPanels.all()); return List.copyOf(result);
    }

    private Session lookup(UUID viewer, UUID id) {
        var current = sessions.get(viewer);
        if (current != null && current.id.equals(id)) return current;
        return worldPanels.find(viewer,id);
    }

    private Session handleSession(UUID viewer, UUID id) {
        var exact = lookup(viewer,id); return exact == null ? sessions.get(viewer) : exact;
    }

    private boolean active(Session session) { return lookup(session.playerId,session.id) == session; }

    private Session inputOwner(Player player) {
        if (inputBlocked(player)) return null;
        var foreground = sessions.get(player.getUniqueId());
        if (foreground != null) return !foreground.obstructed() ? foreground : null;
        var previous = pointerOwners.get(player.getUniqueId());
        var held = previous == null ? null : worldPanels.find(player.getUniqueId(),previous);
        if (held != null && !held.obstructed() && (tooltips.occludes(player) || tooltips.holds(player,held.totalTicks))
                && available(held,player)) return held;
        Session nearest = null;
        double distance = Double.POSITIVE_INFINITY;
        for (var candidate : worldPanels.views(player.getUniqueId())) {
            if (!candidate.playerId.equals(player.getUniqueId()) || candidate.state != FloatingMenuState.ACTIVE || candidate.obstructed()) continue;
            var hit = MenuWorldPresentation.hit(candidate.mount.surface(),candidate.origin,candidate.layoutSnapshot.frame().size(),player.getEyeLocation());
            if (hit.isEmpty() || hit.get().distance() >= distance || !available(candidate,player)) continue;
            nearest = candidate; distance = hit.get().distance();
        }
        return nearest;
    }

    private boolean available(Session session, Player player) {
        try { return session.mount.available().test(player); }
        catch (RuntimeException error) {
            plugin.getLogger().log(java.util.logging.Level.WARNING,"World menu availability failed for " + session.id,error);
            closeMounted(session,FloatingMenuCloseReason.ERROR);
            return false;
        }
    }

    private int reservedEntities(Session owner) {
        return owner.mount == null ? 0 : worldPanels.reservedEntities(owner);
    }

    private void closeMounted(Session session, FloatingMenuCloseReason reason) {
        if (session.mount != null && active(session)) removeCurrentVisuals(session,FloatingMenuState.CLOSED,reason);
    }

    private void clearWorldViews(UUID viewer, FloatingMenuCloseReason reason) {
        try { worldPanels.clear(viewer,reason); }
        finally { pointerOwners.remove(viewer); }
    }

    public void setMainMenuOpener(Consumer<Player> opener) {
        this.mainMenuOpener = java.util.Objects.requireNonNull(opener, "opener");
    }

    public void clearMainMenuOpener() {
        mainMenuOpener = null;
    }

    public FloatingMenuScale scale(Player player) {
        return preferences(player).layout();
    }

    public FloatingMenuPreferences preferences(Player player) {
        return settings.preferences(java.util.Objects.requireNonNull(player, "player").getUniqueId());
    }

    public void resetInterface(Player player, FloatingMenuFieldOfView fov) {
        requirePrimaryThread("resetInterface");
        selectPreferences(player, FloatingMenuPreferences.DEFAULT.withFieldOfView(fov)
                .withReducedMotion(preferences(player).reducedMotion()));
    }

    public void openSettings(Player player) {
        requirePrimaryThread("openSettings");
        java.util.Objects.requireNonNull(player, "player");
        final class View implements Runnable {
            private final FloatingMenuSettingsPanel panel = createSettingsPanel(player, this);
            private FloatingMenuHandle handle;
            private boolean closed;
            @Override public void run() {
                if (closed) return;
                MenuScene content = panel.renderStandalone();
                MenuScene scene = content.toBuilder().screen("interface-settings")
                        .lifecycle(FloatingMenuLifecycle.combine((_, _, _, current, _) -> {
                            if (current == FloatingMenuState.CLOSING || current == FloatingMenuState.CLOSED) {
                                closed = true;
                                panel.close();
                            }
                        }, content.lifecycle())).build();
                if (handle == null) { handle = present(player, scene); panel.attach(handle); }
                else handle.update(scene);
            }
        }
        new View().run();
    }

    public MenuPanel settingsPanel(Player player, Runnable redraw) {
        requirePrimaryThread("settingsPanel");
        return createSettingsPanel(player, redraw);
    }

    private FloatingMenuSettingsPanel createSettingsPanel(Player player, Runnable redraw) {
        return new FloatingMenuSettingsPanel(player, languageService, () -> preferences(player),
                selected -> selectPreferences(player, selected), redraw);
    }

    private void selectPreferences(Player player, FloatingMenuPreferences selected) {
        requirePrimaryThread("selectPreferences");
        if (!selected.equals(preferences(player))) settings.setPreferences(player.getUniqueId(), selected);
        // The owner's redraw measures the requested settings before the visible view adopts them.
    }

    private void commitPreferences(Session session, FloatingMenuPreferences selected) {
        boolean changed = !selected.equals(session.preferences);
        if (selected.reducedMotion()) session.exits.clear(parts -> destroySnapshots(Bukkit.getPlayer(session.playerId),parts));
        if (!selected.theme().equals(session.preferences.theme())) {
            for (Decoration decoration : session.decorations) {
                decoration.iconPaint = null;
                decoration.rangePaint = null;
            }
            tooltips.clear(session.playerId);
        }
        session.preferences = selected;
        session.animation = selected.reducedMotion() ? session.definition.animation().reduced() : session.definition.animation();
        if (selected.reducedMotion()) session.reveal.snap(1, session.totalTicks);
        session.layoutDirty |= changed;
    }

    private void toggleMainMenu(Player player) {
        Session session = sessions.get(player.getUniqueId());
        if (session != null) new Handle(session.id,session.playerId).back();
        else if (mainMenuOpener != null) mainMenuOpener.accept(player);
    }

    /** Opens a declarative menu and returns a stable handle for external control. */
    public FloatingMenuHandle open(Player player, MenuScene definition) {
        requirePrimaryThread("open");
        java.util.Objects.requireNonNull(player, "player");
        java.util.Objects.requireNonNull(definition, "definition");
        Session current = sessions.get(player.getUniqueId());
        if (current != null && dismissPopover(current, player)) {
            current = sessions.get(player.getUniqueId());
        }
        List<Frame> ancestors = new ArrayList<>();
        boolean suspendCurrent = current != null && current.state != FloatingMenuState.CLOSING;
        if (suspendCurrent
                && current.definition != null) {
            ancestors.addAll(current.ancestors);
            ancestors.add(new Frame(current.id, current.authored,
                    current.refreshRevision, current.presentation));
        }
        return openDefinition(player, definition, ancestors, suspendCurrent, false);
    }

    /** Replaces the complete hierarchy and establishes a new root screen. */
    public FloatingMenuHandle openRoot(Player player, MenuScene definition) {
        requirePrimaryThread("openRoot");
        java.util.Objects.requireNonNull(player, "player");
        java.util.Objects.requireNonNull(definition, "definition");
        return openDefinition(player, definition, List.of(), false, false);
    }

    public FloatingMenuHandle present(Player player, MenuScene definition) {
        requirePrimaryThread("present");
        if (disabled) throw new IllegalStateException("Floating menu service has been disabled");
        java.util.Objects.requireNonNull(player, "player");
        java.util.Objects.requireNonNull(definition, "definition");
        Session current = sessions.get(player.getUniqueId());
        if (current != null && current.state != FloatingMenuState.CLOSING
                && definition.screenId() != null
                && definition.screenId().equals(current.definition.screenId())) {
            update(current, player, definition);
            if (active(current) && current.workspace != null && current.workspace.minimized()) current.workspace.restore(current.id);
            return new Handle(current.id, current.playerId);
        }
        if (current != null && current.state != FloatingMenuState.CLOSING
                && definition.screenId() != null) {
            for (int index = current.ancestors.size() - 1; index >= 0; index--) {
                Frame frame = current.ancestors.get(index);
                if (definition.screenId().equals(frame.definition.screenId())) {
                    List<Frame> remaining = new ArrayList<>(current.ancestors.subList(0, index));
                    openConfigured(player, frame.id, definition, remaining,
                            false, true, FloatingMenuCloseReason.REPLACED);
                    return new Handle(frame.id, player.getUniqueId());
                }
            }
        }
        return open(player, definition);
    }

    public void execute(Runnable task) {
        if (disabled || !plugin.isEnabled()) return;
        if (Bukkit.isPrimaryThread()) task.run();
        else Bukkit.getScheduler().runTask(plugin, () -> { if (!disabled) task.run(); });
    }

    public Optional<FloatingMenuHandle> current(Player player) {
        requirePrimaryThread("current");
        Session session = sessions.get(player.getUniqueId());
        if (session != null) return Optional.of(session.workspace == null ? new Handle(session.id, session.playerId) : session.workspace.handle(session.workspace.focused()));
        return Optional.empty();
    }

    public Predicate<Location> worldOverlayVisibility(Player player) {
        requirePrimaryThread("worldOverlayVisibility");
        Session session = inputOwner(player);
        if (session == null || session.obstructed() || session.state == FloatingMenuState.CLOSED || session.state == FloatingMenuState.SUSPENDED)
            return _ -> true;
        return worldOverlayMask(session,player);
    }

    private MenuWorldOverlayMask worldOverlayMask(Session session, Player player) {
        var surfaces = new ArrayList<>(session.tooltipSurfaces());
        tooltips.surface(player).ifPresent(surfaces::add);
        return new MenuWorldOverlayMask(player.getEyeLocation(),surfaces);
    }

    private static void maskWorldText(Decoration decoration, Location at, float yaw, float pitch, MenuWorldOverlayMask mask) {
        boolean covered = mask != null && mask.occludes(decoration.definition,at,yaw,pitch);
        if (covered != decoration.interfaceOccluded) {
            decoration.interfaceOccluded = covered;
            decoration.metadata.invalidate();
        }
    }

    public MenuInputLease beginConfirmation(Player player) {
        return beginConfirmation(player, () -> { });
    }

    public MenuInputLease beginConfirmation(Player player, Runnable ended) {
        requirePrimaryThread("beginInput");
        if (disabled) throw new IllegalStateException("Floating menu service has been disabled");
        UUID playerId = player.getUniqueId();
        Session owner = sessions.get(playerId);
        UUID window = owner == null || owner.workspace == null ? null : owner.workspace.focused();
        MenuInputLease lease = inputs.begin(playerId, () -> player.isOnline()
                && sessions.get(playerId) == owner && (window == null || owner.workspace.allowed(window)
                && window.equals(owner.workspace.focused())), ended);
        tooltips.clear(playerId);
        scrollCaptures.remove(playerId);
        return lease;
    }

    private void inputFinished(UUID playerId, MenuInputSessions.Finish reason) {
        Player player = Bukkit.getPlayer(playerId);
        if (player != null && player.isOnline() && reason == MenuInputSessions.Finish.INVALIDATED) player.closeDialog();
        Session session = sessions.get(playerId);
        if (session != null) {
            session.layoutDirty = true;
            updateScrollCapture(session);
        }
    }

    public MenuInputLease beginChatInput(Player player, Consumer<String> text, Runnable ended) {
        java.util.Objects.requireNonNull(text, "text");
        return beginChat(player, MenuInputSessions.Delivery.LATEST, text, ended);
    }

    public MenuInputLease beginChatOnce(Player player, Consumer<String> text, Runnable ended) {
        java.util.Objects.requireNonNull(text, "text");
        return beginChat(player, MenuInputSessions.Delivery.ONCE, text, ended);
    }

    private MenuInputLease beginChat(Player player, MenuInputSessions.Delivery delivery, Consumer<String> text, Runnable ended) {
        requirePrimaryThread("beginChatInput");
        java.util.Objects.requireNonNull(ended, "ended");
        if (disabled) throw new IllegalStateException("Floating menu service has been disabled");
        UUID playerId = player.getUniqueId();
        Session owner = sessions.get(playerId);
        if (owner == null) throw new IllegalStateException("Chat input needs an open menu");
        var layerSource = owner.definition.popover() == null ? null : owner.definition.popover().source();
        UUID inputWindow = owner.workspace == null ? owner.id : owner.workspace.focused();
        java.util.function.BooleanSupplier active = () -> player.isOnline() && sessions.get(playerId) == owner
                && (owner.workspace == null || owner.workspace.focused().equals(inputWindow) && owner.workspace.allowed(inputWindow))
                && java.util.Objects.equals(layerSource, owner.definition.popover() == null ? null : owner.definition.popover().source())
                && (owner.state == FloatingMenuState.OPENING || owner.state == FloatingMenuState.ACTIVE);
        Runnable finished = () -> {
            try { ended.run(); }
            catch (RuntimeException error) {
                plugin.getLogger().log(java.util.logging.Level.WARNING, "Menu chat input cleanup failed for " + playerId, error);
            }
        };
        return switch (delivery) {
            case LATEST -> inputs.beginChat(playerId, active, raw -> deliverChat(playerId, () -> text.accept(raw)), finished);
            case ONCE -> inputs.beginChatOnce(playerId, active, raw -> deliverChat(playerId, () -> text.accept(raw)), finished);
            case NONE -> throw new IllegalArgumentException("Chat input needs a delivery mode");
        };
    }

    private void deliverChat(UUID playerId, Runnable delivery) {
        try { delivery.run(); }
        catch (RuntimeException error) {
            inputs.invalidate(playerId);
            plugin.getLogger().log(java.util.logging.Level.WARNING, "Menu chat input failed for " + playerId, error);
        }
    }

    public void input(Player player, org.encinet.mik.shared.menu.MenuInputForm form) {
        requirePrimaryThread("input");
        if (disabled) throw new IllegalStateException("Floating menu service has been disabled");
        MenuInputEditor.open(this, languageService, player, java.util.Objects.requireNonNull(form, "form"));
    }

    public org.encinet.mik.shared.menu.MenuDialogSession editText(Player player, Component title, MenuInputForm.Field field, String value,
            Component problem, Component done, Component cancel, Consumer<String> accepted, Runnable cancelled) {
        return org.encinet.mik.shared.menu.MenuDialogs.editText(plugin, player, title, field, value, problem, done, cancel, accepted, cancelled);
    }

    public org.encinet.mik.shared.menu.MenuFormSession inlineInput(Player player,
            org.encinet.mik.shared.menu.MenuInputForm form, Runnable changed, Runnable finished) {
        requirePrimaryThread("inlineInput");
        if (disabled) throw new IllegalStateException("Floating menu service has been disabled");
        var editor = new MenuInputEditor(this, languageService, player, java.util.Objects.requireNonNull(form));
        editor.inline(changed, finished);
        return editor;
    }

    public MenuQuerySession queryInput(Player player, Component placeholder, int maximumLength,
                                       Consumer<String> update, Runnable redraw) {
        requirePrimaryThread("queryInput");
        if (disabled) throw new IllegalStateException("Floating menu service has been disabled");
        return queryEditor(player, placeholder, maximumLength, update, redraw, () -> { });
    }

    public <T> void search(Player player, MenuSearch<T> search) {
        requirePrimaryThread("search");
        if (disabled) throw new IllegalStateException("Floating menu service has been disabled");
        var labels = new MenuSearchWindow.Labels(languageService.text(player,Message.MENU_SEARCH_LOADING,NamedTextColor.YELLOW),
                languageService.text(player,Message.MENU_SEARCH_EMPTY,NamedTextColor.WHITE),
                languageService.text(player,Message.MENU_SEARCH_FAILED,NamedTextColor.RED),
                languageService.text(player,Message.MENU_SEARCH_RETRY,NamedTextColor.AQUA),
                languageService.text(player,Message.BACK,NamedTextColor.WHITE),
                (shown,total) -> languageService.text(player,Message.MENU_SEARCH_LIMIT,NamedTextColor.YELLOW,shown,total));
        new MenuSearchWindow<>(this,player,java.util.Objects.requireNonNull(search),labels,
                error -> plugin.getLogger().log(java.util.logging.Level.WARNING,"Menu search failed for "+player.getUniqueId(),error)).open();
    }

    public MenuQueryEditor queryEditor(Player player, Component placeholder, int maximumLength,
                                Consumer<String> update, Runnable redraw, Runnable cancelled) {
        var labels = new MenuQueryEditor.Labels(
                languageService.rich(player, Message.MENU_QUERY_HINT_RICH, NamedTextColor.AQUA,
                        RichArg.component("chatKey", Component.keybind("key.chat", NamedTextColor.WHITE))),
                languageService.text(player, Message.MENU_INPUT_CLEAR, NamedTextColor.WHITE),
                languageService.text(player, Message.MENU_QUERY_CANCEL, NamedTextColor.YELLOW),
                languageService.text(player, Message.MENU_QUERY_SINGLE_LINE, NamedTextColor.YELLOW),
                length -> languageService.text(player, Message.MENU_QUERY_TOO_LONG, NamedTextColor.YELLOW,
                        length, maximumLength));
        return new MenuQueryEditor(placeholder, maximumLength, labels,
                (text, ended) -> beginChatOnce(player, text, ended), update, redraw, cancelled);
    }

    /** Thread-safe ingress, wired before chat channel routing; accepted text is delivered by the next menu tick. */
    public boolean consumeChatInput(UUID playerId, String raw) {
        return !disabled && inputs.offerText(playerId, raw);
    }

    private boolean inputBlocked(Player player) {
        return inputs.blocking(player.getUniqueId()) || externalUiOpen.test(player);
    }

    private static boolean inventoryOpen(Player player) {
        InventoryType type = player.getOpenInventory().getType();
        return type != InventoryType.CRAFTING && type != InventoryType.CREATIVE;
    }

    private FloatingMenuHandle openDefinition(Player player, MenuScene definition,
                                              List<Frame> ancestors, boolean suspendCurrent,
                                              boolean resumed) {
        UUID id = UUID.randomUUID();
        openConfigured(player, id, definition, ancestors, suspendCurrent, resumed,
                FloatingMenuCloseReason.REPLACED);
        return new Handle(id, player.getUniqueId());
    }

    private void openConfigured(Player player, UUID id, MenuScene definition,
                                List<Frame> ancestors, boolean suspendCurrent,
                                boolean resumed, FloatingMenuCloseReason replacementReason) {
        if (disabled) throw new IllegalStateException("Floating menu service has been disabled");
        Session current = sessions.get(player.getUniqueId());
        Frame parent = resumed && current != null ? current.ancestor(id) : null;
        var shared = current == null || current.obstructed() || current.state == FloatingMenuState.CLOSING
                || !player.getWorld().equals(current.openedAt.getWorld()) ? Map.<UiKey,MenuSharedElements.Source>of()
                : MenuSharedElements.capture(current.layoutSnapshot,path -> {
                    var button = current.button(path); return button == null || !inputVisible(current,button) ? null : button.surface;
                });
        MenuPresentation presentation = parent == null ? new MenuPresentation() : parent.presentation;
        var timing = MenuTiming.start("first_frame");
        Session session;
        try {
            session = Session.create(player, id, definition, ancestors, preferences(player), presentation, null,
                    gate(player.getUniqueId()), spaceRefits);
        } catch (RuntimeException failure) {
            MenuTiming.finish(timing, "layout_error", 0);
            throw failure;
        }
        session.firstFrame = timing;
        inputs.invalidate(player.getUniqueId());
        if (current != null) {
            List<Frame> framesToRetain = ancestors;
            if (suspendCurrent) {
                removeCurrentVisuals(current, FloatingMenuState.SUSPENDED, null);
            } else {
                removeCurrentVisuals(current, FloatingMenuState.CLOSED, replacementReason);
                framesToRetain = closeDiscardedAncestors(current, ancestors, id,
                        replacementReason);
            }
            // Focus and lifecycle callbacks may open another screen while the old
            // one is being removed. Keep that screen and close frames which the
            // abandoned navigation would otherwise leave suspended.
            if (sessions.containsKey(player.getUniqueId())) {
                session.finishFirstFrame("replaced");
                for (Frame frame : framesToRetain) {
                    frame.presentation.clearMeasurements();
                    notifyLifecycle(frame.definition, player,
                            new Handle(frame.id, player.getUniqueId()),
                            FloatingMenuState.SUSPENDED, FloatingMenuState.CLOSED,
                            replacementReason);
                }
                return;
            }
        }
        sessions.put(player.getUniqueId(), session);
        session.workspace = createWorkspace(session);
        try {
            update(session, player, definition);
            for (var mounted : worldPanels.views(session.playerId)) pauseWorld(mounted,player,true);
            if (!active(session)) return;
            session.sharedSources = shared;
            menuStatusDisplays.update(player, session.definition.screenId());
            FloatingMenuState previous = resumed
                    ? FloatingMenuState.SUSPENDED : FloatingMenuState.CLOSED;
            synchronizePlacementVisibility(session, player);
            transition(session, previous, FloatingMenuState.OPENING, null);
        } catch (RuntimeException exception) {
            closeIfCurrent(session, FloatingMenuCloseReason.ERROR);
            throw exception;
        }
    }

    public void close(Player player) {
        close(player, FloatingMenuCloseReason.USER);
    }

    private void close(Player player, FloatingMenuCloseReason reason) {
        requirePrimaryThread("close");
        inputs.invalidate(player.getUniqueId());
        tooltips.clear(player.getUniqueId());
        Session session = sessions.get(player.getUniqueId());
        if (session != null && session.state != FloatingMenuState.CLOSING) {
            session.exits.clear(parts -> destroySnapshots(player,parts));
            disposePopoverPanel(session);
            FloatingMenuState previous = session.state;
            session.finishFirstFrame("closed");
            session.cancelSpace();
            session.state = FloatingMenuState.CLOSING;
            session.clearPressFeedback();
            session.layoutDirty = true;
            session.closeReason = reason;
            session.age = 0;
            session.reveal.to(0, session.totalTicks, session.animation.closingTicks(), session.animation.closingEasing());
            notifyLifecycle(session.definition, player, new Handle(session.id, session.playerId),
                    previous, FloatingMenuState.CLOSING, null);
            if (!active(session)) return;
            updateScrollCapture(session);
        }
    }

    public void closeAllImmediately() {
        ShutdownSequence shutdown = new ShutdownSequence();
        closeAllImmediately(FloatingMenuCloseReason.PLUGIN_DISABLE, shutdown);
        shutdown.finish("floating menus");
    }

    private void closeAllImmediately(FloatingMenuCloseReason reason, ShutdownSequence shutdown) {
        shutdown.attempt("menu native input sessions", inputs::clear);
        shutdown.attempt("menu tooltips", tooltips::clearAll);
        for (UUID playerId : List.copyOf(sessions.keySet())) {
            shutdown.attempt("menu for " + playerId,
                    () -> closeImmediately(playerId, reason));
        }
        shutdown.attempt("world menu views",() -> worldPanels.clear(reason));
        if (disabled) { inputGates.clear(); pointerOwners.clear(); }

    }

    private void tick() {
        var timing = MenuTiming.start("main_menu_tick");
        try { tickMenus(); }
        finally { MenuTiming.finish(timing); }
    }

    private void tickMenus() {
        inputs.tick();
        for (Session session : allSessions()) {
            try {
                tick(session);
                if (active(session) && session.visualsSpawned && !session.obstructed()
                        && (session.state == FloatingMenuState.OPENING || session.state == FloatingMenuState.ACTIVE)) {
                    var committed = session.layoutSnapshot;
                    session.windows.publish(committed.frame(),() -> active(session) && !session.obstructed()
                            && session.layoutSnapshot == committed,
                            error -> plugin.getLogger().log(java.util.logging.Level.WARNING,"Menu window observer failed",error));
                } else session.windows.clear();
            } catch (RuntimeException exception) {
                plugin.getLogger().log(java.util.logging.Level.SEVERE,
                        "Floating menu tick failed for " + session.playerId, exception);
                closeIfCurrent(session, FloatingMenuCloseReason.ERROR);
            }
        }
        for (var viewer : allSessions().stream().map(view -> view.playerId).distinct().toList()) {
            Player player = Bukkit.getPlayer(viewer);
            if (player == null || !player.isOnline()) continue;
            try {
                var owner = inputOwner(player);
                if (owner == null) pointerOwners.remove(viewer); else pointerOwners.put(viewer,owner.id);
                var foreground = sessions.get(viewer);
                if (foreground != null) updatePointer(foreground,player,owner == foreground);
                for (var view : worldPanels.views(viewer)) updatePointer(view,player,owner == view);
                if (owner != null && active(owner)) { updateTooltip(owner,player); updateScrollCapture(owner); }
                else { tooltips.clear(viewer); scrollCaptures.remove(viewer); }
            } catch (RuntimeException error) {
                plugin.getLogger().log(java.util.logging.Level.SEVERE,"World menu input refresh failed for " + viewer,error);
                tooltips.clear(viewer); scrollCaptures.remove(viewer);
            }
        }
        if (++menuStatusSyncTicks >= MENU_STATUS_SYNC_INTERVAL_TICKS) {
            menuStatusSyncTicks = 0;
            menuStatusDisplays.updateTrackedPlayers(activeScreenIds());
        }
        spaceRefits.sample(Bukkit::getPlayer, trackedModels::forViewer);
    }

    private Map<UUID, String> activeScreenIds() {
        Map<UUID, String> screens = new HashMap<>();
        sessions.forEach((playerId, session) ->
                screens.put(playerId, session.definition.screenId()));
        return screens;
    }

    private void tick(Session session) {
        if (!active(session)) return;
        Player player = Bukkit.getPlayer(session.playerId);
        if (player == null || !player.isOnline()) {
            closeIfCurrent(session, FloatingMenuCloseReason.QUIT);
            return;
        }
        if (!player.getWorld().equals(session.openedAt.getWorld())) {
            closeIfCurrent(session, FloatingMenuCloseReason.WORLD_CHANGE);
            return;
        }
        if (session.mount == null && session.definition.movementPolicy().exceeded(
                player.getEyeLocation().distanceSquared(session.openedAt))) {
            closeImmediately(session.playerId, FloatingMenuCloseReason.DISTANCE);
            return;
        }
        if (session.mount == null && session.definition.anchorMode().followsPosition()
                && FloatingMenuAnchorMotion.translateView(session.anchorPlayerPosition, player.getLocation(), session.openedAt, session.anchorView))
            session.spaceDirty = true;
        if (session.mount == null && session.definition.anchorMode() == FloatingMenuAnchorMode.INERTIAL_TOOLBAR) {
            session.followHead(player, session.pointedId != null || inputBlocked(player)
                    || tooltips.holds(player, session.totalTicks));
        }
        if (session.mount != null) {
            if (!session.preferences.equals(preferences(player))) update(session,player,session.definition);
            if (!active(session)) return;
            pauseWorld(session,player,sessions.containsKey(session.playerId) || !MenuWorldPresentation.nearby(session.mount.surface(),player));
            if (!active(session) || session.hostPaused) return;
        }
        session.totalTicks++;
        if (session.windowMove != null) sampleWindowMove(session,player);
        String pressedId = session.pressFeedback.elementId();
        if (session.pressFeedback.advance(session.totalTicks)) {
            session.releasePress(pressedId);
            session.layoutDirty = true;
        }
        if (session.state != FloatingMenuState.OPENING || session.presented) session.age++;
        if (session.state == FloatingMenuState.OPENING && session.presented && session.age >= session.animation.openingTicks()) {
            transition(session, FloatingMenuState.OPENING, FloatingMenuState.ACTIVE, null);
            if (!active(session)) return;
            session.age = 0;
            session.layoutDirty = true;
            // Re-send the complete typed metadata after the client has had time to
            // register every virtual entity. This also commits the exact final
            // opening position instead of leaving it at the last staggered frame.
            refresh(session, player);
        } else if (session.state == FloatingMenuState.CLOSING
                && session.age >= session.animation.closingTicks()) {
            closeImmediately(session.playerId,
                    session.closeReason == null ? FloatingMenuCloseReason.USER : session.closeReason);
            return;
        }
        if (session.workspace != null && session.windowMove == null && !inputBlocked(player)) session.workspace.tick(player, session.totalTicks);
        refreshLiveDefinitions(session, player);
        if (!active(session)) return;
        if (session.mount == null && session.state != FloatingMenuState.CLOSING) {
            if (session.synchronizeViewpoint(player)) session.spaceDirty = true;
            advancePlacement(session, player);
            if (!active(session)) return;
        }
        if (session.obstructed() || session.pendingLayout != null) return;
        animate(session, player);
    }

    private void pauseWorld(Session session, Player player, boolean paused) {
        if (session.hostPaused == paused) return;
        session.hostPaused = paused;
        session.clearPressFeedback();
        if (paused) {
            if (session.id.equals(pointerOwners.get(session.playerId))) {
                pointerOwners.remove(session.playerId); tooltips.clear(session.playerId); scrollCaptures.remove(session.playerId);
            }
            session.inputGate.consume();
        }
        synchronizePlacementVisibility(session,player);
        notifyLifecycle(session.definition,player,new Handle(session.id,session.playerId),
                paused ? session.state : FloatingMenuState.SUSPENDED,
                paused ? FloatingMenuState.SUSPENDED : session.state,null);
    }

    private void updateTooltip(Session session, Player player) {
        updateTooltip(session, player, session.pointedId, false);
    }

    private void updateTooltip(Session session, Player player, String sourceKey, boolean immediate) {
        if (session.state != FloatingMenuState.ACTIVE || session.windowMove != null || session.pendingLayout != null || inputBlocked(player)) {
            tooltips.clear(session.playerId);
            return;
        }
        tooltips.update(player, sourceKey, session.totalTicks, session.spatialScale, session.preferences.typographyFactor(),
                session.preferences.fieldOfView(), session.preferences.theme(), immediate, session::tooltipSurfaces, key -> {
                    Button source = session.button(key);
                    MenuScene.Entry entry = source == null ? null : session.definition.entries().get(key);
                    if (entry == null || !inputVisible(session, source)) return null;
                    var surface = source.surface;
                    var angles = surface.rotation().angles();
                    var range = session.layoutSnapshot.ranges().get(key);
                    if (range != null && source.pointerBehavior == UiPointerBehavior.OPERATE) {
                        var pointer = horizontalFraction(session, player, source);
                        if (pointer.isEmpty()) return null;
                        Component preview = range.range().text(range.range().at(pointer.getAsDouble()));
                        if (entry.tooltip() != null) preview = preview.append(Component.newline()).append(entry.tooltip().text());
                        return new MenuTooltipController.Source(new org.encinet.mik.shared.menu.ui.UiTooltip(preview, 160, 3),
                                MenuSurfaceAttachment.vector(surface.center()), (float) angles.yaw(), (float) angles.pitch(), (float) angles.roll(),
                                surface.scale() / session.spatialScale, surface.size(), true);
                    }
                    var tooltip = MenuTooltipContent.resolve(entry, session.layoutSnapshot.icons().containsKey(key) ? Component.empty() : source.label, text -> session.definition.entries().values().stream()
                            .filter(other -> !other.interactive() && !session.layoutSnapshot.icons().containsKey(other.id()) && MenuTooltipContent.same(text, other.label()))
                            .anyMatch(other -> {
                                Button inline = session.button(other.id());
                                return inline != null && inputVisible(session, inline);
                            }));
                    return tooltip == null ? null : new MenuTooltipController.Source(tooltip,
                            MenuSurfaceAttachment.vector(surface.center()), (float) angles.yaw(), (float) angles.pitch(), (float) angles.roll(),
                            surface.scale() / session.spatialScale, surface.size(), false);
                });
    }

    private void refreshLiveDefinitions(Session session, Player player) {
        if (inputBlocked(player) || session.windowMove != null || session.workspace != null && session.workspace.minimized()) return;
        for (Frame frame : List.copyOf(session.ancestors)) {
            if (!refreshDue(session.totalTicks, frame.definition.refresh())) continue;
            refreshFrameDefinition(session, frame, player);
            if (!active(session)) return;
        }
        FloatingMenuRefresh refresh = session.definition.refresh();
        if (session.state != FloatingMenuState.ACTIVE
                || !refreshDue(session.totalTicks, refresh)) {
            return;
        }
        Object revision = refresh.revision(player);
        if (refresh.revision() != null
                && java.util.Objects.equals(revision, session.refreshRevision)) {
            return;
        }
        session.refreshRevision = revision;
        invokeRefresh(refresh, player, new Handle(session.id, session.playerId));
    }

    /** Revalidates a suspended frame without changing its navigation position. */
    private void refreshFrameDefinition(Session session, Frame frame, Player player) {
        FloatingMenuRefresh refresh = frame.definition.refresh();
        if (!refresh.enabled()) return;
        Object revision = refresh.revision(player);
        if (refresh.revision() != null
                && java.util.Objects.equals(revision, frame.refreshRevision)) {
            return;
        }
        frame.refreshRevision = revision;
        invokeRefresh(refresh, player, new Handle(frame.id, session.playerId));
    }

    private static boolean refreshDue(long ticks, FloatingMenuRefresh refresh) {
        return refresh.enabled() && ticks % refresh.intervalTicks() == 0;
    }

    private void invokeRefresh(FloatingMenuRefresh refresh, Player player,
                               FloatingMenuHandle handle) {
        try {
            refresh.action().execute(player, handle);
        } catch (RuntimeException exception) {
            plugin.getLogger().log(java.util.logging.Level.WARNING,
                    "Floating menu live refresh failed for " + player.getName(), exception);
        }
    }

    private void acceptInput(Target target, FloatingMenuInteraction interaction) {
        Session session = lookup(target.playerId,target.sessionId);
        if (session == null || session.obstructed() || session.state != FloatingMenuState.ACTIVE) return;
        Button selected = session.button(target.elementId);
        if (selected == null) return;
        if (!session.inputGate.accept(target.elementId, interaction)) return;
        activate(target, interaction);
    }

    private void activate(Target target, FloatingMenuInteraction interaction) {
        Session session = lookup(target.playerId,target.sessionId);
        Player player = Bukkit.getPlayer(target.playerId);
        if (session == null || player == null || session.obstructed() || session.state != FloatingMenuState.ACTIVE) return;
        if (session.windowMove != null) {
            if (!interaction.scroll()) moveClick(session,player,interaction == FloatingMenuInteraction.PRIMARY);
            return;
        }
        if (session.pendingLayout != null) return;
        if (inputBlocked(player) || !session.inputGate.permits() || inputOwner(player) != session) return;
        if (session.layoutSnapshot.popover() != null) {
            var activation = session.popoverInput().activation(target.elementId,
                    session.popoverHit(player.getEyeLocation()).isPresent(), interaction.scroll());
            if (activation == MenuPopoverInput.Activation.CONSUME) { session.inputGate.consume(); return; }
            if (activation == MenuPopoverInput.Activation.DISMISS) {
                dismissPopover(session, player); session.inputGate.consume(); return;
            }
        }
        if (session.workspace != null && MenuPopover.owns(target.elementId)) {
            UUID owner = session.popoverOwner == null ? session.id : session.popoverOwner;
            if (!session.workspace.allowed(owner) || !owner.equals(session.workspace.focused())) {
                session.inputGate.consume(); return;
            }
        }
        if (session.workspace != null && !MenuPopover.owns(target.elementId)) {
            UUID owner = target.elementId == null ? pointedWindow(session,player.getEyeLocation()) : session.workspace.ownerOf(target.elementId);
            if (!owner.equals(pointedWindow(session, player.getEyeLocation())) || !session.workspace.allowed(owner)) {
                session.inputGate.consume(); return;
            }
            if (!interaction.scroll()) session.workspace.activate(owner);
            if (!active(session) || session.pendingLayout != null
                    || target.elementId != null && !session.definition.entries().containsKey(target.elementId)) return;
        }
        activateElement(session, player, target, interaction);
    }

    private void activateElement(Session session, Player player, Target target, FloatingMenuInteraction interaction) {
        MenuScene.Entry selectedEntry = target.elementId == null
                ? null : session.definition.entries().get(target.elementId);
        Button selected = session.button(target.elementId);
        if (selected != null && !inputVisible(session, selected)) return;
        if (selectedEntry != null && !selectedEntry.enabled() && !interaction.scroll()) {
            updateTooltip(session, player, target.elementId, true);
            return;
        }
        FloatingMenuAction directAction = actionFor(session, target.elementId, interaction);
        if (directAction == null) {
            return;
        }
        session.selectPress(selected != null && selected.pointerBehavior == UiPointerBehavior.OPERATE ? target.elementId : null);
        session.layoutDirty = true;
        sounds.play(player,0.55F,session.feedback.pitch(interaction));
        if (selected != null && selected.pointerBehavior == UiPointerBehavior.OPERATE) {
            updateButton(session, player, selected, FloatingMenuElementState.PRESSED, selected.revealProgress);
        }
        try {
            session.inputGate.dispatch(() -> directAction.execute(player, actionHandle(session, target.elementId), interaction));
        } catch (RuntimeException exception) {
            plugin.getLogger().log(java.util.logging.Level.SEVERE,
                    "Floating menu action failed for player " + player.getName()
                            + " at element " + target.elementId, exception);
            player.sendActionBar(languageService.text(player,Message.MENU_WINDOW_FAILED,NamedTextColor.YELLOW));
        }
        // A handler opening another menu replaces this session. Otherwise redraw
        // mutable toggles while retaining the same view and lifecycle.
        if (active(session)
                && session.state == FloatingMenuState.ACTIVE) {
            refresh(session, player);
        }
    }

    private FloatingMenuAction actionFor(Session session, String elementId,
                                         FloatingMenuInteraction interaction) {
        FloatingMenuAction direct = elementId == null ? null
                : Optional.ofNullable(session.actions.get(elementId))
                .map(actions -> actions.get(interaction)).orElse(null);
        var entry = elementId == null ? null : session.definition.entries().get(elementId);
        if (interaction.scroll() && entry != null && !entry.enabled()) direct = null;
        if (session.layoutSnapshot.popover() != null && interaction.scroll()) {
            Player player = Bukkit.getPlayer(session.playerId);
            boolean inside = player != null && session.popoverHit(player.getEyeLocation()).isPresent();
            return switch (session.popoverInput().scrollScope(elementId,inside)) {
                case BLOCKED -> null;
                case POPOVER -> layerAction(session, elementId, interaction, MenuPopover.owns(elementId) ? direct : null, true);
                case PARENT -> layerAction(session, elementId, interaction, direct, false);
            };
        }
        if (direct != null) return direct;
        if (session.definition.popover() != null) {
            if (MenuPopover.owns(elementId)) return layerAction(session, elementId, interaction, null, true);
            if (session.definition.popover().modal() || elementId == null) return null;
        }
        return layerAction(session, elementId, interaction, null, false);
    }

    private FloatingMenuAction layerAction(Session session, String elementId, FloatingMenuInteraction interaction,
                                           FloatingMenuAction direct, boolean popover) {
        if (direct != null) return direct;
        var layer = popover ? session.layoutSnapshot.popover().content() : session.layoutSnapshot;
        Player player = Bukkit.getPlayer(session.playerId);
        UUID owner = session.workspace == null ? session.id : elementId == null && player != null
                ? pointedWindow(session,player.getEyeLocation()) : session.workspace.ownerOf(elementId);
        MenuScene local = session.workspace == null ? null : session.workspace.scene(owner);
        var fallback = popover ? layer.definition().triggers().get(interaction)
                : (local == null ? session.authored : local).triggers().get(interaction);
        if (!interaction.scroll()) return fallback;
        if (player == null) return null;
        Location eye = player.getEyeLocation();
        var regions = popover || session.workspace == null ? layer.pagination() : layer.pagination().stream()
                .filter(region -> session.workspace.ownerOf(region.binding().path()).equals(owner)).toList();
        var paging = MenuPaginationInput.action(regions, elementId, popover ? MenuPopover.scoped("") : "", interaction, region -> {
            var pose = popover ? session.popoverPose(region.pose()) : region.pose();
            double scale = session.spatialScale * pose.scale();
            var angles = session.orientation.compose(pose.rotation()).angles();
            return FloatingMenuSurfaceGeometry.intersect(eye.toVector(), eye.getDirection(), session.position(pose).toVector(),
                            (float) angles.yaw(), (float) angles.pitch(), (float) angles.roll(),
                            region.size().width() * scale, region.size().height() * scale, 0)
                    .filter(hit -> FloatingMenuWorldOcclusion.clearToSurface(eye, hit.distance()));
        });
        return paging == null ? fallback : paging;
    }

    private void disposePopoverPanel(Session session) {
        var previous = session.popoverPanel;
        session.popoverPanel = null;
        if (previous == null) return;
        try { previous.close(); }
        catch (RuntimeException error) {
            plugin.getLogger().log(java.util.logging.Level.WARNING, "Popover content cleanup failed for " + session.playerId, error);
        }
    }

    private boolean dismissPopover(Session session, Player player) {
        var popover = session.requestedPopover();
        if (popover == null) return false;
        disposePopoverPanel(session);
        tooltips.clear(session.playerId);
        try {
            session.inputGate.dispatch(() -> popover.dismissed().execute(player,
                    session.workspace != null && session.popoverOwner != null && session.workspace.contains(session.popoverOwner)
                            ? session.workspace.handle(session.popoverOwner) : new Handle(session.id, session.playerId)));
        } catch (RuntimeException error) {
            plugin.getLogger().log(java.util.logging.Level.SEVERE, "Menu popover dismissal failed for " + player.getName(), error);
            closeIfCurrent(session, FloatingMenuCloseReason.ERROR);
            return true;
        }
        if (active(session) && session.requestedPopover() == popover)
            update(session, player, session.requestedScene().toBuilder().popover(null).build());
        return true;
    }

    private boolean routePointerClick(Player player, boolean primary) {
        if (routeWindowMove(player,primary)) return true;
        Session session = inputOwner(player);
        if (session == null || session.obstructed() || session.state != FloatingMenuState.ACTIVE || inputBlocked(player)) return false;
        if (session.pendingLayout != null) return protectsWorldBehindMenu(player);
        if (tooltips.consumeClick(player, primary)) { session.inputGate.consume(); return true; }
        String picked = pickPointerTarget(session, player);
        if (picked == null && session.definition.popover() == null) {
            if (session.workspace != null && !session.workspace.empty()) {
                session.workspace.activate(pointedWindow(session,player.getEyeLocation()));
                session.inputGate.consume(); return true;
            }
            if (session.mount == null) return false;
            session.inputGate.consume(); return true;
        }
        if (!session.inputGate.permits()) return true;
        if (picked != null) acceptInput(new Target(player.getUniqueId(), session.id, picked), primary ? FloatingMenuInteraction.PRIMARY : FloatingMenuInteraction.SECONDARY);
        else {
            if (session.popoverInput().activation(null, session.popoverHit(player.getEyeLocation()).isPresent(), false)
                    == MenuPopoverInput.Activation.DISMISS) dismissPopover(session, player);
            session.inputGate.consume();
        }
        return true;
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onWorldClick(PlayerInteractEvent event) {
        if (event.getAction() == org.bukkit.event.block.Action.PHYSICAL) return;
        if (event.getHand() != EquipmentSlot.HAND) {
            if (protectsWorldBehindMenu(event.getPlayer())) event.setCancelled(true);
            return;
        }
        if (routeWindowMove(event.getPlayer(),event.getAction().isLeftClick())) {
            event.setCancelled(true);
            return;
        }
        // DENY can come from region protection. Still shield the backing block, but never invoke an action.
        if (event.getClickedBlock() != null && event.useInteractedBlock() == org.bukkit.event.Event.Result.DENY
                || event.useItemInHand() == org.bukkit.event.Event.Result.DENY) {
            if (protectsWorldBehindMenu(event.getPlayer())) event.setCancelled(true);
            return;
        }
        if (routePointerClick(event.getPlayer(), event.getAction().isLeftClick())
                || protectsWorldBehindMenu(event.getPlayer())) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onPopoverEntityClick(PlayerInteractEntityEvent event) {
        if (event.getHand() == EquipmentSlot.HAND && routeWindowMove(event.getPlayer(),false)) {
            event.setCancelled(true);
            return;
        }
        if (!event.isCancelled() && event.getHand() == EquipmentSlot.HAND && routePointerClick(event.getPlayer(), false)) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onPopoverEntityAttack(EntityDamageByEntityEvent event) {
        if (event.getDamager() instanceof Player player && routeWindowMove(player,true)) {
            event.setCancelled(true);
            return;
        }
        if (!event.isCancelled() && event.getDamager() instanceof Player player && routePointerClick(player, true)) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onUseUnknownEntity(PlayerUseUnknownEntityEvent event) {
        if (!event.isAttack() && event.getHand() != EquipmentSlot.HAND) return;
        Player player = event.getPlayer();
        if (routeWindowMove(player,event.isAttack())) return;
        Session session = inputOwner(player);
        if (session == null || session.obstructed() || session.state != FloatingMenuState.ACTIVE || inputBlocked(player)
                || !session.inputGate.permits()) return;
        if (tooltips.consumeClick(player, event.isAttack())) {
            session.inputGate.consume();
            return;
        }
        Target catcher = targets.get(event.getEntityId());
        if ((catcher == null || !catcher.playerId.equals(player.getUniqueId()) || !catcher.sessionId.equals(session.id))
                && !tooltips.ownsEntity(player.getUniqueId(), event.getEntityId())) return;
        String picked = pickPointerTarget(session, player);
        if (picked == null) { routePointerClick(player, event.isAttack()); return; }
        acceptInput(new Target(player.getUniqueId(), session.id, picked), event.isAttack()
                ? FloatingMenuInteraction.PRIMARY : FloatingMenuInteraction.SECONDARY);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onHeldItemChange(PlayerItemHeldEvent event) {
        if (inputBlocked(event.getPlayer())) return;
        UUID playerId = event.getPlayer().getUniqueId();
        if (!scrollCaptures.contains(playerId)) return;
        Session session = inputOwner(event.getPlayer());
        if (session != null && session.windowMove != null) { event.setCancelled(true); return; }
        int clockwise = Math.floorMod(event.getNewSlot() - event.getPreviousSlot(), 9);
        if (clockwise != 1 && clockwise != 8) return;
        FloatingMenuInteraction interaction = clockwise == 1
                ? FloatingMenuInteraction.SCROLL_DOWN : FloatingMenuInteraction.SCROLL_UP;
        if (session == null || session.obstructed() || session.state != FloatingMenuState.ACTIVE) return;
        if (tooltips.occludes(event.getPlayer()) || !session.inputGate.permits()) {
            event.setCancelled(true);
            return;
        }
        String picked = pickPointerTarget(session,event.getPlayer());
        if (actionFor(session, picked, interaction) == null) {
            if (session.definition.popover() != null && (session.definition.popover().modal()
                    || session.popoverHit(event.getPlayer().getEyeLocation()).isPresent())) event.setCancelled(true);
            return;
        }
        event.setCancelled(true);
        activate(new Target(playerId, session.id, picked), interaction);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onBlockDamage(BlockDamageEvent event) {
        if (protectsWorldBehindMenu(event.getPlayer())) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onBlockBreak(BlockBreakEvent event) {
        if (protectsWorldBehindMenu(event.getPlayer())) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onBlockPlace(BlockPlaceEvent event) {
        if (protectsWorldBehindMenu(event.getPlayer())) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onSpaceBlockPlace(BlockPlaceEvent event) {
        invalidateSpace(event.getBlockPlaced().getLocation());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onSpaceBlockBreak(BlockBreakEvent event) {
        invalidateSpace(event.getBlock().getLocation());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onSpacePistonExtend(BlockPistonExtendEvent event) {
        invalidateSpace(event.getBlock().getLocation());
        event.getBlocks().forEach(block -> invalidateSpace(block.getLocation()));
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onSpacePistonRetract(BlockPistonRetractEvent event) {
        invalidateSpace(event.getBlock().getLocation());
        event.getBlocks().forEach(block -> invalidateSpace(block.getLocation()));
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onSpaceBlockExplode(BlockExplodeEvent event) {
        event.blockList().forEach(block -> invalidateSpace(block.getLocation()));
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onSpaceEntityExplode(EntityExplodeEvent event) {
        event.blockList().forEach(block -> invalidateSpace(block.getLocation()));
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onSpaceEntityChangeBlock(EntityChangeBlockEvent event) {
        invalidateSpace(event.getBlock().getLocation());
    }

    private void invalidateSpace(Location changed) {
        spaceRefits.invalidate(changed);
        for (Session session : allSessions()) {
            if (session.mount == null) session.invalidateSpace(changed);
        }
    }

    private boolean protectsWorldBehindMenu(Player player) {
        var foreground = sessions.get(player.getUniqueId());
        if (foreground != null && (foreground.windowMove != null || foreground.presented && !foreground.inputGate.permits())
                && !inputBlocked(player)) return true;
        Session session = inputOwner(player);
        if (session == null || session.obstructed() || session.state == FloatingMenuState.CLOSED
                || session.state == FloatingMenuState.SUSPENDED) {
            return false;
        }
        if (session.mount != null || session.definition.popover() != null || tooltips.occludes(player) || !session.inputGate.permits()) return true;
        if (session.definition.spatialFrame().viewerCentered()) {
            Location eye = player.getEyeLocation();
            if (session.buttons.stream().anyMatch(button -> surfaceHit(session, eye, button).isPresent())) return true;
            return session.layoutSnapshot.bounds().surfaces().stream().anyMatch(surface -> {
                var hit = FloatingMenuSurfaceGeometry.intersect(eye.toVector(), eye.getDirection(),
                        session.position(surface.pose()).toVector(), session.presentationYaw + (float) surface.pose().yawDegrees(),
                        (float) surface.pose().pitchDegrees(), (float) surface.pose().rollDegrees(),
                        surface.size().width() * session.spatialScale * surface.pose().scale(),
                        surface.size().height() * session.spatialScale * surface.pose().scale(), HOVER_SURFACE_MARGIN * session.spatialScale * surface.pose().scale());
                return hit.isPresent() && FloatingMenuWorldOcclusion.clearToSurface(eye, hit.get().distance());
            });
        }
        return WORLD_INTERACTION_GUARD.contains(player.getEyeLocation(), session.origin,
                session.interactionFraming);
    }

    private void spawn(Session session) {
        Player player = Bukkit.getPlayer(session.playerId);
        if (player == null || session.obstructed()) return;
        if (!session.presented && session.state == FloatingMenuState.OPENING && session.animation.openingTicks() > 0) {
            session.reveal.snap(0, session.totalTicks);
            session.reveal.to(1, session.totalTicks, session.animation.openingTicks(), session.animation.openingEasing());
        }
        session.presented = true;
        session.visualsSpawned = true;
        // Axiom must receive the UUIDs before the entities are spawned, otherwise
        // its editor can briefly create a white gizmo for the first rendered frame.
        axiomGizmos.synchronize(player, session.id, session.virtualEntityUuids());
        if (session.definition.titleVisible()) {
            virtualEntities.spawn(player, session.titleId, session.titleUuid,
                    VirtualMenuEntityRenderer.Kind.TEXT, session.headerPosition(), 0);
            session.titleSpawned = true;
            updateTitle(session, player, session.titleId, session.definition.title());
        }
        reconcileElements(session, player);
        animate(session, player);
    }

    private void reconcileElements(Session session, Player player) {
        session.publishedPopoverOccluded = session.popoverOccluded;
        for (Decoration decoration : session.decorations) {
            boolean visible = session.layerVisible(decoration.definition.id());
            if (visible && !decoration.spawned) spawnDecoration(session, player, decoration);
            if (!visible && decoration.spawned) {
                virtualEntities.destroy(player, decoration.entityId);
                decoration.spawned = false;
            }
        }
        for (Button button : session.buttons) {
            if (!session.layerVisible(button.id)) destroyButton(player, button);
            else if (button.spawned) synchronizeButtonParts(session, player, button);
            else spawnButton(session, player, button);
        }
    }

    private void spawnButton(Session session, Player player, Button button) {
        button.spawned = true;
        if (MenuPopover.owns(button.id)) button.initializeLayout(session.layoutPose(button), session.totalTicks);
        Location center = session.position(button);
        var angles = session.orientation.compose(button.currentPose().rotation()).angles();
        float yaw = (float) angles.yaw();
        float pitch = (float) angles.pitch();
        Vector panelUp = FloatingMenuSurfaceGeometry.panelUp(yaw, pitch, (float) angles.roll());
        Vector panelNormal = FloatingMenuSurfaceGeometry.facing(yaw, pitch);
        FloatingMenuNodeGeometry.Placement placement = FloatingMenuNodeGeometry.placement(
                button.style, button.measurement.captionHeight(), nodeScale(session, button), 0, button.modelSize);
        double anchorDown = FloatingMenuNodeGeometry.textAnchorDown(button.measurement.text().renderedHeight(),
                nodeScale(session, button) * typography(session, button));
        Location textAt = center.clone().add(panelUp.clone().multiply(placement.textUp() - anchorDown))
                .add(panelNormal.clone().multiply(placement.textForward()));
        virtualEntities.track(player,button.textId);
        virtualEntities.spawn(player, button.textId, button.textUuid,
                VirtualMenuEntityRenderer.Kind.TEXT, textAt, 0, 0);
        FloatingMenuElementState initialState = MenuNodeFeedback.state(button.pointerBehavior,button.enabled,button.selected,false,false);
        if (!button.textOnly) {
            virtualEntities.track(player,button.visualId);
            virtualEntities.spawn(player, button.visualId, button.visualUuid,
                    button.block ? VirtualMenuEntityRenderer.Kind.BLOCK
                            : VirtualMenuEntityRenderer.Kind.ITEM,
                    center.clone().add(panelUp.clone().multiply(placement.visualUp()))
                            .add(panelNormal.clone().multiply(placement.visualForward())), 0, 0);
        }
        synchronizeButtonParts(session, player, button);
        updateButton(session, player, button, initialState, button.revealProgress);
    }

    private void synchronizeButtonParts(Session session, Player player, Button button) {
        if (button.controlSurface != button.surfaceSpawned) {
            if (button.controlSurface) {
                virtualEntities.track(player,button.surfaceId);
                virtualEntities.spawn(player,button.surfaceId,button.surfaceUuid,VirtualMenuEntityRenderer.Kind.TEXT,
                        session.position(button),0,0);
                button.metadata.invalidate();
            } else virtualEntities.destroy(player,button.surfaceId);
            button.surfaceSpawned = button.controlSurface;
        }
        if (button.pointerBehavior == UiPointerBehavior.OPERATE && button.interactionProxy == null) {
            var proxy = interactionProxy(player,session,button);
            button.hitboxId = allocateEntityId(player);
            virtualEntities.spawn(player, button.hitboxId, button.hitboxUuid,
                    VirtualMenuEntityRenderer.Kind.INTERACTION,
                    proxyLocation(player,proxy), session.presentationYaw, 0);
            virtualEntities.interaction(player, button.hitboxId,
                    (float) proxy.width(), (float) proxy.height());
            button.interactionProxy = proxy;
            targets.put(button.hitboxId, new Target(session.playerId, session.id, button.id));
        } else if (button.pointerBehavior != UiPointerBehavior.OPERATE && button.interactionProxy != null) {
            targets.remove(button.hitboxId);
            virtualEntities.destroy(player,button.hitboxId);
            button.interactionProxy = null;
        }
    }

    private static Location proxyLocation(Player player, MenuInteractionProxy.Bounds proxy) {
        return new Location(player.getWorld(),proxy.base().right(),proxy.base().up(),proxy.base().forward());
    }

    private static MenuInteractionProxy.Bounds interactionProxy(Player player, Session session, Button button) {
        var surface = button.surface == null ? session.nodeSurface(button) : button.surface;
        return MenuInteractionProxy.project(MenuSurfaceAttachment.point(player.getEyeLocation().toVector()),
                surface.center(),interactionSize(button,session));
    }

    private void updateInteractionProxy(Session session, Player player, Button button) {
        var next = interactionProxy(player,session,button);
        var previous = button.interactionProxy;
        if (next.equals(previous)) return;
        if (previous == null || next.width() != previous.width() || next.height() != previous.height())
            virtualEntities.interaction(player,button.hitboxId,(float) next.width(),(float) next.height());
        if (previous == null || !next.base().equals(previous.base()))
            teleport(player,button.hitboxId,proxyLocation(player,next),0,0);
        button.interactionProxy = next;
    }

    private void renderPopoverCatcher(Session session, Player player) {
        var geometry = session.layoutSnapshot.popover();
        var placement = session.popoverAttachment.placement();
        if (geometry == null || placement == null || session.popoverOccluded) {
            if (session.popoverCatcher != null) {
                virtualEntities.destroy(player, session.popoverHitboxId);
                targets.remove(session.popoverHitboxId);
                session.popoverCatcher = null;
            }
            return;
        }
        var angles = placement.rotation().angles();
        double scale = session.spatialScale * session.popoverAttachment.readingScale();
        var size = geometry.size();
        var bounds = FloatingMenuSurfaceGeometry.catcher((float) angles.yaw(), (float) angles.pitch(), (float) angles.roll(),
                size.width() * scale, size.height() * scale);
        var catcher = MenuInteractionProxy.project(MenuSurfaceAttachment.point(player.getEyeLocation().toVector()),placement.center(),bounds);
        if (catcher.equals(session.popoverCatcher)) return;
        Location at = proxyLocation(player,catcher);
        if (session.popoverCatcher == null) {
            virtualEntities.spawn(player, session.popoverHitboxId, session.popoverHitboxUuid, VirtualMenuEntityRenderer.Kind.INTERACTION, at, 0);
            targets.put(session.popoverHitboxId, new Target(session.playerId, session.id, null));
        } else virtualEntities.teleport(player, session.popoverHitboxId, at, 0, 0);
        virtualEntities.interaction(player, session.popoverHitboxId, (float) catcher.width(), (float) catcher.height());
        session.popoverCatcher = catcher;
    }

    private void spawnDecoration(Session session, Player player, Decoration decoration) {
        decoration.spawned = true;
        decoration.lastSentLocation = null;
        if (MenuPopover.owns(decoration.definition.id())) {
            var local = decorationPose(decoration.definition, session.layoutSnapshot, session.fieldOfView());
            decoration.initializeLayout(session.popoverPose(local), session.totalTicks);
        }
        if (!decoration.definition.worldAnchored() && !(decoration.definition.content() instanceof FloatingMenuDecoration.Image))
            virtualEntities.track(player,decoration.entityId);
        FloatingMenuDecoration.Content content = decoration.definition.content();
        VirtualMenuEntityRenderer.Kind kind = decorationKind(content);
        Location spawnAt = decoration.definition.worldAnchored() && !(content instanceof FloatingMenuDecoration.BlockOutline)
                ? session.position(decoration).subtract(0.0, 0.18, 0.0)
                : session.position(decoration);
        float spawnYaw = decoration.definition.placement() instanceof FloatingMenuPlacement.World world
                ? (float) world.yawDegrees() : 0;
        float spawnPitch = decoration.definition.placement() instanceof FloatingMenuPlacement.World world
                ? (float) world.pitchDegrees() : 0;
        virtualEntities.spawn(player, decoration.entityId, decoration.uuid, kind,
                spawnAt, spawnYaw, spawnPitch);
        decoration.visualRotation = decoration.definition.worldAnchored() ? UiRotation.IDENTITY : session.orientation.compose(decoration.renderedPose.rotation());
        if (decoration.definition.worldAnchored() && content instanceof FloatingMenuDecoration.Text)
            maskWorldText(decoration,spawnAt,spawnYaw,spawnPitch,worldOverlayMask(session,player));
        updateDecoration(session, player, decoration);
    }

    private void updateDecoration(Session session, Player player, Decoration decoration) {
        var context = decorationContext(session, decoration);
        decoration.metadata.publish(context, () -> {
            double coordinateScale = context.coordinateScale();
            double typographyScale = context.typographyScale();
            switch (decoration.definition.content()) {
                case FloatingMenuDecoration.IconPart part -> {
                    if (decoration.iconPaint == null) decoration.iconPaint = MenuIconRenderer.paint(part, 0, true, true, context.theme());
                    MenuIconRenderer.render(virtualEntities, player, decoration.entityId, decoration.iconPaint,
                            coordinateScale, decoration.lastReveal < 0 ? 1 : decoration.lastReveal, context.rotation());
                }
                case FloatingMenuDecoration.RangePart part -> {
                    if (decoration.rangePaint == null) decoration.rangePaint = MenuRangeRenderer.paint(part, false, OptionalDouble.empty(), context.theme());
                    MenuRangeRenderer.render(virtualEntities, player, decoration.entityId, decoration.rangePaint,
                            coordinateScale, decoration.lastReveal < 0 ? 1 : decoration.lastReveal, context.rotation());
                }
                case FloatingMenuDecoration.Image image -> images.fallback(player, decoration.entityId, image,
                        coordinateScale, typographyScale, context.rotation());
                case FloatingMenuDecoration.Surface surface -> {
                    virtualEntities.surface(player, decoration.entityId, surface.background(),
                            (float) (surface.width() * coordinateScale), (float) (surface.height() * coordinateScale),
                            decoration.lastReveal < 0 ? 1 : decoration.lastReveal, context.rotation());
                }
                case FloatingMenuDecoration.Text text -> virtualEntities.text(
                        player, decoration.entityId, decoration.interfaceOccluded ? Component.empty() : text.text(),
                        decoration.interfaceOccluded ? 0 : text.backgroundColor().argb(context.theme()),
                        text.displayWidth(), text.displayHeight(),
                        Math.max(80, Math.round(text.displayWidth() * 64.0F)),
                        (float) (text.scale() * coordinateScale * typographyScale),
                        text.alignment(), text.seeThrough(), 1, 1, context.rotation(),text.billboard());
                case FloatingMenuDecoration.Visual visual -> virtualEntities.visual(
                        player, decoration.entityId, visual.item(), visual.block(),
                        (float) (visual.scale() * coordinateScale), context.rotation());
                case FloatingMenuDecoration.BlockVolume volume -> virtualEntities.volume(
                        player, decoration.entityId, volume.block(),
                        (float) (volume.width() * coordinateScale),
                        (float) (volume.height() * coordinateScale),
                        (float) (volume.depth() * coordinateScale), context.rotation());
                case FloatingMenuDecoration.BlockOutline outline -> virtualEntities.volume(player,decoration.entityId,
                        outline.material().createBlockData(),outline.size(),outline.size(),outline.size(),context.rotation(),
                        outline.color());
            }
        });
    }

    private static MenuMetadataState.Context decorationContext(Session session, Decoration decoration) {
        return MenuMetadataState.Context.decoration(decoration.definition, decoration.renderedPose, decoration.visualRotation,
                session.spatialScale, session.preferences.typographyFactor(), session.preferences.theme());
    }

    private static VirtualMenuEntityRenderer.Kind decorationKind(
            FloatingMenuDecoration.Content content) {
        return switch (content) {
            case FloatingMenuDecoration.Text _ -> VirtualMenuEntityRenderer.Kind.TEXT;
            case FloatingMenuDecoration.Surface _ -> VirtualMenuEntityRenderer.Kind.TEXT;
            case FloatingMenuDecoration.Image _ -> VirtualMenuEntityRenderer.Kind.TEXT;
            case FloatingMenuDecoration.RangePart _ -> VirtualMenuEntityRenderer.Kind.TEXT;
            case FloatingMenuDecoration.IconPart _ -> VirtualMenuEntityRenderer.Kind.TEXT;
            case FloatingMenuDecoration.Visual visual -> visual.block()
                    ? VirtualMenuEntityRenderer.Kind.BLOCK : VirtualMenuEntityRenderer.Kind.ITEM;
            case FloatingMenuDecoration.BlockVolume _ -> VirtualMenuEntityRenderer.Kind.BLOCK;
            case FloatingMenuDecoration.BlockOutline _ -> VirtualMenuEntityRenderer.Kind.BLOCK;
        };
    }

    private static FloatingMenuPose decorationPose(FloatingMenuDecoration decoration, SceneGeometry geometry,
                                                   FloatingMenuFieldOfView fov) {
        if (!(decoration.placement() instanceof FloatingMenuPlacement.Local local)) return null;
        return geometry.generatedDecorations().containsKey(decoration.id()) ? local.pose()
                : FloatingMenuViewProjection.pose(geometry.definition().spatialFrame(), fov, geometry.layoutScale(), local.pose());
    }

    private void destroyButton(Player player, Button button) {
        if (!button.spawned) return;
        var ids = new ArrayList<Integer>(4);
        removeButtonEntities(button, ids);
        virtualEntities.destroy(player, ids.stream().mapToInt(Integer::intValue).toArray());
    }

    private void removeButtonEntities(Button button, List<Integer> ids) {
        if (!button.spawned) return;
        button.collectDisplays(ids);
        if (button.interactionProxy != null) {
            targets.remove(button.hitboxId);
            ids.add(button.hitboxId);
            button.interactionProxy = null;
        }
        button.spawned = false;
        button.surfaceSpawned = false;
        button.surface = null;
    }

    private void destroySnapshots(Player player, List<MenuVisualSnapshot> parts) {
        if (player != null && player.isOnline()) virtualEntities.destroy(player,parts.stream().mapToInt(MenuVisualSnapshot::entityId).toArray());
    }

    private void retireButton(Session session, Player player, Button button, int liveEntities) {
        if (!button.spawned) return;
        if (button.interactionProxy != null) {
            targets.remove(button.hitboxId);
            virtualEntities.destroy(player,button.hitboxId);
        }
        var ids = new ArrayList<Integer>(3);
        button.collectDisplays(ids);
        int[] displays = ids.stream().mapToInt(Integer::intValue).toArray();
        var parts = virtualEntities.detach(player,displays);
        var surface = button.surface;
        if (surface != null) surface = new MenuSurfaceAttachment.Surface(surface.center(),surface.rotation(),surface.size(),surface.scale(),
                FloatingMenuNodeGeometry.surfaceDepth(button.style, button.modelSize));
        if (session.preferences.reducedMotion() || !session.visualsSpawned || session.state != FloatingMenuState.ACTIVE
                || !session.exits.retain(parts,surface,session.totalTicks,session.animation.closingTicks(),liveEntities)) {
            virtualEntities.destroy(player,displays);
        }
    }

    private void retireDecoration(Session session, Player player, Decoration decoration, int liveEntities) {
        if (!decoration.spawned) return;
        var parts = virtualEntities.detach(player,decoration.entityId);
        var pose = FloatingMenuPose.transformed(decoration.renderedPose.point(),session.orientation.inverse().compose(decoration.visualRotation),decoration.renderedPose.scale());
        var local = decoration.definition.worldAnchored() ? null : FloatingMenuAnchorResolver.decorationSurface(
                decoration.definition,pose,session.preferences.typographyFactor());
        var bounds = local == null ? null : session.worldSurface(local);
        String source = switch (decoration.definition.content()) {
            case FloatingMenuDecoration.RangePart part -> part.source();
            case FloatingMenuDecoration.IconPart part -> part.source();
            default -> null;
        };
        if (source != null) {
            var button = session.button(MenuPopover.owns(decoration.definition.id()) ? MenuPopover.scoped(source) : source);
            bounds = button == null ? null : button.surface;
        }
        if (session.preferences.reducedMotion() || !session.visualsSpawned || session.state != FloatingMenuState.ACTIVE
                || !session.exits.retain(parts,bounds,session.totalTicks,session.animation.closingTicks(),liveEntities))
            virtualEntities.destroy(player,decoration.entityId);
    }

    private void renderExits(Session session, Player player) {
        if (session.exits.size() == 0) return;
        int before = session.exits.size();
        var eye = player.getEyeLocation();
        var evidence = session.freshGeometry();
        session.exits.advance(session.totalTicks,session.layoutSnapshot.entityCount() + reservedEntities(session),session.preferences.reducedMotion(),surface -> {
            if (evidence == null) return false;
            var center = MenuSurfaceAttachment.vector(surface.center()).subtract(eye.toVector());
            var right = surface.rotation().apply(new UiVector3(1,0,0));
            var up = surface.rotation().apply(new UiVector3(0,1,0));
            return evidence.clear(eye, MenuOcclusionGeometry.surfaceBounds(center, MenuSurfaceAttachment.vector(right), MenuSurfaceAttachment.vector(up),
                    surface.size().width() * surface.scale() / 2,surface.size().height() * surface.scale() / 2,
                    Math.max(.01,surface.depth() / 2) * surface.scale()));
        },parts -> destroySnapshots(player,parts),(part,remaining) -> part.paint().render(virtualEntities,player,part.entityId(),remaining));
        if (session.exits.size() != before) axiomGizmos.synchronize(player,session.id,session.virtualEntityUuids());
    }

    private static void seedSharedElements(Session session, Map<UiKey,MenuSharedElements.Source> sources) {
        if (sources.isEmpty() || session.obstructed() || session.preferences.reducedMotion() || session.definition.loading()) return;
        int paired = 0;
        for (var target : MenuSharedElements.targets(session.layoutSnapshot).entrySet().stream()
                .sorted(java.util.Comparator.comparing(entry -> entry.getKey().value())).toList()) {
            var source = sources.get(target.getKey());
            var button = session.button(target.getValue());
            if (source == null || button == null || source.style() != button.style || paired >= 8) continue;
            var size = session.layoutSnapshot.sizes().get(button.id);
            if (size.width() <= 0 || size.height() <= 0) continue;
            button.sharedTransition = true;
            button.initializeLayout(MenuSharedElements.local(source,MenuSurfaceAttachment.point(session.origin.toVector()),
                    session.presentationYaw,session.spatialScale,size),session.totalTicks);
            button.appearProgress = 1;
            button.appear.snap(1,session.totalTicks);
            paired++;
        }
        session.layoutMotion.clear();
        session.prepareLayout();
    }

    private record WindowMove(UUID owner, UUID page, String path, SceneGeometry base,
                              UiTransform original, UiVector3 layer, UiTransform frame, double scale, MenuWindowDrag drag) { }

    private static UiTransform viewFrame(Player player) {
        var eye = player.getEyeLocation();
        return new UiTransform(MenuSurfaceAttachment.point(eye.toVector()),UiRotation.degrees(eye.getYaw()+180,-eye.getPitch(),0),1);
    }

    private static UiTransform workspaceFrame(Session session) {
        return new UiTransform(MenuSurfaceAttachment.point(session.origin.toVector()),session.orientation,1);
    }

    private void beginWindowMove(Session session, Player player, UUID owner) {
        if (session.windowMove != null) {
            boolean same = session.windowMove.owner().equals(owner);
            endWindowMove(session,player,false,true);
            if (same) return;
        }
        if (session.mount != null || session.occluded || session.pendingLayout != null || session.workspace == null
                || !session.workspace.movable(owner)) return;
        dismissPopover(session,player);
        if (!active(session) || !session.workspace.movable(owner)) return;
        inputs.invalidate(session.playerId);
        tooltips.clear(session.playerId);
        session.workspace.activate(owner);
        if (session.pendingLayout != null) return;
        session.workspace.moving(owner);
        String scope = session.workspace.sourceScope(owner);
        var group = session.layoutSnapshot.frame().groups().stream()
                .filter(value -> MenuWorkspaceSession.segment(value.path(),scope))
                .min(java.util.Comparator.comparingInt(value -> value.path().length())).orElse(null);
        if (group == null) { session.workspace.moving(null); return; }
        // Capture the logical group's frame. Movement must also work for content with no visual plane,
        // and must not adopt the orientation of an arbitrary folded child panel.
        var projection = new ComponentSceneProjector(session.definition,session.layoutSnapshot.frame(),
                session.preferences.fieldOfView(),session.layoutSnapshot.layoutScale());
        var pose = projection.project(group.path(),group.x(),group.y(),group.size());
        var surface = session.worldSurface(new FloatingMenuAnchorResolver.Surface(pose,
                new FloatingMenuSize(group.size().width()*UiSceneContent.WORLD_PER_UI,
                        group.size().height()*UiSceneContent.WORLD_PER_UI)));
        var original = session.workspace.transform(owner);
        var frame = workspaceFrame(session);
        double scale = session.spatialScale;
        session.presentation.retainWindowPlacement(new FloatingMenuAnchorResolver.Anchor(session.origin,session.forward,session.right,
                scale,session.anchorDistance,0),session.anchorView);
        session.windowMove = new WindowMove(owner,session.workspace.page(owner),group.path(),session.layoutSnapshot,original,
                group.transform().translation().subtract(original.translation()), frame, scale,
                new MenuWindowDrag(viewFrame(player),new UiTransform(surface.center(),surface.rotation(),1), frame,scale,group.transform()));
        session.inputGate.consume();
        player.sendActionBar(languageService.text(player,Message.MENU_WINDOW_MOVE_HINT,NamedTextColor.WHITE));
    }

    private void sampleWindowMove(Session session, Player player) {
        var move = session.windowMove;
        if (move == null) return;
        if (!session.workspace.movable(move.owner()) || !move.page().equals(session.workspace.page(move.owner()))
                || inputBlocked(player)) {
            endWindowMove(session,player,true,true); return;
        }
        var selected = preferences(player);
        if (!selected.equals(session.preferences)) {
            endWindowMove(session,player,false,false);
            update(session,player,session.requestedScene());
            return;
        }
        if (session.anchorWork != null || session.pendingLayout != null || session.spaceDirty && session.windowPlacementView == null) return;
        var confirm = session.windowPlacementView;
        var transform = move.drag().sample(confirm == null ? viewFrame(player) : confirm, move.frame(), move.scale());
        var position = new UiTransform(transform.translation().subtract(move.layer()), transform.rotation(), transform.scale());
        if (confirm == null && position.equals(session.blockedWindowPosition) && session.totalTicks < session.nextSpaceCheck) return;
        if (position.equals(session.workspace.transform(move.owner()))) {
            if (confirm != null) endWindowMove(session, player, false, true);
            return;
        }
        var geometry = move.base().reposition(MenuWindowDrag.frame(move.base().frame(),move.path(),transform),
                selected.typographyFactor(),selected.fieldOfView(),selected.theme());
        update(session, player, session.authored, session.mount, geometry, position);
    }

    private void endWindowMove(Session session, Player player, boolean cancel, boolean publish) {
        var move = session.windowMove;
        if (move == null) return;
        session.windowMove = null;
        session.windowPlacementView = null;
        session.blockedWindowPosition = null;
        session.discardPendingLayout();
        if (cancel) session.workspace.transform(move.owner(), move.original(), false);
        session.workspace.moving(null,publish);
        session.inputGate.consume();
    }

    private boolean moveClick(Session session, Player player, boolean primary) {
        if (!session.inputGate.permits()) return true;
        if (!primary) endWindowMove(session, player, true, true);
        else if (session.windowPlacementView == null) {
            session.windowPlacementView = viewFrame(player);
            session.discardPendingLayout();
            session.cancelAnchorWork();
            session.inputGate.consume();
            sampleWindowMove(session, player);
        }
        return true;
    }

    private boolean routeWindowMove(Player player, boolean primary) {
        var session = sessions.get(player.getUniqueId());
        return session != null && session.windowMove != null && moveClick(session,player,primary);
    }

    private void update(Session session, Player player, MenuScene requested) {
        update(session,player,requested,session.mount);
    }

    private void update(Session session, Player player, MenuScene requested, MenuWorldPanels.Mount mounted) {
        update(session,player,requested,mounted,null,null);
    }

    private void update(Session session, Player player, MenuScene requested, MenuWorldPanels.Mount mounted,
                        SceneGeometry projected, UiTransform windowPosition) {
        if (projected == null && session.windowMove != null) endWindowMove(session,player,false,false);
        if (requested == session.definition) requested = session.requestedScene();
        MenuScene authored = requested;
        if (authored.popover() != null && session.popoverPanel == null) session.popoverOwner = session.id;
        if (session.workspace != null && session.popoverOwner != null && !session.workspace.contains(session.popoverOwner)) {
            disposePopoverPanel(session); session.popoverOwner = null;
            authored = authored.toBuilder().popover(null).build();
        }
        if (session.workspace != null && projected == null) {
            requested = session.workspace.compose(authored, windowLabels(player));
            if (requested.popover() != null && session.popoverPanel == null)
                requested = requested.toBuilder().popover(requested.popover().within(session.workspace.sourceScope(session.id))).build();
        }
        if (session.state == FloatingMenuState.CLOSING || session.state == FloatingMenuState.CLOSED) return;
        FloatingMenuPreferences selected = preferences(player);
        boolean free = windowPosition != null || session.workspace != null && session.workspace.hasMovedWindows();
        var prepared = mounted == null ? null : MenuWorldPresentation.prepare(session.presentation,mounted.surface(),requested,
                selected.typographyFactor(),selected.theme(),worldPanels.availableEntities(session));
        SceneGeometry nextLayout = projected != null ? projected : prepared != null ? prepared.geometry()
                : session.presentation.measure(requested, selected, free,
                (content, frame) -> {
                    if (session.popoverPanel == null) return content;
                    var composed = session.popoverPanel.compose(content, frame, session.workspace == null ? null : session.workspace.sourceScope(session.popoverOwner == null ? session.id : session.popoverOwner));
                    if (!session.popoverPanel.active()) session.popoverPanel = null;
                    return composed;
                });
        var definition = nextLayout.definition();
        if (mounted == null) {
            var next = session.presentation.placement(nextLayout, selected, free);
            if (!next.sameTarget(session.placement)) {
                var pending = session.pendingLayout;
                boolean sameTarget = pending != null && next.sameTarget(pending.placement());
                var view = definition.anchorMode() == session.definition.anchorMode() ? null
                        : sameTarget ? pending.update().view() : MenuAnchorView.capture(player, definition);
                if (!sameTarget) {
                    session.cancelAnchorWork();
                    session.spaceDirty = true;
                    session.nextSpaceCheck = 0;
                    session.failedSpaceChecks = 0;
                }
                session.pendingLayout = new PendingLayout(new LayoutUpdate(authored, nextLayout, selected, view, windowPosition), next);
                return;
            }
            session.discardPendingLayout();
        }
        var view = definition.anchorMode() == session.definition.anchorMode() ? null : MenuAnchorView.capture(player, definition);
        publishLayout(session, player, new LayoutUpdate(authored, nextLayout, selected, view, windowPosition), mounted,
                prepared == null ? null : prepared.anchor());
        if (windowPosition != null && session.windowPlacementView != null && active(session)) endWindowMove(session, player, false, true);
    }

    private void publishLayout(Session session, Player player, LayoutUpdate update, MenuWorldPanels.Mount mounted,
                               Optional<FloatingMenuAnchorResolver.Anchor> verified) {
        var nextLayout = update.geometry();
        var selected = update.preferences();
        var authored = update.authored();
        if (update.windowPosition() != null) {
            session.workspace.transform(session.windowMove.owner(), update.windowPosition(), false);
            session.blockedWindowPosition = null;
        }
        if (mounted == null && (verified != null || !session.occluded)) session.presentation.publish(nextLayout, selected);
        if (nextLayout == session.layoutSnapshot) {
            session.mount = mounted;
            commitPreferences(session, selected);
            if (verified != null) session.applyAnchor(verified, session.definition, nextLayout);
            else if (!session.occluded) session.updateInteractionFraming(session.definition, nextLayout);
            synchronizePlacementVisibility(session, player);
            return;
        }
        MenuScene definition = nextLayout.definition();
        boolean rootContentChanged = authored != session.authored;
        session.authored = authored;
        var retiredPopover = definition.popover() == null ? session.popoverPanel : null;
        var beforePopover = session.definition.popover();
        var afterPopover = definition.popover();
        if (beforePopover == null != (afterPopover == null) || beforePopover != null && afterPopover != null
                && (!beforePopover.source().equals(afterPopover.source()) || beforePopover.modal() != afterPopover.modal())) {
            tooltips.clear(session.playerId);
        }
        boolean refreshInput = mounted == null && (session.workspace == null || session.workspace.focused().equals(session.id)
                && rootContentChanged);
        if (session.titleSpawned && !definition.titleVisible()) {
            virtualEntities.destroy(player, session.titleId);
            session.titleSpawned = false;
        }
        String pointedId = session.pointedId;
        FloatingMenuFocusAction previousFocus = pointedId == null
                ? null : session.focusActions.get(pointedId);
        MenuScene.Entry pointedEntry = pointedId == null
                ? null : definition.entries().get(pointedId);
        FloatingMenuFocusAction nextFocus = pointedEntry == null || !pointedEntry.enabled() ? null : pointedEntry.focusAction();
        Map<String, Button> previous = new HashMap<>();
        int liveEntities = nextLayout.entityCount() + reservedEntities(session);
        session.exits.trim(liveEntities,parts -> destroySnapshots(player,parts));
        for (Button button : session.buttons) previous.put(button.id, button);
        List<Button> nextButtons = new ArrayList<>();
        int index = 0;
        for (MenuScene.Entry entry : definition.entries().values()) {
            Button button = previous.remove(entry.id());
            if (button == null || button.style != entry.style() || !button.modelSize.equals(entry.modelSize())) {
                if (button != null) destroyButton(player, button);
                button = new Button(player, entry, index, nextLayout);
                button.appearProgress = session.state == FloatingMenuState.ACTIVE ? 0.0 : 1.0;
                button.appear.snap(button.appearProgress, session.totalTicks);
            } else button.update(entry, nextLayout);
            button.index = index++;
            nextButtons.add(button);
        }
        previous.values().forEach(button -> retireButton(session,player,button,liveEntities));

        Map<String, Decoration> previousDecorations = new HashMap<>();
        for (Decoration decoration : session.decorations) {
            previousDecorations.put(decoration.definition.id(), decoration);
        }
        List<Decoration> nextDecorations = new ArrayList<>();
        for (FloatingMenuDecoration definitionDecoration : nextLayout.decorations(definition).values()) {
            Decoration decoration = previousDecorations.remove(definitionDecoration.id());
            if (decoration != null
                    && decorationKind(decoration.definition.content())
                    != decorationKind(definitionDecoration.content())) {
                if (decoration.spawned) virtualEntities.destroy(player, decoration.entityId);
                decoration = null;
            }
            if (decoration == null) {
                decoration = new Decoration(player, definitionDecoration, decorationPose(definitionDecoration, nextLayout, mounted == null ? selected.fieldOfView() : FloatingMenuFieldOfView.DEFAULT), session.totalTicks);
                decoration.appearProgress = session.state == FloatingMenuState.ACTIVE ? 0.0 : 1.0;
                decoration.appear.snap(decoration.appearProgress, session.totalTicks);
            } else {
                decoration.updateDefinition(definitionDecoration, decorationPose(definitionDecoration, nextLayout, mounted == null ? selected.fieldOfView() : FloatingMenuFieldOfView.DEFAULT), session.totalTicks);
            }
            nextDecorations.add(decoration);
        }
        for (Decoration removed : previousDecorations.values()) {
            retireDecoration(session,player,removed,liveEntities);
        }

        session.buttons.clear();
        session.buttons.addAll(nextButtons);
        session.decorations.clear();
        session.decorations.addAll(nextDecorations);
        boolean anchorModeChanged = session.definition.anchorMode() != definition.anchorMode();
        session.definition = definition;
        session.mount = mounted;
        if (anchorModeChanged) session.captureAnchorView(player, update.view());
        session.refreshRevision = definition.refresh().revision(player);
        session.feedback = definition.feedback();
        session.appearance = definition.appearance();
        session.layoutSnapshot = nextLayout;
        commitPreferences(session, selected);
        // Old hitboxes cannot authorize actions for a new footprint before its first sampled frame.
        for (Button button : session.buttons) button.surface = null;
        if (session.synchronizeViewpoint(player)) session.spaceDirty = true;
        if (verified != null) session.applyAnchor(verified, definition, nextLayout);
        else if (!session.occluded) session.updateInteractionFraming(definition, nextLayout);
        session.prepareLayout();
        session.actions = definition.entries().entrySet().stream().collect(
                java.util.stream.Collectors.toUnmodifiableMap(Map.Entry::getKey,
                        value -> value.getValue().triggers()));
        session.focusActions = definition.entries().entrySet().stream()
                .filter(value -> value.getValue().enabled() && value.getValue().focusAction() != null)
                .collect(java.util.stream.Collectors.toUnmodifiableMap(Map.Entry::getKey,
                        value -> value.getValue().focusAction()));
        session.pointedId = pointedEntry != null && pointedEntry.pointerBehavior().tracksPointer() ? pointedId : null;
        String pressedId = session.pressFeedback.elementId();
        MenuScene.Entry pressedEntry = pressedId == null ? null : definition.entries().get(pressedId);
        if (pressedEntry == null || pressedEntry.pointerBehavior() != UiPointerBehavior.OPERATE) session.clearPressFeedback();
        session.layoutDirty = true;
        if (session.obstructed() || !session.visualsSpawned) {
            synchronizePlacementVisibility(session, player);
        } else {
            // Reconcile the complete set first, then spawn additions. Axiom's payload
            // replaces its set rather than appending to it.
            axiomGizmos.synchronize(player, session.id, session.virtualEntityUuids());
            if (definition.titleVisible() && !session.titleSpawned) {
                virtualEntities.spawn(player, session.titleId, session.titleUuid,
                        VirtualMenuEntityRenderer.Kind.TEXT, session.origin, 0);
                session.titleSpawned = true;
            }
            reconcileElements(session, player);
            if (session.titleSpawned) {
                updateTitle(session, player, session.titleId, definition.title());
            }
            animate(session, player);
        }
        if (!active(session) || session.layoutSnapshot != nextLayout) return;
        if (retiredPopover != null && session.popoverPanel == retiredPopover) disposePopoverPanel(session);
        if (!active(session) || session.layoutSnapshot != nextLayout) return;
        if (refreshInput) inputs.contentChanged(session.playerId);
        if (!active(session) || session.layoutSnapshot != nextLayout) return;
        if (previousFocus != null && previousFocus != nextFocus)
            invokeFocus(previousFocus, player, new Handle(session.id, session.playerId), false);
        if (!active(session) || session.layoutSnapshot != nextLayout || session.pendingLayout != null) return;
        if (session.visualsSpawned && !session.obstructed() && java.util.Objects.equals(session.pointedId, pointedId)
                && nextFocus != null && previousFocus != nextFocus) {
            invokeFocus(nextFocus, player, new Handle(session.id, session.playerId), true);
        }
        if (active(session)) updateScrollCapture(session);
    }

    private void refresh(Session session, Player player) {
        if (session.obstructed() || !session.visualsSpawned) return;
        for (Button button : session.buttons) {
            if (!button.spawned) continue;
            FloatingMenuElementState visual = elementState(session, button);
            updateButton(session, player, button, visual, button.revealProgress);
            if (button.pointerBehavior == UiPointerBehavior.OPERATE) updateInteractionProxy(session,player,button);
        }
        for (Decoration decoration : session.decorations) {
            if (decoration.spawned && decoration.metadata.needsUpdate(decorationContext(session, decoration))) {
                updateDecoration(session, player, decoration);
            }
        }
    }

    private void advancePlacement(Session session, Player player) {
        var pending = session.pendingLayout;
        Session.AnchorWork work = session.anchorWork;
        if (work != null) {
            var result = spaceRefits.poll(work.ticket());
            if (result == null) {
                holdPublishedLayout(session, player);
                return;
            }
            session.anchorWork = null;
            var eye = result.pose().eye();
            var heading = result.pose().forward();
            var desired = pending == null ? session.placement : pending.placement();
            var view = pending == null ? null : pending.view(player);
            var wanted = session.spacePose(player, pending, view);
            if (result.status() == MenuSpaceRefits.Status.STALE || work.revision() != session.placementRevision
                    || !work.placement().sameTarget(desired)
                    || !MenuSpaceRefits.poseClose(eye, heading, wanted.eye(), wanted.forward())) {
                session.spaceDirty = true;
            } else {
                session.exhaustedSpace = result.status() == MenuSpaceRefits.Status.OUTSIDE_BUDGET ? result.pose() : null;
                var fit = result.value();
                boolean placed = fit != null && fit.anchor().isPresent();
                if (placed && pending != null) {
                    var fitted = session.presentation.commitRefit(work.placement(), fit, eye);
                    var update = pending.update();
                    session.pendingLayout = null;
                    session.placement = pending.placement();
                    session.placementReady = true;
                    session.geometryEvidence = result.evidence();
                    session.verifiedPose = result.pose();
                    session.spaceCheckAfter(true, !session.presented);
                    publishLayout(session, player, new LayoutUpdate(update.authored(), update.geometry(), update.preferences(), view, update.windowPosition()),
                            null, fitted);
                    if (!active(session)) return;
                    session.spaceDirty |= !MenuSpaceRefits.samePosition(eye, session.anchorView)
                            || heading.distanceSquared(session.requestedForward) > 1e-12;
                    if (update.windowPosition() != null && session.windowPlacementView != null) endWindowMove(session, player, false, true);
                    return;
                }
                if (pending != null) {
                    session.spaceCheckAfter(false, false);
                    session.spaceDirty = false;
                    if (pending.update().windowPosition() != null) {
                        session.blockedWindowPosition = pending.update().windowPosition();
                        session.discardPendingLayout();
                        session.spaceDirty = session.occluded;
                        if (session.windowPlacementView != null) endWindowMove(session, player, false, true);
                    }
                    holdPublishedLayout(session, player);
                    return;
                }
                session.geometryEvidence = result.evidence();
                session.verifiedPose = placed ? result.pose() : null;
                var fitted = fit == null ? Optional.<FloatingMenuAnchorResolver.Anchor>empty()
                        : session.presentation.commitRefit(work.placement(), fit, eye);
                if (work.recovering()) fitted = fitted.map(target -> FloatingMenuAnchorMotion.recover(eye, target, session.spatialScale));
                boolean wasHidden = session.occluded;
                boolean measureCompanion = !session.placementReady && fitted.isPresent() && session.layoutSnapshot.popover() != null;
                session.applyAnchor(fitted, session.definition, session.layoutSnapshot);
                if (fitted.isPresent() && !session.presented) session.presentation.publish(session.layoutSnapshot, session.preferences);
                session.placementReady = fitted.isPresent();
                session.spaceCheckAfter(fitted.isPresent(), !session.presented);
                session.spaceDirty = !MenuSpaceRefits.samePosition(eye, session.anchorView)
                        || heading.distanceSquared(session.requestedForward) > 1e-12;
                if (measureCompanion) {
                    update(session, player, session.authored);
                    if (!active(session)) return;
                }
                if (!session.occluded && !session.sharedSources.isEmpty()) {
                    seedSharedElements(session, session.sharedSources);
                    session.sharedSources = Map.of();
                }
                if (wasHidden || session.occluded || session.anchorMoved || session.popoverOccluded) {
                    session.layoutDirty = true;
                    session.prepareLayoutMotion();
                    synchronizePlacementVisibility(session, player);
                    if (!active(session)) return;
                    if (session.visualsSpawned && session.titleSpawned) updateTitle(session, player, session.titleId, session.definition.title());
                }
            }
        }
        holdPublishedLayout(session, player);
        if (!active(session)) return;
        if (!session.spaceDirty && session.totalTicks < session.nextSpaceCheck) return;
        pending = session.pendingLayout;
        var pose = session.spacePose(player, pending, pending == null ? null : pending.view(player));
        var exhausted = session.exhaustedSpace;
        if (exhausted != null && MenuSpaceRefits.poseClose(exhausted.eye(), exhausted.forward(), pose.eye(), pose.forward())) return;
        var placement = pending != null ? pending.placement()
                : session.placementReady ? session.presentation.refit(session.placement) : session.placement;
        var priority = session.windowMove != null && session.windowPlacementView == null ? MenuSpaceRefits.Priority.PREVIEW
                : session.windowPlacementView != null || !session.presented || pending != null ? MenuSpaceRefits.Priority.INTERACTIVE
                : MenuSpaceRefits.Priority.VERIFY;
        var target = pending;
        var ticket = spaceRefits.request(new MenuSpaceRefits.Key(session.id, MenuSpaceRefits.Surface.ANCHOR), session.playerId,
                priority, pose, session.geometryEvidence, placement.mode().followsPosition()
                        ? () -> session.spacePose(player, target, target == null ? null : target.view(player)) : null, placement::plan);
        if (ticket != null) {
            session.anchorWork = new Session.AnchorWork(ticket, placement, session.placementRevision, session.placementReady);
            session.spaceDirty = false;
        }
    }

    private void holdPublishedLayout(Session session, Player player) {
        if (session.pendingLayout == null || session.occluded) return;
        var evidence = session.geometryEvidence;
        if (evidence != null && evidence.canHoldPublishedFrame(spaceRefits.tick(), session.verifiedPose,
                session.anchorView, session.requestedForward)) return;
        session.occluded = true;
        synchronizePlacementVisibility(session, player);
    }

    private void animate(Session session, Player player) {
        if (session.obstructed() || !session.visualsSpawned) return;
        session.prepareLayoutMotion();
        boolean imageSupport = axiomImages.supported(player);
        if (session.imageSupport != imageSupport) {
            session.imageSupport = imageSupport;
            for (Decoration decoration : session.decorations)
                if (decoration.definition.content() instanceof FloatingMenuDecoration.Image) decoration.metadata.invalidate();
        }
        double sceneProgress = session.reveal.value(session.totalTicks);
        boolean layoutAnimation = session.state != FloatingMenuState.ACTIVE || session.layoutDirty;
        boolean anchorMotion = session.anchorMoved;
        MenuFrameSampling.publish(session.buttons, button -> MenuPopover.owns(button.id),
                button -> sampleButton(session, button, sceneProgress),
                () -> {
                    session.preparePopover();
                    if (session.publishedPopoverOccluded != session.popoverOccluded) {
                        axiomGizmos.synchronize(player, session.id, session.virtualEntityUuids());
                        reconcileElements(session, player);
                    }
                    return !session.popoverOccluded;
                },
                button -> renderButton(session, player, button, layoutAnimation, anchorMotion));
        session.layoutDirty = false;
        session.anchorMoved = false;
        renderExits(session,player);
        renderPopoverCatcher(session, player);
        String animatedIcon = MenuIconRenderer.animationOwner(session.layoutSnapshot.icons());
        Map<UUID, AxiomImage> imageFrame = new HashMap<>();
        MenuWorldOverlayMask worldLabels = session.decorations.stream().anyMatch(decoration -> decoration.definition.worldAnchored()
                && decoration.definition.content() instanceof FloatingMenuDecoration.Text) ? worldOverlayMask(session,player) : null;
        for (Decoration decoration : session.decorations) {
            if (!decoration.spawned) continue;
            if (decoration.definition.placement() instanceof FloatingMenuPlacement.Local) {
                FloatingMenuPose projected = decorationPose(decoration.definition, session.layoutSnapshot,
                        session.fieldOfView());
                if (MenuPopover.owns(decoration.definition.id())) projected = session.popoverPose(projected);
                if (session.directLayout(decoration)) {
                    decoration.initializeLayout(projected, session.totalTicks);
                } else {
                    decoration.approachLayout(projected, session.totalTicks, session.animation.openingTicks(), session.animation.openingEasing());
                }
            }
            decoration.appearProgress = decoration.appear.step(1, session.totalTicks,
                    session.preferences.reducedMotion() ? 0 : session.animation.openingTicks(), session.animation.openingEasing());
            double decorationProgress = FloatingMenuMotion.progress(sceneProgress * decoration.appearProgress);
            if ((decoration.definition.content() instanceof FloatingMenuDecoration.Surface
                    || decoration.definition.content() instanceof FloatingMenuDecoration.RangePart
                    || decoration.definition.content() instanceof FloatingMenuDecoration.IconPart)
                    && changed(decoration.lastReveal, decorationProgress)) {
                decoration.lastReveal = decorationProgress;
                decoration.metadata.invalidate();
            }
            Location target = session.position(decoration);
            Location at;
            float yaw;
            float pitch;
            if (decoration.definition.placement() instanceof FloatingMenuPlacement.World world) {
                at = target.clone().subtract(0.0, session.preferences.reducedMotion()
                        || decoration.definition.content() instanceof FloatingMenuDecoration.BlockOutline ? 0 : 0.18 * (1.0 - decorationProgress), 0.0);
                yaw = (float) world.yawDegrees();
                pitch = (float) world.pitchDegrees();
            } else {
                double positionFactor = FloatingMenuMotion.decorationPositionFactor(
                        session.definition.spatialFrame().viewerCentered()
                                || decoration.definition.content() instanceof FloatingMenuDecoration.Surface
                                || decoration.definition.content() instanceof FloatingMenuDecoration.Image
                                || decoration.definition.content() instanceof FloatingMenuDecoration.RangePart
                                || decoration.definition.content() instanceof FloatingMenuDecoration.IconPart
                                || decoration.definition.content() instanceof FloatingMenuDecoration.BlockVolume,
                        decoration.definition.transition(), decorationProgress);
                at = session.origin.clone().add(target.toVector()
                        .subtract(session.origin.toVector()).multiply(positionFactor));
                var angles = session.orientation.compose(decoration.renderedPose.rotation()).angles();
                yaw = (float) angles.yaw();
                pitch = (float) angles.pitch();
                if (decoration.definition.content() instanceof FloatingMenuDecoration.Surface
                        || decoration.definition.content() instanceof FloatingMenuDecoration.Image
                        || decoration.definition.content() instanceof FloatingMenuDecoration.RangePart
                        || decoration.definition.content() instanceof FloatingMenuDecoration.IconPart)
                    at.add(FloatingMenuSurfaceGeometry.facing(yaw, pitch).multiply(
                            FloatingMenuMotion.entryDepth(decorationProgress, session.animation) * session.spatialScale * decoration.renderedPose.scale()));
            }
            if (!session.preferences.reducedMotion() && decoration.definition.motion().bobs() && session.state == FloatingMenuState.ACTIVE) {
                double motionScale = decoration.definition.worldAnchored()
                        ? 1.0 : session.spatialScale * decoration.renderedPose.scale();
                double bob = Math.sin((session.totalTicks + decoration.phaseOffset) * 0.085)
                        * FloatingMenuNodeGeometry.scaledDistance(0.045, motionScale);
                at.add(0.0, bob, 0.0);
            }
            double spin = !session.preferences.reducedMotion() && decoration.definition.motion().spins()
                    ? (session.totalTicks * 2.4 + decoration.phaseOffset) % 360.0 : 0;
            if (decoration.definition.worldAnchored()) yaw += (float) spin;
            UiRotation rotation = decoration.definition.worldAnchored() ? UiRotation.IDENTITY
                    : session.orientation.compose(UiRotation.degrees(spin, 0, 0).compose(decoration.renderedPose.rotation()));
            decoration.visualRotation = rotation;
            String localSource = switch (decoration.definition.content()) {
                case FloatingMenuDecoration.RangePart range -> range.source();
                case FloatingMenuDecoration.IconPart icon -> icon.source();
                default -> null;
            };
            if (localSource != null) {
                String sourceKey = MenuPopover.owns(decoration.definition.id()) ? MenuPopover.scoped(localSource) : localSource;
                var source = session.button(sourceKey);
                boolean interactive = source != null && source.pointerBehavior == UiPointerBehavior.OPERATE;
                if (source != null && source.surface != null) {
                    var center = source.surface.center();
                    at = new Location(player.getWorld(), center.right(), center.up(), center.forward());
                    decoration.initializeLayout(source.currentPose(), session.totalTicks);
                    rotation = session.orientation.compose(source.currentPose().rotation());
                    decoration.visualRotation = rotation;
                    if (changed(decoration.lastReveal, source.revealProgress)) decoration.metadata.invalidate();
                    decoration.lastReveal = source.revealProgress;
                }
                double right, up, forward;
                if (decoration.definition.content() instanceof FloatingMenuDecoration.RangePart range) {
                    var pointer = interactive && sourceKey.equals(session.pointedId)
                            ? horizontalFraction(session, player, source) : OptionalDouble.empty();
                    var paint = MenuRangeRenderer.paint(range, interactive, pointer, session.preferences.theme());
                    if (!paint.equals(decoration.rangePaint)) { decoration.rangePaint = paint; decoration.metadata.invalidate(); }
                    right = paint.right(); up = paint.up(); forward = 0;
                } else {
                    var icon = (FloatingMenuDecoration.IconPart) decoration.definition.content();
                    boolean still = session.preferences.reducedMotion() || session.state != FloatingMenuState.ACTIVE || !sourceKey.equals(animatedIcon);
                    var paint = MenuIconRenderer.paint(icon, session.totalTicks, still, source == null || source.enabled, session.preferences.theme());
                    if (!paint.equals(decoration.iconPaint)) { decoration.iconPaint = paint; decoration.metadata.invalidate(); }
                    right = paint.right(); up = paint.up(); forward = paint.forward();
                }
                double coordinateScale = session.spatialScale * decoration.renderedPose.scale();
                var offset = rotation
                        .apply(new org.encinet.mik.shared.menu.ui.UiVector3(right, up, forward)).multiply(coordinateScale);
                at.add(offset.right(), offset.up(), offset.forward());
            }
            if (decoration.definition.content() instanceof FloatingMenuDecoration.Image image) {
                double coordinateScale = decoration.definition.worldAnchored() ? 1 : session.spatialScale * decoration.renderedPose.scale();
                var worldRotation = UiRotation.degrees(yaw, pitch, 0);
                if (!decoration.definition.worldAnchored()) worldRotation = rotation;
                imageFrame.put(decoration.uuid, MenuImageRenderer.annotation(image, at, worldRotation, coordinateScale));
                var angles = worldRotation.angles();
                at.subtract(FloatingMenuSurfaceGeometry.panelUp((float) angles.yaw(), (float) angles.pitch(), (float) angles.roll())
                        .multiply(images.fallbackAnchorDown(player, image, coordinateScale, session.preferences.typographyFactor())));
            }
            if (!decoration.definition.worldAnchored()
                    && decoration.definition.content() instanceof FloatingMenuDecoration.Text text) {
                double anchorDown = FloatingMenuNodeGeometry.textAnchorDown(text.displayHeight() * text.scale(),
                        session.spatialScale * decoration.renderedPose.scale() * session.preferences.typographyFactor());
                var angles = rotation.angles();
                at.subtract(FloatingMenuSurfaceGeometry.panelUp((float) angles.yaw(), (float) angles.pitch(),
                        (float) angles.roll()).multiply(anchorDown));
            }
            if (!decoration.definition.worldAnchored()) { yaw = 0; pitch = 0; }
            maskWorldText(decoration,at,yaw,pitch,worldLabels);
            boolean metadataChanged = decoration.metadata.needsUpdate(decorationContext(session, decoration));
            if (metadataChanged) updateDecoration(session, player, decoration);
            boolean moved = decoration.shouldTeleport(at, yaw, pitch);
            if (moved) {
                teleport(player, decoration.entityId, at, yaw, pitch);
            }
            if (moved || metadataChanged) {
                session.definition.frameObserver().presented(player,
                        decoration.definition.id(), System.nanoTime());
            }
        }
        axiomImages.synchronize(player, session.id, imageFrame);
        if (session.titleSpawned && session.titleMetadata.needsUpdate(titleContext(session)))
            updateTitle(session, player, session.titleId, session.definition.title());
        if ((layoutAnimation || anchorMotion) && session.titleSpawned) {
            Location titleAt = session.headerPosition();
            teleport(session, player, session.titleId, titleAt.add(
                    FloatingMenuSurfaceGeometry.facing(session.presentationYaw, 0).multiply(
                            FloatingMenuMotion.entryDepth(sceneProgress, session.animation) * session.spatialScale)));
        }
    }

    private void sampleButton(Session session, Button button, double sceneProgress) {
        boolean layoutMotionChanged;
        if (session.directLayout(button)) {
            FloatingMenuPose pose = session.layoutPose(button);
            layoutMotionChanged = !pose.equals(button.currentPose());
            button.initializeLayout(pose, session.totalTicks);
        } else {
            layoutMotionChanged = button.approachLayout(session.layoutPose(button), session.totalTicks, session.animation.openingTicks(),
                    session.animation.openingEasing(), session.definition.spatialFrame().viewerCentered(),
                    session.definition.spatialFrame() == FloatingMenuSpatialFrame.AROUND_VIEWER);
        }
        double previousHover = button.hoverProgress;
        double previousPress = button.pressProgress;
        double previousAppear = button.appearProgress;
        int feedbackTicks = session.feedbackTicks();
        button.hoverProgress = button.hover.step(MenuNodeFeedback.hover(button.pointerBehavior, button.id.equals(session.pointedId)),
                session.totalTicks, feedbackTicks, FloatingMenuEasing.CUBIC_OUT);
        button.pressProgress = button.press.step(button.pointerBehavior == UiPointerBehavior.OPERATE && session.pressFeedback.pressed(button.id) ? 1 : 0,
                session.totalTicks, feedbackTicks, FloatingMenuEasing.CUBIC_OUT);
        button.appearProgress = button.appear.step(1, session.totalTicks,
                session.preferences.reducedMotion() ? 0 : session.animation.openingTicks(), session.animation.openingEasing());
        boolean motionChanged = layoutMotionChanged
                || changed(previousHover, button.hoverProgress)
                || changed(previousPress, button.pressProgress)
                || changed(previousAppear, button.appearProgress);

        double buttonProgress = (button.sharedTransition ? 1 : sceneProgress) * button.appearProgress;
        buttonProgress = FloatingMenuMotion.progress(buttonProgress);
        button.revealProgress = buttonProgress;
        button.layoutMotionChanged = layoutMotionChanged;
        button.motionChanged = motionChanged;
        button.surface = session.nodeSurface(button);
        if (button.sharedTransition && button.currentPose().equals(session.layoutPose(button))) button.sharedTransition = false;
    }

    private void renderButton(Session session, Player player, Button button, boolean layoutAnimation, boolean anchorMotion) {
        var surface = button.surface;
        var angles = surface.rotation().angles();
        float yaw = (float) angles.yaw(), pitch = (float) angles.pitch();
        Vector panelNormal = FloatingMenuSurfaceGeometry.facing(yaw, pitch);
        Vector panelUp = FloatingMenuSurfaceGeometry.panelUp(yaw, pitch, (float) angles.roll());
        var center = surface.center();
        Location at = new Location(player.getWorld(), center.right(), center.up(), center.forward());
        double idle = session.state == FloatingMenuState.ACTIVE
                ? Math.sin((session.totalTicks + button.index * 2.3) * session.animation.idleSpeed())
                * session.animation.idleAmplitude() : 0.0;
        FloatingMenuNodeGeometry.Placement placement =
                FloatingMenuNodeGeometry.placement(button.style, button.measurement.captionHeight(),
                        nodeScale(session, button), idle, button.modelSize);
        Location visualAt = at.clone().add(panelUp.clone().multiply(placement.visualUp()))
                .add(panelNormal.clone().multiply(placement.visualForward()));
        double textAnchorDown = FloatingMenuNodeGeometry.textAnchorDown(
                button.measurement.text().renderedHeight(), nodeScale(session, button)
                        * typography(session, button));
        Location textAt = at.clone().add(panelUp.clone().multiply(
                placement.textUp() - textAnchorDown));
        textAt.add(panelNormal.clone().multiply(placement.textForward()));
        boolean moveAnchors = layoutAnimation || button.motionChanged || anchorMotion;
        boolean idleMotion = !button.textOnly && session.state == FloatingMenuState.ACTIVE
                && session.animation.idleAmplitude() > 0 && session.animation.idleSpeed() > 0;
        if (moveAnchors && button.controlSurface) {
            teleport(player, button.surfaceId, at.clone().subtract(panelNormal.clone().multiply(.008 * nodeScale(session, button))), 0, 0);
        }
        if (moveAnchors || idleMotion) teleport(player, button.textId, textAt, 0, 0);
        if (!button.textOnly && (moveAnchors || idleMotion)) {
            teleport(player, button.visualId, visualAt, 0, 0);
        }
        if (button.pointerBehavior == UiPointerBehavior.OPERATE) updateInteractionProxy(session,player,button);
        if (layoutAnimation || button.layoutMotionChanged || button.appearProgress < 1
                || button.metadata.needsUpdate(buttonContext(session, button))) {
            FloatingMenuElementState state = elementState(session, button);
            updateButton(session, player, button, state, button.revealProgress);
        }
    }

    private void closeImmediately(UUID playerId, FloatingMenuCloseReason reason) {
        inputs.invalidate(playerId);
        Session session = sessions.get(playerId);
        if (session == null) return;
        removeCurrentVisuals(session, FloatingMenuState.CLOSED, reason);
        if (!sessions.containsKey(playerId)) {
            menuStatusDisplays.remove(playerId);
        }
        Player player = Bukkit.getPlayer(playerId);
        for (Frame frame : session.ancestors) {
            frame.presentation.clearMeasurements();
            if (player != null) notifyLifecycle(frame.definition, player, new Handle(frame.id, playerId),
                        FloatingMenuState.SUSPENDED, FloatingMenuState.CLOSED, reason);
        }
    }

    private void closeIfCurrent(Session session, FloatingMenuCloseReason reason) {
        if (active(session)) {
            if (session.mount == null) closeImmediately(session.playerId,reason);
            else closeMounted(session,reason);
        }
    }

    private void updatePointer(Session session, Player player, boolean ownsInput) {
        if (!active(session)) return;
        String pointed = ownsInput && session.state == FloatingMenuState.ACTIVE
                ? pickOwnedTarget(session, player) : null;
        if (java.util.Objects.equals(pointed, session.pointedId)) return;
        Button previous = session.button(session.pointedId);
        Button next = session.button(pointed);
        session.pointedId = pointed;
        session.layoutDirty = true;
        if (previous != null && previous.spawned && !session.pressFeedback.pressed(previous.id)) {
            FloatingMenuElementState previousState = elementState(session, previous);
            updateButton(session, player, previous, previousState, previous.revealProgress);
        }
        FloatingMenuHandle handle = actionHandle(session, pointed);
        FloatingMenuFocusAction previousFocus = previous == null ? null : session.focusActions.get(previous.id);
        if (previousFocus != null) invokeFocus(previousFocus, player, handle, false);
        if (!active(session)) return;
        if (next != null) {
            FloatingMenuElementState nextState = elementState(session, next);
            updateButton(session, player, next, nextState, next.revealProgress);
        }
        if (next != null && next.pointerBehavior == UiPointerBehavior.OPERATE && System.currentTimeMillis() - session.lastHoverSoundAt >= 80L) {
            FloatingMenuFeedback feedback = session.feedback;
            sounds.play(player,feedback.hoverVolume(),feedback.hoverPitch());
            session.lastHoverSoundAt = System.currentTimeMillis();
        }
        FloatingMenuFocusAction nextFocus = next == null ? null : session.focusActions.get(next.id);
        if (nextFocus != null) invokeFocus(nextFocus, player, handle, true);
        if (active(session)) updateScrollCapture(session);
    }

    private String pickPointerTarget(Session session, Player player) {
        return inputOwner(player) == session ? pickOwnedTarget(session,player) : null;
    }

    private String pickOwnedTarget(Session session, Player player) {
        if (session.obstructed() || session.windowMove != null || session.pendingLayout != null
                || inputBlocked(player) || tooltips.occludes(player)) return null;
        Location eye = player.getEyeLocation();
        String picked = null;
        double nearest = Double.POSITIVE_INFINITY;
        double closestCenter = Double.POSITIVE_INFINITY;
        UUID window = pointedWindow(session,eye);
        for (Button button : session.buttons) {
            if (session.workspace != null && !MenuPopover.owns(button.id)
                    && (!session.workspace.ownerOf(button.id).equals(window) || !session.workspace.allowed(window))) continue;
            if (!button.pointerBehavior.tracksPointer() || button.surface == null) continue;
            Optional<FloatingMenuSurfaceGeometry.Hit> intersection =
                    surfaceHit(session, eye, button);
            if (intersection.isEmpty()) continue;
            FloatingMenuSurfaceGeometry.Hit hit = intersection.get();
            boolean nearer = hit.distance() < nearest - SURFACE_DISTANCE_EPSILON;
            boolean samePlaneAndMoreCentral = Math.abs(hit.distance() - nearest)
                    <= SURFACE_DISTANCE_EPSILON
                    && hit.normalizedCenterDistance() < closestCenter;
            if (!nearer && !samePlaneAndMoreCentral) continue;
            picked = button.id;
            nearest = hit.distance();
            closestCenter = hit.normalizedCenterDistance();
        }
        return picked;
    }

    private static Optional<FloatingMenuSurfaceGeometry.Hit> surfaceHit(
            Session session, Location eye, Button button) {
        if (session.layoutSnapshot.popover() != null && !session.popoverInput().allows(button.id,
                session.popoverHit(eye).isPresent())) return Optional.empty();
        if (!inputVisible(session, button)) return Optional.empty();
        Optional<FloatingMenuSurfaceGeometry.Hit> hit = button.surface.intersect(eye, HOVER_SURFACE_MARGIN);
        if (hit.isPresent()
                && !(session.definition.spatialFrame() == FloatingMenuSpatialFrame.AROUND_VIEWER
                && button.keepAccessible)
                && !FloatingMenuWorldOcclusion.clearToSurface(eye, hit.get().distance())) {
            return Optional.empty();
        }
        return hit;
    }

    private static boolean inputVisible(Session session, Button button) {
        var style = session.layoutSnapshot.styles().get(button.id);
        return button.spawned && session.layerVisible(button.id) && button.surface != null
                && FloatingMenuMotion.inputReady(button.revealProgress, style == null ? 1 : style.contentAlpha());
    }

    private static FloatingMenuSize interactionSize(Button button, Session session) {
        var surface = button.surface == null ? session.nodeSurface(button) : button.surface;
        var angles = surface.rotation().angles();
        return FloatingMenuSurfaceGeometry.catcher((float) angles.yaw(), (float) angles.pitch(), (float) angles.roll(),
                (surface.size().width() + HOVER_SURFACE_MARGIN * 2) * surface.scale(),
                (surface.size().height() + HOVER_SURFACE_MARGIN * 2) * surface.scale());
    }
    private static double nodeScale(Session session, Button button) { return session.spatialScale * button.currentPose().scale(); }

    private void invokeFocus(FloatingMenuFocusAction action, Player player,
                             FloatingMenuHandle handle, boolean focused) {
        try {
            action.changed(player, handle, focused);
        } catch (RuntimeException exception) {
            plugin.getLogger().log(java.util.logging.Level.WARNING,
                    "Floating menu focus callback failed for player " + player.getName(), exception);
        }
    }

    private void updateScrollCapture(Session session) {
        Player player = Bukkit.getPlayer(session.playerId);
        if (player != null && inputOwner(player) != session) return;
        boolean scoped = player != null && session.definition.popover() != null && (session.definition.popover().modal()
                || session.popoverHit(player.getEyeLocation()).isPresent());
        if (player != null && !session.obstructed() && !inputBlocked(player) && session.state == FloatingMenuState.ACTIVE
                && (scoped || actionFor(session,session.pointedId,FloatingMenuInteraction.SCROLL_UP) != null
                || actionFor(session,session.pointedId,FloatingMenuInteraction.SCROLL_DOWN) != null || tooltips.occludes(player))) {
            scrollCaptures.add(session.playerId);
        } else {
            scrollCaptures.remove(session.playerId);
        }
    }

    private void removeCurrentVisuals(Session session, FloatingMenuState nextState,
                                      FloatingMenuCloseReason reason) {
        var shutdown = new ShutdownSequence();
        boolean ownedInput = session.mount == null || session.id.equals(pointerOwners.get(session.playerId));
        if (session.mount == null) sessions.remove(session.playerId,session);
        else worldPanels.remove(session);
        session.finishFirstFrame("closed");
        session.cancelSpace();
        if (ownedInput) {
            pointerOwners.remove(session.playerId);
            scrollCaptures.remove(session.playerId);
            shutdown.attempt("menu tooltip",() -> tooltips.clear(session.playerId));
        }
        disposePopoverPanel(session);
        session.windowMove = null;
        if (session.workspace != null) shutdown.attempt("workspace windows", session.workspace::close);
        if (session.mount == null || session.pointedId != null) session.inputGate.consume();
        session.clearPressFeedback();
        Player player = Bukkit.getPlayer(session.playerId);
        if (player != null && session.pointedId != null) {
            FloatingMenuFocusAction focus = session.focusActions.get(session.pointedId);
            if (focus != null) invokeFocus(focus, player,
                    new Handle(session.id, session.playerId), false);
        }
        FloatingMenuState previous = session.hostPaused ? FloatingMenuState.SUSPENDED : session.state;
        session.state = nextState;
        session.layoutMotion.clear();
        if (nextState == FloatingMenuState.CLOSED) session.presentation.clearMeasurements();
        shutdown.attempt("menu displays",() -> despawnVisuals(session,player));
        if (player != null) notifyLifecycle(session.definition, player,
                new Handle(session.id, session.playerId), previous, nextState, reason);
        shutdown.finish("menu session " + session.id);
    }

    /** Occlusion hides presentation only; navigation, drafts and pending business operations remain owned by the session. */
    private void synchronizePlacementVisibility(Session session, Player player) {
        session.preparePopover();
        applyPlacementVisibility(session, player);
    }

    private void applyPlacementVisibility(Session session, Player player) {
        if (!session.obstructed()) {
            if (!session.visualsSpawned) {
                session.prepareLayout();
                spawn(session);
                refresh(session, player);
                session.finishFirstFrame("visible");
            }
            return;
        }
        if (session.mount == null || session.id.equals(pointerOwners.get(session.playerId))) {
            tooltips.clear(session.playerId); scrollCaptures.remove(session.playerId);
        }
        String focused = session.pointedId;
        session.pointedId = null;
        FloatingMenuFocusAction focus = focused == null ? null : session.focusActions.get(focused);
        despawnVisuals(session, player);
        if (focus != null) invokeFocus(focus, player, new Handle(session.id, session.playerId), false);
    }

    private void despawnVisuals(Session session, Player player) {
        var shutdown = new ShutdownSequence();
        shutdown.attempt("menu exit displays",() -> session.exits.clear(parts -> destroySnapshots(player,parts)));
        if (!session.visualsSpawned) { shutdown.finish("menu displays"); return; }
        session.visualsSpawned = false;
        List<Integer> ids = new ArrayList<>(session.buttons.size() * 4
                + session.decorations.size() + 1);
        if (session.titleSpawned) ids.add(session.titleId);
        if (session.popoverCatcher != null) ids.add(session.popoverHitboxId);
        targets.remove(session.popoverHitboxId);
        for (Decoration decoration : session.decorations) {
            if (decoration.spawned) ids.add(decoration.entityId);
            decoration.spawned = false;
        }
        for (Button button : session.buttons) removeButtonEntities(button, ids);
        int[] entityIds = ids.stream().mapToInt(Integer::intValue).toArray();
        session.titleSpawned = false;
        session.popoverCatcher = null;
        shutdown.attempt("menu entity cache",() -> virtualEntities.forget(session.playerId,entityIds));
        if (player != null && player.isOnline()) {
            // Remove client entities before dropping their editor exclusions.
            shutdown.attempt("menu entity packets",() -> virtualEntities.destroy(player,entityIds));
            shutdown.attempt("menu gizmos",() -> axiomGizmos.remove(player,session.id));
            shutdown.attempt("menu images",() -> axiomImages.remove(player,session.id));
        } else {
            shutdown.attempt("menu gizmos",() -> axiomGizmos.forget(session.playerId,session.id));
            shutdown.attempt("menu images",() -> axiomImages.forget(session.playerId,session.id));
        }
        shutdown.finish("menu displays");
    }

    private List<Frame> closeDiscardedAncestors(Session previous, List<Frame> retained,
                                                UUID resumedId, FloatingMenuCloseReason reason) {
        Player player = Bukkit.getPlayer(previous.playerId);
        java.util.Set<UUID> retainedIds = retained.stream()
                .map(frame -> frame.id).collect(java.util.stream.Collectors.toSet());
        List<Frame> framesToRetain = new ArrayList<>();
        for (Frame frame : previous.ancestors) {
            if (frame.id.equals(resumedId) || retainedIds.contains(frame.id)) {
                framesToRetain.add(frame);
            } else {
                frame.presentation.clearMeasurements();
                if (player != null) notifyLifecycle(frame.definition, player,
                        new Handle(frame.id, previous.playerId),
                        FloatingMenuState.SUSPENDED, FloatingMenuState.CLOSED, reason);
            }
        }
        return framesToRetain;
    }

    private void transition(Session session, FloatingMenuState previous,
                            FloatingMenuState current, FloatingMenuCloseReason reason) {
        session.state = current;
        Player player = Bukkit.getPlayer(session.playerId);
        if (player != null) notifyLifecycle(session.definition, player,
                new Handle(session.id, session.playerId), previous,
                session.hostPaused ? FloatingMenuState.SUSPENDED : current, reason);
        if (active(session)) updateScrollCapture(session);
    }

    private void notifyLifecycle(MenuScene definition, Player player,
                                 FloatingMenuHandle handle, FloatingMenuState previous,
                                 FloatingMenuState current, FloatingMenuCloseReason reason) {
        try {
            definition.lifecycle().changed(player, handle, previous, current, reason);
        } catch (RuntimeException exception) {
            plugin.getLogger().log(java.util.logging.Level.WARNING,
                    "Floating menu lifecycle callback failed for " + player.getName(), exception);
        }
    }

    private static void requirePrimaryThread(String operation) {
        if (!Bukkit.isPrimaryThread()) {
            throw new IllegalStateException("Floating menu " + operation + " must run on the server thread");
        }
    }

    private static int allocateEntityId(Player player) {
        return VirtualMenuEntityRenderer.allocateId(player);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        UUID playerId = event.getPlayer().getUniqueId();
        trackedModels.forget(playerId);
        closeImmediately(playerId, FloatingMenuCloseReason.QUIT);
        clearWorldViews(event.getPlayer().getUniqueId(),FloatingMenuCloseReason.QUIT);
        menuStatusDisplays.remove(playerId);
        menuStatusDisplays.forgetViewer(playerId);
        inputGates.remove(playerId);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onTrackModel(io.papermc.paper.event.player.PlayerTrackEntityEvent event) {
        trackedModels.track(event.getPlayer(), event.getEntity());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onUntrackModel(io.papermc.paper.event.player.PlayerUntrackEntityEvent event) {
        trackedModels.untrack(event.getPlayer(), event.getEntity());
    }

    @Override
    public void onLanguageChanged(Player player) {
        menuStatusDisplays.refreshViewerLanguage(player);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onSwapHandItems(PlayerSwapHandItemsEvent event) {
        if (event.isCancelled()) return;
        Player player = event.getPlayer();
        UUID viewer = player.getUniqueId();
        boolean sneaking = player.isSneaking();
        if (inputBlocked(player)) return;
        Session session = inputOwner(player);
        if (session != null && !session.obstructed() && session.state == FloatingMenuState.ACTIVE) {
            if (tooltips.occludes(player) || !session.inputGate.permits()) {
                event.setCancelled(true);
                return;
            }
            String picked = pickPointerTarget(session, player);
            if (actionFor(session, picked, FloatingMenuInteraction.HOTKEY) != null) {
                event.setCancelled(true);
                if (!sneaking || session.inputGate.acceptSneakSwap()) {
                    activate(new Target(viewer, session.id, picked), FloatingMenuInteraction.HOTKEY);
                }
                return;
            }
        }
        if (!sneaking || mainMenuOpener == null) return;
        event.setCancelled(true);
        if (gate(viewer).acceptSneakSwap()) toggleMainMenu(player);
    }

    @EventHandler
    public void onWorldChange(PlayerChangedWorldEvent event) {
        trackedModels.forViewer(event.getPlayer());
        closeImmediately(event.getPlayer().getUniqueId(), FloatingMenuCloseReason.WORLD_CHANGE);
        clearWorldViews(event.getPlayer().getUniqueId(),FloatingMenuCloseReason.WORLD_CHANGE);
    }

    @EventHandler
    public void onDeath(PlayerDeathEvent event) {
        closeImmediately(event.getPlayer().getUniqueId(), FloatingMenuCloseReason.DEATH);
        clearWorldViews(event.getPlayer().getUniqueId(),FloatingMenuCloseReason.DEATH);
    }

    @EventHandler
    public void onRespawn(PlayerRespawnEvent event) {
        closeImmediately(event.getPlayer().getUniqueId(), FloatingMenuCloseReason.DEATH);
        clearWorldViews(event.getPlayer().getUniqueId(),FloatingMenuCloseReason.DEATH);
    }

    private void teleport(Session session, Player player, int id, Location location) {
        teleport(player, id, location, 0);
    }

    private void teleport(Player player, int id, Location location, float yaw) {
        virtualEntities.teleport(player, id, location, yaw);
    }

    private void teleport(Player player, int id, Location location, float yaw, float pitch) {
        virtualEntities.teleport(player, id, location, yaw, pitch);
    }

    private static MenuMetadataState.Context buttonContext(Session session, Button button) {
        return MenuMetadataState.Context.node(session.spatialScale, button.currentPose(), typography(session, button), session.preferences.theme()).inFrame(session.orientation);
    }

    private void updateButton(Session session, Player player, Button button, FloatingMenuElementState state, double reveal) {
        var context = buttonContext(session, button);
        button.metadata.publish(context, () -> {
            updateButtonText(session, player, button, state, reveal, context);
            if (!button.textOnly) updateVisual(session, player, button, state, reveal, context);
        });
    }

    private void updateButtonText(Session session, Player player, Button button,
                                  FloatingMenuElementState state, double reveal, MenuMetadataState.Context context) {
        boolean graphical = session.layoutSnapshot.ranges().containsKey(button.id) || session.layoutSnapshot.icons().containsKey(button.id)
                || !button.textOnly && button.measurement.captionHeight() == 0;
        FloatingMenuNodeSizing.TextLayout text = button.measurement.text();
        var style = session.layoutSnapshot.styles().get(button.id);
        int background = button.controlSurface ? 0
                : style != null && style.background().isPresent() ? session.appearance.elementBackground(state, context.theme(), style)
                : state == FloatingMenuElementState.NORMAL && session.layoutSnapshot.panelContents().contains(button.id)
                ? 0 : session.appearance.elementBackground(state, context.theme());
        Component label = graphical ? Component.empty() : button.enabled ? button.label
                : button.label.decorate(net.kyori.adventure.text.format.TextDecoration.STRIKETHROUGH);
        virtualEntities.text(player, button.textId, label, graphical ? 0 : background,
                text.displayWidth(), text.displayHeight(), text.lineWidthPixels(),
                (float) (FloatingMenuNodeSizing.TEXT_SCALE * context.coordinateScale() * context.typographyScale()),
                button.alignment,
                session.definition.spatialFrame() == FloatingMenuSpatialFrame.AROUND_VIEWER
                        && button.keepAccessible, reveal, graphical ? 0 : style == null ? 1 : style.contentAlpha(), context.rotation());
        if (button.controlSurface) {
            FloatingMenuSize size = session.layoutSnapshot.sizes().get(button.id);
            int surface = session.appearance.elementBackground(state, context.theme(), style);
            virtualEntities.surface(player, button.surfaceId, surface,
                    (float) (size.width() * context.coordinateScale()), (float) (size.height() * context.coordinateScale()), reveal, context.rotation());
        }
    }

    private static boolean controlSurface(SceneGeometry geometry, MenuScene.Entry entry) {
        var style = geometry.styles().get(entry.id());
        return entry.interactive() && style != null && style.controlSurface();
    }

    private static double typography(Session session, Button button) {
        var style = session.layoutSnapshot.styles().get(button.id);
        return session.preferences.typographyFactor() * (style == null ? 1 : style.textScale());
    }

    private static MenuMetadataState.Context titleContext(Session session) {
        return MenuMetadataState.Context.node(session.spatialScale, FloatingMenuPose.ORIGIN, session.preferences.typographyFactor(), session.preferences.theme()).inFrame(session.orientation);
    }

    private void updateTitle(Session session, Player player, int entityId,
                             Component text) {
        var context = titleContext(session);
        session.titleMetadata.publish(context, () -> virtualEntities.text(player, entityId, text,
                session.appearance.titleBackground(context.theme()), 5.0F, 1.5F, 320,
                (float) (0.86F * context.coordinateScale() * context.typographyScale()),
                FloatingMenuDecoration.Alignment.CENTER, false));
    }

    private void updateVisual(Session session, Player player, Button button,
                              FloatingMenuElementState state, double reveal, MenuMetadataState.Context context) {
        float scale = (float) (FloatingMenuNodeGeometry.visualScale(button.style, state, button.modelSize) * context.coordinateScale());
        var style = session.layoutSnapshot.styles().get(button.id);
        double alpha = style == null ? 1 : style.contentAlpha();
        // Vanilla item/block displays have no RGBA opacity. Shrink them within the stable allocated box.
        virtualEntities.visual(player, button.visualId, button.item, button.block,
                scale * (float) (FloatingMenuMotion.progress(reveal) * alpha), context.rotation());
    }

    private static FloatingMenuElementState elementState(Session session, Button button) {
        return MenuNodeFeedback.state(button.pointerBehavior, button.enabled, button.selected,
                button.id.equals(session.pointedId), session.pressFeedback.pressed(button.id));
    }



    private static boolean changed(double previous, double current) {
        return Math.abs(previous - current) > 0.0001;
    }



    private record Target(UUID playerId, UUID sessionId, String elementId) {
    }

    private static OptionalDouble horizontalFraction(Session session, Player player, Button selected) {
        if (selected == null) return OptionalDouble.empty();
        var hit = surfaceHit(session, player.getEyeLocation(), selected);
        if (hit.isEmpty()) return OptionalDouble.empty();
        var range = session.layoutSnapshot.ranges().get(selected.id);
        if (range != null) return range.geometry().pointer(hit.get().horizontalFraction());
        double contentWidth = selected.measurement.text().contentWidth() * typography(session, selected);
        if (contentWidth <= 0) return OptionalDouble.empty();
        double footprintWidth = session.layoutSnapshot.sizes().get(selected.id).width();
        return OptionalDouble.of(Math.clamp((hit.get().horizontalFraction() - .5) * footprintWidth / contentWidth + .5, 0, 1));
    }

    private final class Handle implements FloatingMenuHandle {
        private final UUID id;
        private final UUID playerId;

        private Handle(UUID id, UUID playerId) {
            this.id = id;
            this.playerId = playerId;
        }

        @Override public UUID id() { return id; }
        @Override public UUID playerId() { return playerId; }

        @Override
        public OptionalDouble horizontalFraction() {
            requirePrimaryThread("horizontalFraction");
            Session session = handleSession(playerId,id);
            Player player = Bukkit.getPlayer(playerId);
            if (session == null || !session.id.equals(id) || player == null) {
                return OptionalDouble.empty();
            }
            Button selected = session.button(session.pressFeedback.elementId());
            return FloatingMenuService.horizontalFraction(session, player, selected);
        }

        @Override
        public FloatingMenuState state() {
            requirePrimaryThread("state");
            Session session = handleSession(playerId,id);
            if (session != null && session.id.equals(id)) return (session.state == FloatingMenuState.ACTIVE || session.state == FloatingMenuState.OPENING)
                    && (session.hostPaused || session.workspace != null && (session.workspace.paused() || session.workspace.minimized()))
                    ? FloatingMenuState.SUSPENDED : session.state;
            if (session != null && session.ancestor(id) != null) return FloatingMenuState.SUSPENDED;
            return FloatingMenuState.CLOSED;
        }

        @Override
        public int depth() {
            requirePrimaryThread("depth");
            Session session = handleSession(playerId,id);
            if (session == null) return -1;
            if (session.id.equals(id)) return session.ancestors.size();
            for (int index = 0; index < session.ancestors.size(); index++) {
                if (session.ancestors.get(index).id.equals(id)) return index;
            }
            return -1;
        }

        private void windowControl(java.util.function.Consumer<MenuWorkspaceSession> action) {
            if (!Bukkit.isPrimaryThread()) { execute(() -> windowControl(action)); return; }
            Session session = handleSession(playerId,id);
            if (session != null && session.id.equals(id) && session.workspace != null && session.mount == null)
                action.accept(session.workspace);
        }
        @Override public boolean focused() {
            Session session = handleSession(playerId,id);
            return session != null && session.id.equals(id) && session.workspace != null && !session.workspace.minimized() && session.workspace.focused().equals(id);
        }
        @Override public void activate() { windowControl(workspace -> workspace.restore(id)); }
        @Override public void minimize() { windowControl(workspace -> workspace.minimize(id)); }
        @Override public void restore() { windowControl(workspace -> workspace.restore(id)); }
        @Override public void position(MenuWindowSpec.Position value) { windowControl(workspace -> workspace.position(id,value)); }
        @Override public void move() { windowControl(workspace -> workspace.move(id)); }

        @Override
        public void refresh() {
            if (!Bukkit.isPrimaryThread()) {
                execute(this::refresh);
                return;
            }
            Session session = handleSession(playerId,id);
            Player player = Bukkit.getPlayer(playerId);
            if (session != null && session.id.equals(id) && player != null) {
                session.inputGate.contentChanged();
                FloatingMenuService.this.refresh(session, player);
            }
        }

        @Override
        public void reanchor() {
            if (!Bukkit.isPrimaryThread()) {
                execute(this::reanchor);
                return;
            }
            Session session = handleSession(playerId,id);
            Player player = Bukkit.getPlayer(playerId);
            if (session == null || !session.id.equals(id) || player == null
                    || session.state == FloatingMenuState.CLOSING
                    || session.state == FloatingMenuState.CLOSED) {
                return;
            }
            session.presentation.reset();
            if (session.mount == null) {
                session.cancelSpace();
                session.placement = null;
                session.captureAnchorView(player);
            }
            FloatingMenuService.this.update(session, player, session.definition);
            FloatingMenuService.this.animate(session, player);
        }

        @Override
        public void update(MenuScene definition) {
            java.util.Objects.requireNonNull(definition, "definition");
            if (!Bukkit.isPrimaryThread()) {
                execute(() -> update(definition));
                return;
            }
            Session session = handleSession(playerId,id);
            Player player = Bukkit.getPlayer(playerId);
            if (session != null && session.id.equals(id) && player != null) {
                session.inputGate.contentChanged();
                FloatingMenuService.this.update(session, player,
                        java.util.Objects.requireNonNull(definition, "definition"));
            } else if (session != null) {
                Frame frame = session.ancestor(id);
                if (frame != null) {
                    frame.definition = java.util.Objects.requireNonNull(definition, "definition");
                    if (player != null) {
                        frame.refreshRevision = definition.refresh().revision(player);
                    }
                }
            }
        }

        @Override
        public FloatingMenuHandle openChild(MenuScene definition) {
            requirePrimaryThread("openChild");
            Session session = handleSession(playerId,id);
            Player player = Bukkit.getPlayer(playerId);
            if (session == null || !session.id.equals(id) || player == null) {
                throw new IllegalStateException("Cannot open a child from an inactive menu");
            }
            if (session.mount != null && (session.hostPaused || session.state != FloatingMenuState.ACTIVE))
                throw new IllegalStateException("Cannot open a child from a suspended world panel");
            dismissPopover(session, player);
            return FloatingMenuService.this.open(player,
                    java.util.Objects.requireNonNull(definition, "definition"));
        }

        @Override
        public <T> MenuWindowHandle<T> openWindow(MenuWindowSpec spec, Class<T> resultType,
                Function<MenuWindowContext<T>, MenuPanel> content, Consumer<MenuWindowResult<T>> result) {
            requirePrimaryThread("openWindow");
            Session session = handleSession(playerId,id);
            if (session == null || !session.id.equals(id) || session.state == FloatingMenuState.CLOSING)
                throw new IllegalStateException("Cannot open a window from an inactive page");
            if (session.mount != null) throw new IllegalStateException("Open a foreground page before independent windows");
            return session.workspace.open(id,spec,resultType,content,result);
        }

        @Override public MenuInputLease suspend() {
            requirePrimaryThread("suspend");
            Session session = handleSession(playerId,id);
            if (session == null || !session.id.equals(id) || session.workspace == null)
                throw new IllegalStateException("Cannot suspend an inactive page");
            return session.workspace.suspend(id);
        }

        @Override
        public void openPopover(UiKey source, Function<Runnable, MenuPanel> create) {
            requirePrimaryThread("openPopover");
            Player player = Bukkit.getPlayer(playerId);
            if (player == null) throw new IllegalStateException("Cannot open a popover for an offline player");
            openManagedPopover(source, create, languageService.text(player, Message.CLOSE, NamedTextColor.WHITE), false, (_,_) -> {}, id);
        }

        @Override
        public void openPopover(MenuPopover definition) {
            java.util.Objects.requireNonNull(definition);
            openManagedPopover(definition.source(), _ -> new MenuPanel() {
                public MenuScene render() { return MenuScene.screen("popover-content", definition.title()).content(definition.content()).build(); }
                public org.encinet.mik.shared.menu.ui.UiNode headerActions() { return definition.actions(); }
            }, definition.closeLabel(), definition.modal(), definition.dismissed(), id);
        }

        private void openManagedPopover(UiKey source, Function<Runnable, MenuPanel> create,
                                        Component closeLabel, boolean modal, FloatingMenuCommand dismissed, UUID owner) {
            requirePrimaryThread("openPopover");
            Session session = handleSession(playerId,id);
            Player player = Bukkit.getPlayer(playerId);
            if (session == null || !session.id.equals(id) || player == null || session.state != FloatingMenuState.ACTIVE)
                throw new IllegalStateException("Cannot open a popover from an inactive menu");
            if (session.mount != null) throw new IllegalStateException("Open a foreground child for world panel details or editors");
            if (session.workspace != null && (!session.workspace.allowed(owner) || !owner.equals(session.workspace.focused())))
                throw new IllegalStateException("Attached menus require their focused, unblocked owner");
            disposePopoverPanel(session);
            session.popoverOwner = owner;
            session.popoverPanel = new MenuPopoverPanel(session.definition.screenId(), source, closeLabel, selected -> execute(() -> {
                if (active(session) && session.popoverPanel == selected && selected.active())
                    update(session.definition);
            }), modal, dismissed);
            var selection = session.popoverPanel;
            try {
                selection.initialize(java.util.Objects.requireNonNull(create));
                update(session.requestedScene().toBuilder().popover(null).build());
                if (session.popoverPanel == selection) selection.attach(session.workspace == null ? this : session.workspace.handle(owner));
            } catch (RuntimeException error) {
                disposePopoverPanel(session);
                throw error;
            }
        }

        @Override
        public void closePopover() {
            requirePrimaryThread("closePopover");
            Session session = handleSession(playerId,id);
            Player player = Bukkit.getPlayer(playerId);
            if (session != null && session.id.equals(id) && player != null
                    && (session.popoverOwner == null || id.equals(session.popoverOwner))) dismissPopover(session, player);
        }

        @Override
        public void closePopover(MenuPopover expected) {
            requirePrimaryThread("closePopover");
            Session session = handleSession(playerId,id);
            Player player = Bukkit.getPlayer(playerId);
            if (session != null && session.id.equals(id) && player != null
                    && (session.popoverOwner == null || id.equals(session.popoverOwner)) && expected.sameScope(session.requestedPopover()))
                dismissPopover(session, player);
        }

        @Override
        public void back() {
            if (!Bukkit.isPrimaryThread()) {
                execute(this::back);
                return;
            }
            Session session = handleSession(playerId,id);
            Player player = Bukkit.getPlayer(playerId);
            if (session == null || !session.id.equals(id) || player == null) return;
            if (session.mount != null) { closeMounted(session,FloatingMenuCloseReason.BACK); return; }
            if (inputs.active(playerId)) { inputs.invalidate(playerId); session.inputGate.consume(); return; }
            if (dismissPopover(session, player)) return;
            if (session.workspace != null && !session.workspace.focused().equals(session.id)) { session.workspace.handle(session.workspace.focused()).back(); return; }
            if (!session.ancestors.isEmpty()) {
                int last = session.ancestors.size() - 1;
                Frame parent = session.ancestors.get(last);
                // Parent definitions are snapshots. Revalidate live state before
                // resuming so a language or status change cannot flash stale UI.
                FloatingMenuService.this.refreshFrameDefinition(session, parent, player);
                if (!active(session)) return;
                FloatingMenuService.this.openConfigured(player, parent.id, parent.definition,
                        new ArrayList<>(session.ancestors.subList(0, last)),
                        false, true, FloatingMenuCloseReason.BACK);
            } else {
                session.workspace.requestClose(session.id,FloatingMenuCloseReason.BACK);
            }
        }

        @Override
        public void close() {
            if (!Bukkit.isPrimaryThread()) {
                execute(this::close);
                return;
            }
            Session session = handleSession(playerId,id);
            Player player = Bukkit.getPlayer(playerId);
            if (session != null && session.id.equals(id) && player != null) {
                if (session.mount != null) closeMounted(session,FloatingMenuCloseReason.USER);
                else if (session.workspace != null) session.workspace.requestClose(session.id, FloatingMenuCloseReason.USER);
                else FloatingMenuService.this.close(player);
            } else if (session != null) {
                Frame frame = session.ancestor(id);
                if (frame != null) {
                    session.ancestors.remove(frame);
                    frame.presentation.clearMeasurements();
                    if (player != null) notifyLifecycle(frame.definition, player, this,
                            FloatingMenuState.SUSPENDED, FloatingMenuState.CLOSED,
                            FloatingMenuCloseReason.USER);
                }
            }
        }

        @Override
        public void feedback(Component message, FloatingMenuFeedbackKind kind) {
            if (!Bukkit.isPrimaryThread()) {
                execute(() -> feedback(message, kind));
                return;
            }
            Player player = Bukkit.getPlayer(playerId);
            if (player == null || state() != FloatingMenuState.ACTIVE) return;
            player.sendActionBar(message.colorIfAbsent(kind.color()));
            sounds.play(player,0.45F,kind.pitch());
        }
    }

    private static final class Button {
        private final String id;
        private int index;
        private final int textId;
        private final int visualId;
        private int hitboxId;
        private final int surfaceId;
        private final UUID textUuid = UUID.randomUUID();
        private final UUID visualUuid = UUID.randomUUID();
        private final UUID hitboxUuid = UUID.randomUUID();
        private final UUID surfaceUuid = UUID.randomUUID();
        private final boolean block;
        private final boolean textOnly;
        private UiPointerBehavior pointerBehavior;
        private boolean controlSurface;
        private boolean spawned;
        private boolean surfaceSpawned;
        private final FloatingMenuElementStyle style;
        private final UiLength modelSize;
        private ItemStack item;
        private Component label;
        private FloatingMenuNodeSizing.Measurement measurement;
        private FloatingMenuDecoration.Alignment alignment;
        private boolean selected;
        private boolean enabled;
        private boolean keepAccessible;
        private final MenuTransition appear = new MenuTransition(1);
        private final MenuTransition hover = new MenuTransition(0);
        private final MenuTransition press = new MenuTransition(0);
        private double appearProgress = 1.0;
        private double hoverProgress;
        private double pressProgress;
        private boolean layoutInitialized;
        private final MenuMetadataState metadata = new MenuMetadataState();
        private double revealProgress;
        private final MenuPoseTransition layoutTransition = new MenuPoseTransition();
        private FloatingMenuPose renderedPose = FloatingMenuPose.ORIGIN;
        private MenuSurfaceAttachment.Surface surface;
        private MenuInteractionProxy.Bounds interactionProxy;
        private boolean layoutMotionChanged;
        private boolean motionChanged;
        private boolean sharedTransition;

        private Button(Player player, MenuScene.Entry entry, int index, SceneGeometry geometry) {
            this.id = entry.id();
            this.index = index;

            this.textId = allocateEntityId(player);
            this.visualId = allocateEntityId(player);
            this.surfaceId = allocateEntityId(player);
            this.style = entry.style();
            this.modelSize = entry.modelSize();
            this.block = style == FloatingMenuElementStyle.BLOCK;
            this.textOnly = style == FloatingMenuElementStyle.TEXT;
            update(entry, geometry);
        }

        private void collectDisplays(List<Integer> ids) {
            ids.add(textId);
            if (surfaceSpawned) ids.add(surfaceId);
            if (!textOnly) ids.add(visualId);
        }

        private void update(MenuScene.Entry entry, SceneGeometry geometry) {
            this.item = entry.item();
            this.pointerBehavior = entry.pointerBehavior();
            this.controlSurface = controlSurface(geometry, entry);
            this.label = geometry.labels().get(entry.id());
            this.measurement = geometry.measurements().get(entry.id());
            this.alignment = entry.alignment();
            this.selected = entry.selected();
            this.enabled = entry.enabled();
            this.keepAccessible = entry.keepAccessible();
        }

        private void initializeLayout(FloatingMenuPose pose, long tick) {
            if (!pose.equals(renderedPose)) surface = null;
            layoutTransition.snap(pose, tick);
            renderedPose = pose;
            layoutInitialized = true;
        }

        private FloatingMenuPose currentPose() { return renderedPose; }

        private boolean approachLayout(FloatingMenuPose target, long tick, int ticks, FloatingMenuEasing easing,
                                       boolean circular, boolean continuousOrbit) {
            if (!layoutInitialized) { initializeLayout(target, tick); return true; }
            FloatingMenuPose previous = renderedPose;
            if (circular && !continuousOrbit && !FloatingMenuMotion.localRingTransition(previous.point(), target.point())) {
                initializeLayout(target, tick);
                appearProgress = 0;
                appear.snap(0, tick);
                return true;
            }
            renderedPose = layoutTransition.advance(target, tick, ticks, easing, continuousOrbit ? MenuPoseTransition.Path.ORBIT
                    : circular ? MenuPoseTransition.Path.RING : MenuPoseTransition.Path.LINEAR);
            return !previous.equals(renderedPose);
        }
    }

    private static final class Decoration {
        private FloatingMenuDecoration definition;
        private boolean spawned;
        private final int entityId;
        private final UUID uuid = UUID.randomUUID();
        private final double phaseOffset;
        private final MenuTransition appear = new MenuTransition(1);
        private double appearProgress = 1.0;
        private final MenuPoseTransition layoutTransition = new MenuPoseTransition();
        private FloatingMenuPose renderedPose = FloatingMenuPose.ORIGIN;
        private Location lastSentLocation;
        private float lastSentYaw;
        private float lastSentPitch;
        private final MenuMetadataState metadata = new MenuMetadataState();
        private boolean interfaceOccluded;
        private double lastReveal = -1;
        private UiRotation visualRotation = UiRotation.IDENTITY;
        private MenuRangeRenderer.Paint rangePaint;
        private MenuIconRenderer.Paint iconPaint;

        private Decoration(Player player, FloatingMenuDecoration definition, FloatingMenuPose projected, long tick) {
            this.definition = definition;
            this.entityId = allocateEntityId(player);
            this.phaseOffset = Math.floorMod(definition.id().hashCode(), 360);
            if (projected != null) initializeLayout(projected, tick);
        }

        private void initializeLayout(FloatingMenuPose pose, long tick) {
            layoutTransition.snap(pose, tick);
            renderedPose = pose;
        }

        private void updateDefinition(FloatingMenuDecoration next, FloatingMenuPose projected, long tick) {
            boolean wasLocal = definition.placement() instanceof FloatingMenuPlacement.Local;
            boolean contentChanged = !definition.content().equals(next.content());
            if (contentChanged || definition.worldAnchored() != next.worldAnchored()) metadata.invalidate();
            if (contentChanged) { iconPaint = null; rangePaint = null; }
            this.definition = next;
            if (!wasLocal && next.placement() instanceof FloatingMenuPlacement.Local) {
                initializeLayout(projected, tick);
            }
        }

        private void approachLayout(FloatingMenuPose target, long tick, int ticks, FloatingMenuEasing easing) {
            renderedPose = layoutTransition.advance(target, tick, ticks, easing, MenuPoseTransition.Path.LINEAR);
        }

        private boolean shouldTeleport(Location location, float yaw, float pitch) {
            if (lastSentLocation != null
                    && lastSentLocation.getWorld() == location.getWorld()
                    && lastSentLocation.distanceSquared(location) <= 1.0E-12
                    && Math.abs(lastSentYaw - yaw) <= 1.0E-5F
                    && Math.abs(lastSentPitch - pitch) <= 1.0E-5F) {
                return false;
            }
            lastSentLocation = location.clone();
            lastSentYaw = yaw;
            lastSentPitch = pitch;
            return true;
        }
    }

    private record LayoutUpdate(MenuScene authored, SceneGeometry geometry, FloatingMenuPreferences preferences,
                                MenuAnchorView view, UiTransform windowPosition) { }

    private record PendingLayout(LayoutUpdate update, MenuPresentation.Placement placement) {
        private MenuAnchorView view(Player player) {
            return update.view() != null && placement.mode().followsPosition()
                    ? MenuAnchorView.capture(player, update.geometry().definition()) : update.view();
        }
    }

    private static final class Session implements MenuWorldPanels.View {
        private record AnchorWork(MenuSpaceRefits.Ticket<MenuPresentation.Fit> ticket, MenuPresentation.Placement placement,
                                  long revision, boolean recovering) { }
        private record PopoverTarget(UiVector3 eye, MenuSurfaceAttachment.Placement attachment,
                                     FloatingMenuAnchorResolver.SceneBounds bounds, double scale) {
            private boolean near(PopoverTarget next) {
                var viewerMotion = eye.subtract(next.eye());
                var attachmentMotion = attachment.center().subtract(next.attachment().center());
                return viewerMotion.dot(viewerMotion) <= .75 * .75 && attachmentMotion.dot(attachmentMotion) <= .75 * .75;
            }
        }
        private boolean imageSupport;
        private final MenuPopoverAttachment popoverAttachment = new MenuPopoverAttachment();
        private final MenuExitVisuals exits = new MenuExitVisuals();
        private final int popoverHitboxId;
        private final UUID popoverHitboxUuid = UUID.randomUUID();
        private MenuInteractionProxy.Bounds popoverCatcher;
        private MenuPopoverPanel popoverPanel;
        private final UUID id;
        private final UUID playerId;
        private Location origin;
        private Location openedAt;
        private Location anchorView;
        private Location anchorPlayerPosition;
        private InertialMenuAnchor inertialAnchor;
        private double anchorEyeHeight;
        private Vector requestedForward;
        private Vector right;
        private Vector up = new Vector(0, 1, 0);
        private UiRotation orientation = UiRotation.IDENTITY;
        private MenuWorldPanels.Mount mount;
        private boolean hostPaused;
        private Vector forward;
        private float presentationYaw;
        private double spatialScale;
        private double anchorDistance;
        private FloatingMenuPreferences preferences;
        private FloatingMenuFraming interactionFraming;
        private final MenuPresentation presentation;
        private final List<Button> buttons;
        private final List<Decoration> decorations;
        private Map<String, Map<FloatingMenuInteraction, FloatingMenuAction>> actions;
        private Map<String, FloatingMenuFocusAction> focusActions;
        private FloatingMenuAnimation animation;
        private final MenuTransition reveal = new MenuTransition(0);
        private FloatingMenuFeedback feedback;
        private FloatingMenuAppearance appearance;
        private MenuScene definition;
        private MenuScene authored;
        private MenuWorkspaceSession workspace;
        private WindowMove windowMove;
        private UiTransform blockedWindowPosition;
        private UiTransform windowPlacementView;
        private UUID popoverOwner;
        private Object refreshRevision;
        private SceneGeometry layoutSnapshot;
        private final List<Frame> ancestors;
        private final int titleId;
        private final UUID titleUuid = UUID.randomUUID();
        private boolean titleSpawned;
        private final MenuMetadataState titleMetadata = new MenuMetadataState();
        private FloatingMenuState state = FloatingMenuState.OPENING;
        private int age;
        private final MenuPressFeedback pressFeedback = new MenuPressFeedback();
        private String pointedId;
        private long totalTicks;
        private boolean layoutDirty = true;
        private boolean anchorMoved;
        private boolean spaceDirty;
        private long nextSpaceCheck;
        private int failedSpaceChecks;
        private long placementRevision;
        private PendingLayout pendingLayout;
        private MenuSpaceRefits.Pose verifiedPose;
        private MenuTiming firstFrame;
        private final MenuSpaceRefits refits;
        private MenuPresentation.Placement placement;
        private boolean placementReady;
        private AnchorWork anchorWork;
        private MenuSpaceRefits.Pose exhaustedSpace;
        private MenuSpaceRefits.Evidence geometryEvidence;
        private MenuSpaceRefits.Evidence popoverEvidence;
        private MenuSpaceRefits.Ticket<Double> popoverWork;
        private PopoverTarget popoverTarget;
        private FloatingMenuAnchorResolver.SceneBounds popoverBounds;
        private BoundingBox popoverLocalEnvelope;
        private MenuSpaceRefits.Evidence motionEvidence;
        private Map<UiKey, MenuSharedElements.Source> sharedSources = Map.of();
        private boolean occluded;
        private boolean popoverOccluded;
        private boolean publishedPopoverOccluded;
        private final MenuLayoutMotion layoutMotion = new MenuLayoutMotion();
        private final MenuWindowObserver windows = new MenuWindowObserver();
        private boolean obstructed() { return occluded || hostPaused || workspace != null && workspace.paused(); }
        private boolean layerVisible(String id) { return !popoverOccluded || !MenuPopover.owns(id); }
        private boolean visualsSpawned;
        private boolean presented;
        private long lastHoverSoundAt;
        private final MenuInputGate inputGate;
        private FloatingMenuCloseReason closeReason;

        private FloatingMenuFieldOfView fieldOfView() { return mount == null ? preferences.fieldOfView() : FloatingMenuFieldOfView.DEFAULT; }

        @Override public UUID id() { return id; }
        @Override public UUID viewerId() { return playerId; }
        @Override public int liveEntities() { return layoutSnapshot.entityCount() + exits.size(); }

        private int feedbackTicks() { return preferences.reducedMotion() ? 0 : animation.pressTicks(); }

        private void selectPress(String elementId) {
            if (!pressFeedback.pressed(elementId)) clearPressFeedback();
            if (elementId == null) return;
            pressFeedback.select(elementId, totalTicks, animation.pressTicks());
            Button button = button(elementId);
            if (button != null) button.press.to(1, totalTicks, feedbackTicks(), FloatingMenuEasing.CUBIC_OUT);
        }

        private void releasePress(String elementId) {
            Button button = button(elementId);
            if (button != null) button.press.to(0, totalTicks, feedbackTicks(), FloatingMenuEasing.CUBIC_OUT);
        }

        private void clearPressFeedback() {
            releasePress(pressFeedback.elementId());
            pressFeedback.clear();
        }

        private Session(Player player, List<Button> buttons, List<Decoration> decorations, UUID id,
                        Map<String, Map<FloatingMenuInteraction, FloatingMenuAction>> actions,
                        Map<String, FloatingMenuFocusAction> focusActions,
                        FloatingMenuAnimation animation, FloatingMenuFeedback feedback,
                        FloatingMenuAppearance appearance,
                        MenuScene definition, SceneGeometry layoutSnapshot, MenuPresentation presentation,
                        List<Frame> ancestors,
                        FloatingMenuPreferences preferences, MenuAnchorView view,
                        Optional<FloatingMenuAnchorResolver.Anchor> preparedAnchor, MenuWorldPanels.Mount mount,
                        MenuInputGate inputGate, MenuSpaceRefits refits) {
            this.id = id;
            this.mount = mount;
            this.inputGate = inputGate;
            this.refits = refits;
            this.playerId = player.getUniqueId();
            this.popoverHitboxId = allocateEntityId(player);
            this.preferences = preferences;
            this.titleId = allocateEntityId(player);
            this.definition = definition;
            this.authored = definition;
            this.presentation = presentation;
            captureAnchorView(player, view);
            applyAnchor(preparedAnchor, definition, layoutSnapshot);
            this.buttons = buttons;
            this.decorations = decorations;
            this.actions = Map.copyOf(actions);
            this.focusActions = Map.copyOf(focusActions);
            this.animation = preferences.reducedMotion() ? animation.reduced() : animation;
            this.reveal.to(1, 0, this.animation.openingTicks(), this.animation.openingEasing());
            this.feedback = feedback;
            this.appearance = appearance;
            this.refreshRevision = definition.refresh().revision(player);
            this.layoutSnapshot = layoutSnapshot;
            this.ancestors = new ArrayList<>(ancestors);
            if (mount == null) stagePlacement();
            prepareLayout();
        }

        private void captureAnchorView(Player player) {
            captureAnchorView(player, MenuAnchorView.capture(player, definition));
        }

        private void captureAnchorView(Player player, MenuAnchorView view) {
            this.anchorPlayerPosition = view.playerPosition().clone();
            this.openedAt = view.eye().clone();
            this.anchorEyeHeight = view.eyeHeight();
            this.anchorView = view.readingEye().clone();
            this.inertialAnchor = definition.anchorMode() == FloatingMenuAnchorMode.INERTIAL_TOOLBAR
                    ? new InertialMenuAnchor(player.getYaw()) : null;
            this.requestedForward = view.forward().clone();
        }

        private void followHead(Player player, boolean engaged) {
            double previous = inertialAnchor.yaw();
            double next = inertialAnchor.step(player.getYaw(), engaged, preferences.reducedMotion());
            double difference = next - previous;
            if (Math.abs(difference) < 1e-5) return;
            double radians = -Math.toRadians(difference);
            requestedForward.rotateAroundY(radians);
            anchorView.setYaw((float) next);
            spaceDirty = true;
        }

        private boolean synchronizeViewpoint(Player player) {
            if (mount != null) return false;
            double nextEyeHeight = definition.viewpoint().eyeHeight(player);
            if (Math.abs(nextEyeHeight - anchorEyeHeight) < 1.0E-6) return false;
            anchorView.add(0.0, nextEyeHeight - anchorEyeHeight, 0.0);
            anchorEyeHeight = nextEyeHeight;
            return true;
        }

        private void stagePlacement() {
            var next = presentation.placement(layoutSnapshot, preferences, false);
            if (next.sameTarget(placement)) {
                if (!occluded) updateInteractionFraming(definition, layoutSnapshot);
                return;
            }
            cancelAnchorWork();
            placement = next;
            placementReady = false;
            spaceDirty = true;
            occluded = true;
        }

        private void finishFirstFrame(String outcome) {
            MenuTiming.finish(firstFrame, outcome, 0);
            firstFrame = null;
        }

        private MenuScene requestedScene() { return pendingLayout == null ? authored : pendingLayout.update().authored(); }

        private MenuPopover requestedPopover() {
            return pendingLayout == null ? definition.popover() : pendingLayout.update().geometry().definition().popover();
        }

        private MenuSpaceRefits.Pose spacePose(Player player, PendingLayout pending, MenuAnchorView view) {
            if (view != null) return new MenuSpaceRefits.Pose(view.readingEye().clone(), view.forward().clone());
            var eye = anchorView.clone();
            if (pending != null) eye.add(0, pending.placement().viewpoint().eyeHeight(player) - anchorEyeHeight, 0);
            return new MenuSpaceRefits.Pose(eye, requestedForward.clone());
        }

        private void spaceCheckAfter(boolean fitted, boolean initial) {
            if (fitted) {
                failedSpaceChecks = 0;
                nextSpaceCheck = totalTicks + (initial ? 2 + Math.floorMod(id.hashCode(), 3) : 4);
            } else {
                nextSpaceCheck = totalTicks + (4L << failedSpaceChecks);
                failedSpaceChecks = Math.min(2, failedSpaceChecks + 1);
            }
        }

        private void cancelAnchorWork() {
            refits.cancel(anchorWork == null ? null : anchorWork.ticket());
            anchorWork = null;
            exhaustedSpace = null;
            placementRevision++;
        }

        private void discardPendingLayout() {
            if (pendingLayout == null) return;
            pendingLayout = null;
            cancelAnchorWork();
        }

        private void cancelPopover() {
            refits.cancel(popoverWork);
            popoverWork = null;
            popoverTarget = null;
        }

        private void cancelSpace() {
            cancelAnchorWork();
            pendingLayout = null;
            verifiedPose = null;
            geometryEvidence = null;
            motionEvidence = null;
            popoverEvidence = null;
            cancelPopover();
        }

        private void invalidateSpace(Location changed) {
            if (popoverEvidence != null && popoverEvidence.invalidate(changed)) {
                cancelPopover();
                popoverEvidence = null;
                popoverAttachment.invalidateWorld();
            }
            if (geometryEvidence != null && geometryEvidence.invalidate(changed)) {
                geometryEvidence = null;
                spaceDirty = true;
            }
        }

        private MenuSpaceRefits.Evidence freshGeometry() {
            return geometryEvidence != null && geometryEvidence.fresh(refits.tick()) ? geometryEvidence : null;
        }

        private void applyAnchor(Optional<FloatingMenuAnchorResolver.Anchor> planned, MenuScene definition,
                                 SceneGeometry layoutSnapshot) {
            if (planned.isEmpty()) {
                occluded = true;
                if (origin == null) {
                    forward = requestedForward.clone().normalize();
                    right = new Vector(-forward.getZ(), 0, forward.getX());
                    origin = anchorView.clone().add(forward.clone().multiply(MenuViewportLayout.distance(preferences.fieldOfView())));
                    spatialScale = 1;
                    anchorDistance = MenuViewportLayout.distance(preferences.fieldOfView());
                    interactionFraming = definition.framing();
                    presentationYaw = (float) Math.toDegrees(Math.atan2(forward.getX(), -forward.getZ()));
                    orientation = UiRotation.degrees(presentationYaw, 0, 0);
                }
                return;
            }
            FloatingMenuAnchorResolver.Anchor anchor = planned.orElseThrow();
            occluded = false;
            anchorMoved |= origin == null || origin.distanceSquared(anchor.origin()) > 1.0E-12
                    || Math.abs(spatialScale - anchor.spatialScale()) > 1.0E-8
                    || forward.distanceSquared(anchor.forward()) > 1.0E-12 || right.distanceSquared(anchor.right()) > 1.0E-12;
            this.forward = anchor.forward();
            this.right = anchor.right();
            this.presentationYaw = (float) Math.toDegrees(
                    Math.atan2(forward.getX(), -forward.getZ()));
            this.origin = anchor.origin();
            this.spatialScale = anchor.spatialScale();
            this.orientation = mount == null ? UiRotation.degrees(presentationYaw,0,0) : mount.surface().rotation();
            var localUp = orientation.apply(new UiVector3(0,1,0));
            this.up = new Vector(localUp.right(),localUp.up(),localUp.forward());
            this.anchorDistance = anchor.distance();
            this.spaceDirty = false;
            updateInteractionFraming(definition, layoutSnapshot);
        }

        private void updateInteractionFraming(MenuScene definition,
                                              SceneGeometry layoutSnapshot) {
            if (definition.spatialFrame().viewerCentered()) {
                this.interactionFraming = definition.framing();
                return;
            }
            FloatingMenuAnchorResolver.SceneBounds sceneBounds =
                    layoutSnapshot.bounds();
            updateInteractionFraming(sceneBounds);
        }

        private void updateInteractionFraming(
                FloatingMenuAnchorResolver.SceneBounds sceneBounds) {
            this.interactionFraming = sceneBounds.interactionFraming(
                    anchorDistance, spatialScale);
        }

        private static Session create(Player player, UUID id, MenuScene requested,
                                      List<Frame> ancestors,
                                      FloatingMenuPreferences preferences, MenuPresentation presentation, MenuWorldPanels.Mount mount,
                                      MenuInputGate inputGate, MenuSpaceRefits refits) {
            double textScale = preferences.typographyFactor();
            MenuAnchorView view = MenuAnchorView.capture(player, requested);
            var prepared = mount == null ? new MenuPresentation.Frame(presentation.measure(requested, preferences, false, (scene, _) -> scene), Optional.empty())
                    : MenuWorldPresentation.prepare(presentation,mount.surface(),requested,textScale,preferences.theme(),MenuEntityBudget.LIMIT);
            SceneGeometry layoutSnapshot = prepared.geometry();
            MenuScene definition = layoutSnapshot.definition();
            List<Button> buttons = new ArrayList<>();
            List<Decoration> decorations = new ArrayList<>();
            Map<String, Map<FloatingMenuInteraction, FloatingMenuAction>> actions = new HashMap<>();
            Map<String, FloatingMenuFocusAction> focusActions = new HashMap<>();
            int index = 0;
            for (MenuScene.Entry entry : definition.entries().values()) {
                Button button = new Button(player, entry, index, layoutSnapshot);
                buttons.add(button);
                index++;
                actions.put(entry.id(), entry.triggers());
                if (entry.enabled() && entry.focusAction() != null) focusActions.put(entry.id(), entry.focusAction());
            }
            for (FloatingMenuDecoration decoration : layoutSnapshot.decorations(definition).values()) {
                decorations.add(new Decoration(player, decoration, decorationPose(decoration, layoutSnapshot,
                        mount == null ? preferences.fieldOfView() : FloatingMenuFieldOfView.DEFAULT), 0));
            }
            return new Session(player, buttons, decorations, id, actions,
                    focusActions,
                    definition.animation(), definition.feedback(), definition.appearance(),
                    definition, layoutSnapshot, presentation, ancestors, preferences, view, prepared.anchor(), mount, inputGate, refits);
        }

        private Location position(Button button) {
            return origin.clone()
                    .add(right.clone().multiply(button.renderedPose.right() * spatialScale))
                    .add(up.clone().multiply(button.renderedPose.up() * spatialScale))
                    .add(forward.clone().multiply(-button.renderedPose.forward() * spatialScale));
        }

        private Location position(FloatingMenuPose pose) {
            return origin.clone().add(right.clone().multiply(pose.right() * spatialScale))
                    .add(up.clone().multiply(pose.up() * spatialScale))
                    .add(forward.clone().multiply(-pose.forward() * spatialScale));
        }

        private List<MenuSurfaceAttachment.Surface> tooltipSurfaces() {
            var result = new ArrayList<>(baseTooltipSurfaces());
            if (!popoverOccluded && layoutSnapshot.popover() != null) for (var surface : layoutSnapshot.popover().content().bounds().surfaces())
                result.add(worldSurface(new FloatingMenuAnchorResolver.Surface(popoverPose(surface.pose()), surface.size(), surface.depth())));
            return List.copyOf(result);
        }

        private List<MenuSurfaceAttachment.Surface> baseTooltipSurfaces() {
            return layoutSnapshot.bounds().surfaces().stream().map(this::worldSurface).toList();
        }

        private MenuSurfaceAttachment.Surface worldSurface(FloatingMenuAnchorResolver.Surface surface) {
            var pose = surface.pose();
            return new MenuSurfaceAttachment.Surface(MenuSurfaceAttachment.point(position(pose).toVector()),
                    orientation.compose(pose.rotation()),
                    surface.size(), spatialScale * pose.scale(), surface.depth());
        }

        private Location position(Decoration decoration) {
            if (decoration.definition.placement() instanceof FloatingMenuPlacement.World world) {
                Location location = world.location();
                if (!origin.getWorld().equals(location.getWorld())) {
                    throw new IllegalStateException("World decoration is not in the menu viewer's world");
                }
                return location;
            }
            return origin.clone()
                    .add(right.clone().multiply(decoration.renderedPose.right() * spatialScale))
                    .add(up.clone().multiply(decoration.renderedPose.up() * spatialScale))
                    .add(forward.clone().multiply(-decoration.renderedPose.forward() * spatialScale));
        }

        private FloatingMenuPose layoutPose(Button button) {
            FloatingMenuPose pose = layoutSnapshot.poses().get(button.id);
            if (pose == null) throw new IllegalStateException("Missing layout pose for " + button.id);
            return MenuPopover.owns(button.id) ? popoverPose(pose) : pose;
        }

        private boolean directLayout(Button button) {
            return windowMove != null || mount != null || preferences.reducedMotion() || !button.sharedTransition && (definition.spatialFrame() == FloatingMenuSpatialFrame.FRONT_ARC
                    || layoutSnapshot.transformedContents().contains(button.id));
        }

        private boolean directLayout(Decoration decoration) {
            return windowMove != null || mount != null || MenuPopover.owns(decoration.definition.id()) || preferences.reducedMotion() || definition.spatialFrame().viewerCentered()
                    || decoration.definition.transition() == FloatingMenuDecoration.Transition.TRACKING;
        }

        /** Publish rigid content and its background at the same pose before sending new metadata. */
        private void prepareLayout() {
            prepareLayoutMotion();
            for (Button button : buttons) if (!MenuPopover.owns(button.id)) {
                if (!button.layoutInitialized || directLayout(button)) button.initializeLayout(layoutPose(button), totalTicks);
            }
            preparePopover();
            for (Button button : buttons) if (MenuPopover.owns(button.id)) {
                if (!button.layoutInitialized || directLayout(button)) button.initializeLayout(layoutPose(button), totalTicks);
            }
            for (Decoration decoration : decorations) {
                if (decoration.definition.placement() instanceof FloatingMenuPlacement.Local && directLayout(decoration)) {
                    var pose = decorationPose(decoration.definition, layoutSnapshot, fieldOfView());
                    decoration.initializeLayout(MenuPopover.owns(decoration.definition.id()) ? popoverPose(pose) : pose, totalTicks);
                }
            }
        }

        /** The target is already fitted; unsafe remaining motion adopts that target without moving the reading frame. */
        private void prepareLayoutMotion() {
            if (mount != null || occluded) return;
            var player = Bukkit.getPlayer(playerId);
            if (player == null) return;
            var anchor = new FloatingMenuAnchorResolver.Anchor(origin, forward, right, spatialScale, anchorDistance, 0);
            var eye = player.getEyeLocation();
            var evidence = freshGeometry();
            if (motionEvidence != evidence) {
                motionEvidence = evidence;
                layoutMotion.clear();
            }
            if (layoutMotion.permitsClear(layoutSnapshot, eye, anchor, 0, this::layoutMoves, bounds -> {
                if (evidence == null) return false;
                var detached = new FloatingMenuAnchorResolver.Anchor(new Location(null,
                        origin.getX() - eye.getX(), origin.getY() - eye.getY(), origin.getZ() - eye.getZ()),
                        forward, right, spatialScale, anchorDistance, 0);
                return evidence.clear(eye, FloatingMenuAnchorResolver.samplingBounds(detached, bounds));
            })) return;
            boolean changed = false;
            for (var button : buttons) if (!MenuPopover.owns(button.id)) {
                var target = layoutPose(button);
                if (!button.currentPose().equals(target)) { button.surface = null; changed = true; }
                button.initializeLayout(target, totalTicks);
                button.sharedTransition = false;
            }
            for (var decoration : decorations) if (decoration.definition.placement() instanceof FloatingMenuPlacement.Local
                    && !MenuPopover.owns(decoration.definition.id())) {
                var target = decorationPose(decoration.definition, layoutSnapshot, fieldOfView());
                changed |= !decoration.renderedPose.equals(target);
                decoration.initializeLayout(target, totalTicks);
            }
            layoutDirty |= changed;
        }

        private List<MenuLayoutMotion.Move> layoutMoves() {
            var moves = new ArrayList<MenuLayoutMotion.Move>();
            var path = definition.spatialFrame() == FloatingMenuSpatialFrame.AROUND_VIEWER ? MenuPoseTransition.Path.ORBIT
                    : definition.spatialFrame().viewerCentered() ? MenuPoseTransition.Path.RING : MenuPoseTransition.Path.LINEAR;
            for (var button : buttons) if (button.layoutInitialized && !directLayout(button)) {
                var size = layoutSnapshot.sizes().get(button.id);
                appendMoves(moves, button.layoutTransition, button.currentPose(), layoutPose(button),
                        new FloatingMenuSize(size.width() + .16, size.height() + .16),
                        FloatingMenuNodeGeometry.surfaceDepth(button.style, button.modelSize), path);
            }
            for (var decoration : decorations) if (decoration.definition.placement() instanceof FloatingMenuPlacement.Local && !directLayout(decoration)) {
                var target = decorationPose(decoration.definition, layoutSnapshot, fieldOfView());
                var surface = FloatingMenuAnchorResolver.decorationSurface(decoration.definition, target, preferences.typographyFactor());
                appendMoves(moves, decoration.layoutTransition, decoration.renderedPose, target, surface.size(), surface.depth(), MenuPoseTransition.Path.LINEAR);
            }
            return List.copyOf(moves);
        }

        private void appendMoves(List<MenuLayoutMotion.Move> moves, MenuPoseTransition transition, FloatingMenuPose rendered,
                                 FloatingMenuPose target, FloatingMenuSize size, double depth, MenuPoseTransition.Path path) {
            var sampled = transition.sample(totalTicks);
            if (!rendered.equals(sampled)) moves.add(new MenuLayoutMotion.Move(rendered, sampled, size, depth, transition.path()));
            if (!sampled.equals(target)) moves.add(new MenuLayoutMotion.Move(sampled, target, size, depth, path));
        }

        private MenuSurfaceAttachment.Surface nodeSurface(Button button) {
            return nodeSurface(button, button.hoverProgress, button.pressProgress);
        }

        private MenuSurfaceAttachment.Surface nodeSurface(Button button, double hover, double press) {
            var pose = button.layoutInitialized ? button.currentPose() : layoutSnapshot.poses().get(button.id);
            return MenuNodeSurface.sample(pose, position(pose).toVector(), orientation, spatialScale,
                    layoutSnapshot.sizes().get(button.id), animation,
                    new MenuNodeSurface.Feedback(hover, press, button.revealProgress, preferences.reducedMotion()));
        }

        private void preparePopover() {
            if (state == FloatingMenuState.CLOSING) return;
            var geometry = layoutSnapshot.popover();
            if (geometry == null) {
                popoverAttachment.reset();
                popoverOccluded = false;
                cancelPopover();
                popoverEvidence = null;
                popoverBounds = null;
                popoverLocalEnvelope = null;
                return;
            }
            if (occluded || hostPaused || workspace != null && workspace.paused()) {
                popoverOccluded = false; cancelPopover(); popoverAttachment.invalidateWorld(); return;
            }
            var source = button(geometry.sourceId());
            var player = Bukkit.getPlayer(playerId);
            if (source == null || player == null) { popoverOccluded = true; cancelPopover(); return; }
            // Pointer feedback may disappear while a fit is pending. Keep it out of the
            // attachment so losing and regaining hover cannot keep restarting verification.
            var surface = nodeSurface(source, 0, 0);
            var size = geometry.size();
            Location eye = player.getEyeLocation();
            var bounds = geometry.content().bounds();
            if (!bounds.equals(popoverBounds)) {
                cancelPopover();
                popoverBounds = bounds;
                popoverLocalEnvelope = MenuPopoverWorldPlacement.localEnvelope(bounds);
                popoverAttachment.invalidateWorld();
            }
            popoverAttachment.update(eye, source.id, surface,
                    new FloatingMenuSize(size.width() * spatialScale, size.height() * spatialScale), preferences.fieldOfView(), baseTooltipSurfaces(),
                    totalTicks / 8, (attachment, readingScale) -> size.width() == 0 || size.height() == 0 ? 1
                            : fitPopover(eye, new PopoverTarget(MenuSurfaceAttachment.point(eye.toVector()), attachment, bounds,
                                    spatialScale * geometry.relativeScale() * readingScale)));
            popoverOccluded = popoverAttachment.blocked();
        }

        private double fitPopover(Location eye, PopoverTarget target) {
            if (popoverWork != null) {
                var result = refits.poll(popoverWork);
                if (result != null) {
                    popoverWork = null;
                    if (result.status() == MenuSpaceRefits.Status.COMPLETE) {
                        popoverEvidence = result.evidence();
                        if (target.equals(popoverTarget)) return result.value();
                    }
                    if (result.status() == MenuSpaceRefits.Status.OUTSIDE_BUDGET && target.equals(popoverTarget)) return 0;
                }
            }
            if (MenuPopoverWorldPlacement.clear(popoverEvidence, refits.tick(), eye, target.attachment(), popoverLocalEnvelope, target.scale())
                    || MenuPopoverWorldPlacement.clear(geometryEvidence, refits.tick(), eye, target.attachment(), popoverLocalEnvelope, target.scale())) {
                cancelPopover();
                return 1;
            }
            if (popoverWork != null && popoverTarget.near(target)) return Double.NaN;
            var reuse = popoverEvidence == null ? geometryEvidence : popoverEvidence;
            var priority = target.equals(popoverTarget) && popoverAttachment.placement() != null
                    ? MenuSpaceRefits.Priority.VERIFY : MenuSpaceRefits.Priority.INTERACTIVE;
            var ticket = refits.request(new MenuSpaceRefits.Key(id, MenuSpaceRefits.Surface.POPOVER), playerId,
                    priority, new MenuSpaceRefits.Pose(eye, null), reuse, null,
                    _ -> MenuPopoverWorldPlacement.plan(target.eye(), target.attachment(), target.bounds(), target.scale()));
            if (ticket != null) {
                popoverTarget = target;
                popoverWork = ticket;
            }
            return Double.NaN;
        }

        private MenuPopoverInput popoverInput() {
            return new MenuPopoverInput(layoutSnapshot.popover().sourceId(), definition.popover().modal());
        }

        private FloatingMenuPose popoverPose(FloatingMenuPose local) {
            var placement = popoverAttachment.placement();
            if (placement == null) return local;
            double scale = layoutSnapshot.popover().relativeScale() * popoverAttachment.readingScale();
            var offset = new UiVector3(local.right(), local.up(), local.forward()).multiply(spatialScale * scale);
            Vector delta = MenuSurfaceAttachment.vector(placement.center().add(placement.rotation().apply(offset))).subtract(origin.toVector());
            var point = new FloatingMenuPoint(delta.dot(right) / spatialScale, delta.dot(up) / spatialScale, -delta.dot(forward) / spatialScale);
            var rotation = UiRotation.degrees(-presentationYaw, 0, 0).compose(placement.rotation()).compose(local.rotation());
            return FloatingMenuPose.transformed(point, rotation, local.scale() * scale);
        }

        private Optional<FloatingMenuSurfaceGeometry.Hit> popoverHit(Location eye) {
            var geometry = layoutSnapshot.popover();
            var placed = popoverAttachment.placement();
            if (geometry == null || placed == null || popoverOccluded) return Optional.empty();
            var angles = placed.rotation().angles();
            var size = geometry.size();
            double scale = spatialScale * popoverAttachment.readingScale();
            return FloatingMenuSurfaceGeometry.intersect(eye.toVector(), eye.getDirection(), MenuSurfaceAttachment.vector(placed.center()),
                    (float) angles.yaw(), (float) angles.pitch(), (float) angles.roll(), size.width() * scale, size.height() * scale, 0)
                    .filter(hit -> FloatingMenuWorldOcclusion.clearToSurface(eye, hit.distance()));
        }

        private Location headerPosition() {
            FloatingMenuPose pose = layoutSnapshot.bounds().titlePose().orElseThrow();
            double anchorDown = FloatingMenuAnchorResolver.titleSize(preferences.typographyFactor()).height() / 2;
            return origin.clone().add(up.clone().multiply((pose.up() - anchorDown) * spatialScale))
                    .add(forward.clone().multiply(-pose.forward() * spatialScale));
        }

        private Button button(String id) {
            if (id == null) return null;
            for (Button button : buttons) if (button.id.equals(id)) return button;
            return null;
        }

        private Frame ancestor(UUID id) {
            for (Frame frame : ancestors) if (frame.id.equals(id)) return frame;
            return null;
        }

        private Set<UUID> virtualEntityUuids() {
            Set<UUID> ids = new LinkedHashSet<>();
            ids.addAll(exits.uuids());
            if (layoutSnapshot.popover() != null && !popoverOccluded) ids.add(popoverHitboxUuid);
            if (definition.titleVisible()) ids.add(titleUuid);
            for (Decoration decoration : decorations) if (layerVisible(decoration.definition.id())) ids.add(decoration.uuid);
            for (Button button : buttons) {
                if (!layerVisible(button.id)) continue;
                ids.add(button.textUuid);
                if (button.controlSurface) ids.add(button.surfaceUuid);
                if (!button.textOnly) ids.add(button.visualUuid);
                // Axiom 5.5 applies the same gizmo system to Interaction entities.
                if (button.pointerBehavior == UiPointerBehavior.OPERATE) ids.add(button.hitboxUuid);
            }
            return ids;
        }
    }

    private static final class Frame {
        private final UUID id;
        private MenuScene definition;
        private Object refreshRevision;
        private final MenuPresentation presentation;

        private Frame(UUID id, MenuScene definition,
                      Object refreshRevision, MenuPresentation presentation) {
            this.id = id;
            this.definition = definition;
            this.refreshRevision = refreshRevision;
            this.presentation = presentation;
        }
    }
}
