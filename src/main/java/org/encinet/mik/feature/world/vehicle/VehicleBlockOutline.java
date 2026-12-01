package org.encinet.mik.feature.world.vehicle;

import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.EmptyBlockGetter;
import org.bukkit.block.data.BlockData;
import org.bukkit.craftbukkit.block.data.CraftBlockData;
import org.bukkit.util.BoundingBox;

/** The outline of this exact displayed block state, without neighbouring world blocks. */
final class VehicleBlockOutline {
    private VehicleBlockOutline() { }
    static List<BoundingBox> boxes(BlockData data) {
        return ((CraftBlockData) data).getState().getShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO).toAabbs().stream()
                .map(box -> new BoundingBox(box.minX, box.minY, box.minZ, box.maxX, box.maxY, box.maxZ)).toList();
    }
}
