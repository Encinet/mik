package org.encinet.mik.feature.world.vehicle;

import java.util.List;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.block.data.BlockData;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.inventory.ItemStack;
import org.joml.Matrix4f;
import org.joml.Quaterniond;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class VehicleDisplayGeometryTest {
    @Test void slabsAndStairsLeaveTheirOpenHalfPassableAndPickableOnlyOnTheirSurface() {
        var slab = block("minecraft:oak_slab[type=bottom,waterlogged=false]");
        var above = new VehicleVector(.25, .75, -1);
        var forward = new VehicleVector(0, 0, 1);
        assertEquals(Double.POSITIVE_INFINITY, hit(slab, above, forward));
        assertEquals(1, hit(slab, new VehicleVector(.25, .25, -1), forward), 1.0E-7);
        var stairs = block("minecraft:oak_stairs[facing=east,half=bottom,shape=straight,waterlogged=false]");
        var box = VehicleCollision.Box.axisAligned(new VehicleVector(.15, .6, .2), new VehicleVector(.35, .9, .8));
        assertTrue(stairs.stream().noneMatch(step -> VehicleCollision.sweep(step, VehicleVector.ZERO, box) != null));
        assertEquals(Double.POSITIVE_INFINITY, hit(stairs, above, forward));
        assertEquals(1, hit(stairs, new VehicleVector(.75, .75, -1), forward), 1.0E-7);
    }

    @Test void aNonUniformlyScaledRotatedDisplayKeepsItsCornersAndLeavesTheGapBetweenPartsOpen() throws Exception {
        try (var h = new VehicleEditorHarness()) {
            h.edit();
            var matrix = new Matrix4f().translation(-1.8f, .4f, 0).rotateY(.65f).scale(.15f, 1.7f, 2f).rotateX(.5f);
            h.editor.mutate(h.player, draft -> {
                draft.changePart(0, "position", "2 0 1");
                draft.addParts(List.of(VehicleFixtures.part(matrix)));
                draft.collider("auto", -1, null);
            });
            h.click("apply");
            var body = new VehicleBody(h.saved.get(), VehicleVector.ZERO, new Quaterniond());
            var solids = body.boxes(body.orientation);
            assertEquals(Double.POSITIVE_INFINITY, hit(solids, new VehicleVector(0, .65, -3), new VehicleVector(0, 0, 1)));
            var center = matrix.transformPosition(.5f, .5f, .5f, new org.joml.Vector3f());
            assertEquals(0, hit(solids, new VehicleVector(center.x, center.y, center.z), VehicleVector.UP));
            var between = VehicleCollision.Box.axisAligned(new VehicleVector(-.1, .2, -.1), new VehicleVector(.1, .8, .8));
            assertTrue(solids.stream().noneMatch(solid -> VehicleCollision.sweep(solid, VehicleVector.ZERO, between) != null));
        }
    }

    @Test void itemDisplaysUseThePoseAndCutOutTransparentSpritePixels() {
        var material = mock(Material.class);
        when(material.getKey()).thenReturn(NamespacedKey.minecraft("stick"));
        var item = mock(ItemStack.class);
        when(item.getType()).thenReturn(material);
        var stick = VehicleDisplayGeometry.vanilla().item(item, ItemDisplay.ItemDisplayTransform.NONE);
        assertTrue(stick.size() > 1);
        var ray = new VehicleVector(0, 0, 1);
        assertTrue(hit(stick, new VehicleVector(0, 0, -2), ray) < 2);
        assertEquals(Double.POSITIVE_INFINITY, hit(stick, new VehicleVector(.48, .48, -2), ray));
        when(material.getKey()).thenReturn(NamespacedKey.minecraft("stone"));
        var block = VehicleDisplayGeometry.vanilla().item(item, ItemDisplay.ItemDisplayTransform.GROUND).getFirst();
        assertEquals(3.0 / 16, block.center().coordinateY(), 1.0E-6);
        assertEquals(.125, block.extent().coordinateY(), 1.0E-6);
    }

    private static List<VehicleCollision.Box> block(String state) {
        var data = mock(BlockData.class);
        when(data.getAsString()).thenReturn(state);
        return VehicleDisplayGeometry.vanilla().block(data);
    }
    private static double hit(List<VehicleCollision.Box> boxes, VehicleVector start, VehicleVector direction) {
        return boxes.stream().mapToDouble(box -> box.ray(start, direction, 32)).min().orElseThrow();
    }
}
