package org.encinet.mik.feature.world.vehicle;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.entity.Player;
import org.encinet.mik.shared.i18n.Message;
import org.encinet.mik.shared.menu.FloatingMenuAnchorMode;
import org.encinet.mik.shared.menu.FloatingMenuAnimation;
import org.encinet.mik.shared.menu.MenuScene;
import org.encinet.mik.shared.menu.FloatingMenuEasing;
import org.encinet.mik.shared.menu.FloatingMenuFraming;
import org.encinet.mik.shared.menu.ui.UiNode;
import org.encinet.mik.shared.menu.ui.UiPagedLayoutPort;
import org.encinet.mik.shared.menu.ui.UiPagedPort;
import org.encinet.mik.shared.menu.ui.UiSize;
import org.encinet.mik.shared.menu.ui.UiSizing;
import org.encinet.mik.shared.menu.ui.UiTemplates;
import org.encinet.mik.shared.menu.FloatingMenuMovementPolicy;

import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.IntConsumer;

final class VehicleDashboardMenu {
    enum Page { DRIVE, GEARBOX, DETAILS, HELP }
    record View(UUID vehicle, String model, VehicleHud.Frame frame, int occupants, int seats, boolean hudVisible) { }
    @FunctionalInterface interface Text { Component get(Message message, Object... arguments); }

    static MenuScene.Builder create(View view, Page page, int index, Text text,
                                    BiConsumer<Player, VehicleControls.Action> control, Consumer<Page> navigate,
                                    IntConsumer read, BiConsumer<Player, Boolean> hud) {
        Text supplied = text;
        text = (message, arguments) -> supplied.get(message, plainArguments(arguments));
        VehicleHud.Frame frame = view.frame();
        boolean hasGearbox = frame.kind().hasGearbox();
        MenuScene.Builder menu = MenuScene.screen("vehicle-dashboard")
                .anchorMode(page == Page.DRIVE ? FloatingMenuAnchorMode.INERTIAL_TOOLBAR : FloatingMenuAnchorMode.FOLLOW_PLAYER_POSITION)
                .windowPolicy(org.encinet.mik.shared.menu.MenuWindowPolicy.TASK)
                .movementPolicy(FloatingMenuMovementPolicy.CAPTURED_INPUT)
                .framing(FloatingMenuFraming.COMFORTABLE)
                .animation(new FloatingMenuAnimation(2, 2, 2, 0.12, 0.025, 0.025, 0, 0,
                        FloatingMenuEasing.CUBIC_OUT, FloatingMenuEasing.CUBIC_OUT))
                .content(content(page, index, read));
        if (page == Page.DRIVE) menu.frontArc();
        menu.information("model", text.get(Message.VEHICLE_DASH_TITLE, view.model())).region("model");
        Message warning = switch (frame.warning()) {
            case "", "ENGINE_ON", "ENGINE_OFF" -> page == Page.DRIVE ? VehicleHud.statusMessage(frame.warning(), frame.energy().engineRunning()) : null;
            case "SHIFTING" -> hasGearbox && page == Page.GEARBOX && frame.road().shiftRemaining() > 0
                    ? null : Message.VEHICLE_STATUS_SHIFTING;
            default -> VehicleHud.statusMessage(frame.warning(), frame.energy().engineRunning());
        };
        Component status = warning == null ? null : text.get(warning);
        Message mode = hasGearbox ? frame.road().mode() == VehicleTransmission.Mode.AUTOMATIC ? Message.VEHICLE_DASH_AUTOMATIC : Message.VEHICLE_DASH_MANUAL
                : frame.assisted() ? Message.VEHICLE_DASH_ASSISTED : Message.VEHICLE_DASH_UNASSISTED;
        Message nextMode = hasGearbox ? frame.road().mode() == VehicleTransmission.Mode.AUTOMATIC ? Message.VEHICLE_DASH_MANUAL : Message.VEHICLE_DASH_AUTOMATIC
                : frame.assisted() ? Message.VEHICLE_DASH_UNASSISTED : Message.VEHICLE_DASH_ASSISTED;
        Component readings;
        if (page == Page.DETAILS) {
            addReadings(menu,
                    text.get(Message.VEHICLE_DASH_SPEED, number(frame.speed() * 3.6), number(frame.maximumSpeed() * 3.6)),
                    text.get(Message.VEHICLE_DASH_FUEL, number(frame.energy().amount()), number(frame.energy().capacity()), whole(frame.fuel() * 100)),
                    text.get(Message.VEHICLE_DASH_ENERGY, number(frame.energy().consumption() * 60),
                            number(frame.energy().enduranceSeconds() / 60), number(frame.energy().rangeKilometers(frame.speed()))),
                    text.get(Message.VEHICLE_DASH_HEALTH, whole(frame.health()), view.occupants(), view.seats()),
                    text.get(Message.VEHICLE_DASH_POSITION, number(frame.origin().coordinateX()), number(frame.origin().coordinateY()), number(frame.origin().coordinateZ())),
                    text.get(Message.VEHICLE_DASH_HEADING, whole(frame.heading())),
                    text.get(Message.VEHICLE_DASH_CONTACT, text.get(frame.grounded() || frame.floating() ? Message.VEHICLE_VALUE_ON : Message.VEHICLE_VALUE_OFF)),
                    text.get(Message.VEHICLE_DASH_RPM, whole(frame.rpm()), whole(frame.energy().redline())),
                    hasGearbox ? text.get(Message.VEHICLE_DASH_INPUT, whole(frame.throttle() * 100), whole(frame.road().brake() * 100), whole(frame.road().steering() * 100))
                            : text.get(Message.VEHICLE_DASH_THRUST, whole(frame.throttle() * 100)),
                    hasGearbox ? text.get(Message.VEHICLE_DASH_HANDBRAKE, text.get(frame.road().handbrake() ? Message.VEHICLE_VALUE_ON : Message.VEHICLE_VALUE_OFF)) : null,
                    frame.kind() == VehicleDefinition.Kind.PLANE ? text.get(Message.VEHICLE_DASH_VERTICAL, number(frame.altitude()), number(frame.climb())) : null,
                    status);
            readings = null;
        } else if (page == Page.HELP) {
            readings = text.get(Message.VEHICLE_CONTROLS, frame.kind().drive.name());
        } else if (page == Page.GEARBOX && hasGearbox) {
            readings = lines(frame.road().shiftRemaining() > 0 ? text.get(Message.VEHICLE_DASH_SHIFT, gear(frame.road().actualGear()), gear(frame.road().targetGear()),
                            whole(frame.road().shiftProgress() * 100), number(frame.road().shiftRemaining()))
                            : text.get(Message.VEHICLE_DASH_GEAR, frame.gear()),
                    text.get(Message.VEHICLE_DASH_RPM, whole(frame.rpm()), whole(frame.energy().redline())),
                    status);
        } else {
            readings = lines(text.get(Message.VEHICLE_DASH_SPEED, number(frame.speed() * 3.6), number(frame.maximumSpeed() * 3.6)),
                    (hasGearbox ? text.get(Message.VEHICLE_DASH_GEAR, frame.gear()) : text.get(Message.VEHICLE_DASH_THRUST, whole(frame.throttle() * 100)))
                            .append(Component.text(" · ")).append(text.get(mode)),
                    frame.kind() == VehicleDefinition.Kind.PLANE ? text.get(Message.VEHICLE_DASH_VERTICAL, number(frame.altitude()), number(frame.climb())) : null,
                    text.get(Message.VEHICLE_DASH_FUEL, number(frame.energy().amount()), number(frame.energy().capacity()), whole(frame.fuel() * 100)),
                    status);
        }
        if (readings != null) menu.information(page == Page.HELP ? "help" : "telemetry", readings).region("readings");
        if (page == Page.DRIVE || page == Page.GEARBOX) addControls(menu, frame, page, text, control, nextMode);
        for (Page choice : Page.values()) {
            if (choice == Page.GEARBOX && !hasGearbox) continue;
            Component label = switch (choice) {
                case DRIVE -> text.get(Message.VEHICLE_DASH_DRIVE);
                case GEARBOX -> text.get(Message.VEHICLE_DASH_GEARBOX);
                case DETAILS -> text.get(Message.VEHICLE_DASH_DETAILS);
                case HELP -> text.get(Message.VEHICLE_MENU_LABEL, "controls");
            };
            menu.navigation("page:" + choice, label).region("pages").selected(page == choice)
                    .primary((_, _) -> { if (page != choice) navigate.accept(choice); });
        }
        if (page == Page.DRIVE) {
            menu.navigation("hud", text.get(Message.VEHICLE_MENU_LABEL, view.hudVisible() ? "hide-hud" : "show-hud"))
                    .region("navigation").primary((actor, _) -> hud.accept(actor, !view.hudVisible()));
            menu.navigation("recenter", text.get(Message.VEHICLE_DASH_RECENTER)).region("navigation").primary((_, handle) -> handle.reanchor());
        }
        menu.navigation("close", text.get(Message.CLOSE)).region("navigation").primary((_, handle) -> handle.close());
        return menu;
    }

    private static void addControls(MenuScene.Builder menu, VehicleHud.Frame frame, Page page, Text text,
                                    BiConsumer<Player, VehicleControls.Action> control, Message nextMode) {
        boolean hasGearbox = frame.kind().hasGearbox();
        if (hasGearbox && page == Page.GEARBOX) {
            for (VehicleTransmission.Selector selector : VehicleTransmission.Selector.values()) {
                boolean enabled = selectorEnabled(frame, selector);
                button(menu, "selector:" + selector, "selectors", Component.text(selector.name()),
                        frame.road().selector() == selector, enabled, frame.road().shiftRemaining() > 0 ? Message.VEHICLE_STATUS_SHIFTING : Message.VEHICLE_STATUS_STOP_FIRST,
                        text, control, new VehicleControls.Select(selector)).tooltip(text.get(Message.VEHICLE_DASH_SELECTOR, selector.name()));
            }
        }
        if (page == Page.DRIVE) button(menu, "engine", "power", text.get(frame.energy().engineRunning() ? Message.VEHICLE_DASH_ENGINE_STOP : Message.VEHICLE_DASH_ENGINE_START),
                frame.energy().engineRunning(), frame.energy().engineRunning() || frame.energy().amount() > 0 && frame.health() > 0,
                frame.health() <= 0 ? Message.VEHICLE_STATUS_DISABLED : Message.VEHICLE_STATUS_NO_FUEL, text, control, VehicleControls.Toggle.ENGINE);
        if (hasGearbox && page == Page.GEARBOX) {
            button(menu, "automatic", "controls", text.get(Message.VEHICLE_DASH_AUTOMATIC), frame.road().mode() == VehicleTransmission.Mode.AUTOMATIC,
                    true, Message.VEHICLE_STATUS_MANUAL_ONLY, text, control, new VehicleControls.Mode(true));
            button(menu, "manual", "controls", text.get(Message.VEHICLE_DASH_MANUAL), frame.road().mode() == VehicleTransmission.Mode.MANUAL,
                    true, Message.VEHICLE_STATUS_MANUAL_ONLY, text, control, new VehicleControls.Mode(false));
            if (frame.road().mode() == VehicleTransmission.Mode.MANUAL) {
                for (int gear = 1; gear <= frame.road().gearCount(); gear++) {
                    Message blocked = gearBlock(frame, gear);
                    button(menu, "gear:" + gear, "gears", Component.text("M" + gear), frame.road().actualGear() == gear,
                            blocked == null, blocked, text, control, new VehicleControls.Gear(gear));
                }
            }
        } else if (!hasGearbox) {
            button(menu, "mode", "controls", text.get(Message.VEHICLE_DASH_MODE_SWITCH, text.get(nextMode)), null,
                    true, Message.VEHICLE_STATUS_MANUAL_ONLY, text, control, VehicleControls.Toggle.MODE);
        }
        if (hasGearbox && page == Page.DRIVE && frame.road().mode() == VehicleTransmission.Mode.MANUAL) {
            int base = frame.road().shiftRemaining() > 0 ? frame.road().targetGear() : frame.road().actualGear();
            for (int direction : new int[]{-1, 1}) {
                Message blocked = gearBlock(frame, base + direction);
                button(menu, direction < 0 ? "down" : "up", "controls", text.get(direction < 0 ? Message.VEHICLE_DASH_DOWN : Message.VEHICLE_DASH_UP),
                        null, blocked == null, blocked, text, control, new VehicleControls.StepGear(direction));
            }
        } else if (!hasGearbox) {
            button(menu, "down", "controls", text.get(Message.VEHICLE_DASH_THROTTLE_DOWN), null,
                    frame.throttle() > (frame.kind() == VehicleDefinition.Kind.BOAT ? -0.5 : 0), Message.VEHICLE_STATUS_GEAR_LIMIT, text, control, new VehicleControls.Throttle(-1));
            button(menu, "up", "controls", text.get(Message.VEHICLE_DASH_THROTTLE_UP), null,
                    frame.throttle() < 1, Message.VEHICLE_STATUS_GEAR_LIMIT, text, control, new VehicleControls.Throttle(1));
        }
    }

    private static Message gearBlock(VehicleHud.Frame frame, int gear) {
        if (frame.road().shiftRemaining() > 0) return Message.VEHICLE_STATUS_SHIFTING;
        if (gear < -1 || gear > frame.road().gearCount()) return Message.VEHICLE_STATUS_GEAR_LIMIT;
        if (VehicleControls.directionBlocked(frame.road().selector(), gear, frame.speed(), frame.road().signedSpeed()))
            return Message.VEHICLE_STATUS_STOP_FIRST;
        return null;
    }

    static boolean selectorEnabled(VehicleHud.Frame frame, VehicleTransmission.Selector selector) {
        if (frame.road().shiftRemaining() > 0) return false;
        if (selector == VehicleTransmission.Selector.P || selector == VehicleTransmission.Selector.R
                || frame.road().selector() == VehicleTransmission.Selector.R && selector == VehicleTransmission.Selector.D)
            return frame.speed() <= 0.5;
        return selector != VehicleTransmission.Selector.D || frame.road().signedSpeed() >= -0.5;
    }

    private static UiNode content(Page page, int index, IntConsumer read) {
        UiNode readings = page == Page.DETAILS
                ? new UiPagedLayoutPort(UiTemplates.information("readings").withSummaryLines(2), index, read, false)
                        .withSizing(new UiSizing(UiSize.ZERO, new UiSize(560, 240)))
                : UiTemplates.information("readings");
        UiNode gears = page == Page.GEARBOX
                ? new UiPagedPort(UiTemplates.actions("gears", 4).withSummaryLines(1), 2, index, read)
                : UiTemplates.actions("gears", 4);
        return UiTemplates.sheet(UiTemplates.window("telemetry", UiTemplates.reading(readings.key(), UiTemplates.title("model"), readings)),
                UiTemplates.toolbar("tools", UiTemplates.menu(UiTemplates.actions("selectors", 4),
                        UiTemplates.contentActions("power", 1, 1), UiTemplates.contentActions("controls", 3, 2), gears,
                        UiTemplates.navigation("pages"), UiTemplates.navigation("navigation"))));
    }

    private static void addReadings(MenuScene.Builder menu, Component... values) {
        for (int index = 0; index < values.length; index++) {
            if (values[index] != null) menu.information("reading:" + index, values[index]).region("readings");
        }
    }

    private static MenuScene.NodeBuilder button(MenuScene.Builder menu, String id, String region, Component label,
                               Boolean selected, boolean enabled, Message reason, Text text, BiConsumer<Player, VehicleControls.Action> control, VehicleControls.Action action) {
        var node = menu.control(id, label).region(region).primary((player, _) -> control.accept(player, action));
        if (selected != null) node.selected(selected);
        if (!enabled) node.disabled(text.get(reason));
        return node;
    }
    private static Component lines(Component... values) {
        var builder = Component.text();
        boolean first = true;
        for (Component value : values) {
            if (value == null) continue;
            if (!first) builder.append(Component.newline());
            builder.append(value);
            first = false;
        }
        return builder.build().colorIfAbsent(NamedTextColor.AQUA);
    }
    private static String gear(int gear) { return gear < 0 ? "R" : gear == 0 ? "N" : String.valueOf(gear); }
    private static Object number(double value) { return Double.isFinite(value) ? Math.round(value * 10) / 10.0 : "—"; }
    private static Object whole(double value) { return Double.isFinite(value) ? Math.round(value) : "—"; }
    static Object[] plainArguments(Object... values) {
        return java.util.Arrays.stream(values).map(value -> value instanceof Component component
                ? net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer.plainText().serialize(component) : value).toArray();
    }
}
