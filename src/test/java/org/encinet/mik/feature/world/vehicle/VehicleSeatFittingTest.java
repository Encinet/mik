package org.encinet.mik.feature.world.vehicle;

import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;
import org.bukkit.Input;
import org.bukkit.Location;
import org.bukkit.WorldBorder;
import org.bukkit.block.Block;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.Player;
import org.bukkit.event.player.PlayerTeleportEvent.TeleportCause;
import org.bukkit.persistence.PersistentDataContainer;
import org.encinet.mik.shared.menu.FloatingMenus;
import org.encinet.mik.shared.menu.MenuInputForm;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class VehicleSeatFittingTest {
    @Test void sittingInTheDriverSeatMovesTheRiderAndCommitsAllSixDirectionsAsOneUndo() throws Exception {
        try (var h = new VehicleEditorHarness(); var mount = new Mount(h)) {
            h.feet.get().setYaw(90);
            h.edit(); h.click("section:SEATS"); h.click("component:0"); h.click("fit-seat");
            assertSame(mount.host, h.player.getVehicle());
            assertEquals(1, h.editor.preview(h.player).scale());
            assertTrue(h.editor.ownsFittingMount(h.player, mount.host));
            assertFalse(h.editor.ownsFittingMount(mock(Player.class), mount.host));
            assertFalse(FloatingMenus.current(h.player).isPresent());
            h.advance(7);
            var feet = h.feet.get().clone();
            h.editor.scroll(h.player, -1); h.editor.scroll(h.player, -1);
            when(mount.input.isForward()).thenReturn(true);
            when(mount.input.isRight()).thenReturn(true);
            when(mount.input.isJump()).thenReturn(true);
            h.advance(1);
            assertEquals(-.01, h.feet.get().getX() - feet.getX(), 1.0E-7);
            assertEquals(.01, h.feet.get().getY() - feet.getY(), 1.0E-7);
            assertEquals(-.01, h.feet.get().getZ() - feet.getZ(), 1.0E-7);
            h.advance(4); // A brief hold takes only the first step.
            when(mount.input.isForward()).thenReturn(false);
            when(mount.input.isRight()).thenReturn(false);
            when(mount.input.isJump()).thenReturn(false);
            when(mount.input.isBackward()).thenReturn(true);
            when(mount.input.isLeft()).thenReturn(true);
            h.advance(1);
            assertTrue(h.editor.lowerSeat(h.player));
            assertEquals(0, feet.distance(h.feet.get()), 1.0E-7);
            when(mount.input.isBackward()).thenReturn(false);
            h.advance(1);
            assertTrue(h.editor.place(h.player));
            assertNull(h.player.getVehicle());
            assertTrue(h.editor.preview(h.player).scale() < 1);
            h.click("apply");
            var seat = h.saved.get().seats().getFirst();
            assertEquals(.01, seat.position().coordinateX(), 1.0E-7);
            assertEquals(h.definition.seats().getFirst().exit(), seat.exit());
            assertTrue(seat.driver());
            assertEquals(h.definition.parts(), h.saved.get().parts());
            h.click("undo"); h.click("save");
            assertEquals(h.definition, h.saved.get());
        }
    }

    @Test void aNewPassengerSeatCanBeCancelledThenPlacedNamedAndAdjustedIndependently() throws Exception {
        try (var h = new VehicleEditorHarness(); var mount = new Mount(h)) {
            h.edit();
            var rotation = new VehicleModelRotation(19, -23, 28);
            h.editor.mutate(h.player, draft -> draft.rotation(rotation));
            h.click("section:SEATS"); h.click("fit-new"); h.advance(7);
            assertTrue(h.editor.lowerSeat(h.player));
            mount.riding = false;
            h.editor.teleported(h.player, TeleportCause.DISMOUNT);
            h.advance(1); h.click("apply");
            assertEquals(h.definition.seats(), h.saved.get().seats());
            h.click("fit-new"); h.advance(7);
            when(mount.input.isRight()).thenReturn(true); h.advance(1);
            assertTrue(h.editor.place(h.player));
            h.click("object-tool:inspector"); h.click("seat-name");
            h.form.get().onSubmit().accept(h.player, new MenuInputForm.Values(Map.of("name", "副驾驶")));
            h.click("fit-seat"); h.advance(7);
            assertTrue(h.editor.lowerSeat(h.player)); assertTrue(h.editor.place(h.player)); h.click("save");
            var seats = h.saved.get().seats();
            assertEquals(2, seats.size());
            assertEquals(h.definition.seats().getFirst(), seats.getFirst());
            assertEquals("副驾驶", seats.get(1).name());
            assertFalse(seats.get(1).driver());
            var body = new VehicleBody(h.saved.get(), VehicleVector.ZERO, new org.joml.Quaterniond());
            var offset = body.point(seats.get(1).position()).subtract(body.point(seats.getFirst().position()));
            assertEquals(-.1, offset.coordinateY(), 1.0E-7);
            assertTrue(offset.coordinateX() <= -.1 + 1.0E-7);
            assertEquals(0, offset.coordinateZ(), 1.0E-7);
        }
    }

    @Test void blockedMovesAndExternalTeleportsDoNotWriteASeatOrKeepCapturingInput() throws Exception {
        try (var h = new VehicleEditorHarness(); var mount = new Mount(h)) {
            h.edit(); h.click("section:SEATS"); h.click("component:0"); h.click("fit-seat"); h.advance(7);
            when(mount.block.isPassable()).thenReturn(false);
            var initial = h.feet.get().clone();
            assertTrue(h.editor.lowerSeat(h.player));
            assertEquals(initial, h.feet.get());
            when(mount.block.isPassable()).thenReturn(true);
            assertTrue(h.editor.lowerSeat(h.player));
            h.editor.teleported(h.player, TeleportCause.COMMAND);
            assertNull(h.player.getVehicle());
            assertNull(h.editor.preview(h.player));
            assertFalse(h.editor.lowerSeat(h.player)); assertFalse(h.editor.scroll(h.player, 1));
            h.editor.open(h.player); h.click("save");
            assertEquals(h.definition, h.saved.get());
        }
    }

    /** The native mover is the server boundary; geometry, input, preview and menu actions run normally. */
    private static final class Mount implements AutoCloseable {
        final ArmorStand host = mock(ArmorStand.class);
        final Input input = mock(Input.class);
        final Block block = mock(Block.class);
        final MockedStatic<VehicleSeatMover> mover = mockStatic(VehicleSeatMover.class);
        boolean riding;

        Mount(VehicleEditorHarness h) {
            when(host.getPersistentDataContainer()).thenReturn(mock(PersistentDataContainer.class));
            when(host.getUniqueId()).thenReturn(UUID.randomUUID());
            when(host.isValid()).thenReturn(true);
            when(host.getLocation()).thenAnswer(_ -> h.feet.get().clone());
            when(host.addPassenger(h.player)).thenAnswer(_ -> { riding = true; return true; });
            doAnswer(_ -> { riding = false; return null; }).when(host).remove();
            when(h.player.getVehicle()).thenAnswer(_ -> riding ? host : null);
            when(h.player.getCurrentInput()).thenReturn(input);
            when(h.world.getMaxHeight()).thenReturn(320);
            when(h.world.getBlockAt(any(Location.class))).thenReturn(block);
            when(block.isPassable()).thenReturn(true);
            var border = mock(WorldBorder.class);
            when(h.world.getWorldBorder()).thenReturn(border);
            when(border.isInside(any())).thenReturn(true);
            when(h.world.spawn(any(Location.class), eq(ArmorStand.class), org.mockito.ArgumentMatchers.<Consumer<ArmorStand>>any())).thenAnswer(call -> {
                call.<Consumer<ArmorStand>>getArgument(2).accept(host);
                return host;
            });
            mover.when(() -> VehicleSeatMover.move(eq(host), any())).thenAnswer(call -> {
                h.feet.set(call.<Location>getArgument(1).clone());
                return null;
            });
        }
        @Override public void close() { mover.close(); }
    }
}
