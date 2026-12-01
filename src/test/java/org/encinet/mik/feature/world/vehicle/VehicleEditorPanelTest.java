package org.encinet.mik.feature.world.vehicle;

import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.encinet.mik.shared.menu.FloatingMenuInteraction;
import org.encinet.mik.shared.menu.FloatingMenus;
import org.encinet.mik.shared.menu.runtime.SceneGeometryTestSupport;
import org.encinet.mik.shared.menu.ui.UiSceneTestSupport;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class VehicleEditorPanelTest {
    @Test void aligningTheWholeModelTurnsTheMeshAndSeatAroundThePreviewCenterWhileTheDrivingDirectionStaysFixed() throws Exception {
        try (var h = new VehicleEditorHarness()) {
            h.edit();
            h.editor.mutate(h.player, draft -> draft.changePart(0, "position", "3 2 4"));
            h.editor.anchor(h.player);
            var before = h.editor.preview(h.player);
            var center = VehicleModel.bounds(before.parts()).center();
            var pivot = VehicleEditorGeometry.world(before.origin(), center.multiply(before.scale()));
            var geometry = h.mesh().matrix.get();
            h.click("rotation"); h.click("turn:right");
            assertEquals(before.origin().getYaw(), h.editor.preview(h.player).origin().getYaw());
            assertFalse(geometry.equals(h.mesh().matrix.get(), 1.0E-6f));
            h.click("manual");
            h.form.get().onSubmit().accept(h.player, new org.encinet.mik.shared.menu.MenuInputForm.Values(java.util.Map.of("pitch", "17", "yaw", "-12.5", "roll", "23")));
            var turned = h.editor.preview(h.player);
            var rotation = new VehicleModelRotation(17, -12.5, 23);
            assertEquals(0, pivot.distance(VehicleEditorGeometry.world(turned.origin(), rotation.toBody(center).multiply(turned.scale()))), 1.0E-8);
            var seat = turned.handles().stream().filter(handle -> handle.key().equals("SEATS:0")).findFirst().orElseThrow();
            assertEquals(rotation.toBody(h.definition.seats().getFirst().position()), seat.point());
            h.click("apply");
            assertEquals(rotation, h.saved.get().rotation());
            assertEquals(h.definition.seats(), h.saved.get().seats());
            assertEquals(h.definition.colliders(), h.saved.get().colliders());
            var mesh = h.mesh().matrix.get();
            h.click("back"); h.click("front"); h.click("front:right");
            assertTrue(mesh.equals(h.mesh().matrix.get(), 1.0E-5f));
            h.click("undo"); h.click("undo"); h.click("undo"); h.click("save");
            assertEquals(VehicleModelRotation.LEVEL, h.saved.get().rotation());
        }
    }

    @Test void overviewLeadsToSeatValuesAndSaveHistoryStayOnTheSelectedTool() throws Exception {
        try (var h = new VehicleEditorHarness()) {
            h.edit();
            assertTrue(FloatingMenus.current(h.player).isPresent());
            h.click("edit:SEATS"); h.click("component:0"); h.click("value:position");
            assertFalse(UiSceneTestSupport.entry(h.scene, "undo").enabled());
            var staleSave = UiSceneTestSupport.entry(h.scene, "save").trigger(FloatingMenuInteraction.PRIMARY);
            h.click("nudge:0:1");
            var frame = SceneGeometryTestSupport.measure(h.scene, 1);
            var minus = UiSceneTestSupport.element(frame, "nudge:0:-1");
            var value = UiSceneTestSupport.element(frame, "value:0");
            var plus = UiSceneTestSupport.element(frame, "nudge:0:1");
            // Looking along +Z, local +X is the rider's left.
            assertTrue(plus.x() < value.x() && value.x() < minus.x());
            assertTrue(PlainTextComponentSerializer.plainText().serialize(value.node().content().label()).contains("0.1"));
            assertNotNull(UiSceneTestSupport.element(frame, "manual"));
            assertNotNull(UiSceneTestSupport.element(frame, "step"));
            staleSave.execute(h.player, null, FloatingMenuInteraction.PRIMARY);
            assertNull(h.saved.get());
            assertNotNull(h.editor.preview(h.player));

            h.click("apply");
            assertEquals(.1, h.saved.get().seats().getFirst().position().coordinateX(), 1.0E-8);
            assertNotNull(UiSceneTestSupport.entry(h.scene, "manual"));
            h.click("undo"); h.click("apply");
            assertEquals(h.definition.seats(), h.saved.get().seats());
            h.click("redo"); h.click("save");
            assertEquals(.1, h.saved.get().seats().getFirst().position().coordinateX(), 1.0E-8);
            assertNull(h.editor.preview(h.player));
            assertNotNull(UiSceneTestSupport.entry(h.scene, "create"));
        }
    }

    @Test void returningFromWorldEditingAndCancellingPlacementRestoreTheSameExitPanel() throws Exception {
        try (var h = new VehicleEditorHarness()) {
            h.edit(); h.click("edit:SEATS"); h.click("component:0"); h.click("value:exit"); h.click("spatial");
            h.advance(7); when(h.player.isSneaking()).thenReturn(true);
            assertTrue(h.editor.place(h.player));
            assertTrue(FloatingMenus.current(h.player).isPresent());
            assertTrue(UiSceneTestSupport.entry(h.scene, "object-tool:exit").selected());
            h.advance(2); assertFalse(h.editor.place(h.player));
            assertFalse(h.editor.scroll(h.player, 1));
            assertTrue(h.editor.preview(h.player).handles().stream().noneMatch(handle -> handle.action() instanceof VehicleEditorScene.Tool));

            when(h.player.isSneaking()).thenReturn(false);
            h.click("look"); h.advance(7); when(h.player.isSneaking()).thenReturn(true);
            assertTrue(h.editor.place(h.player));
            assertTrue(FloatingMenus.current(h.player).isPresent());
            assertTrue(UiSceneTestSupport.entry(h.scene, "object-tool:exit").selected());
            h.click("apply"); assertEquals(h.definition, h.saved.get());
        }
    }
}
