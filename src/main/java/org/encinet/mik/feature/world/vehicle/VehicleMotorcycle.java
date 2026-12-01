package org.encinet.mik.feature.world.vehicle;

import java.util.ArrayList;
import java.util.List;
import org.joml.Matrix4f;

/** Editable vanilla block displays for a new motorcycle. Imported motorcycles retain their own parts. */
final class VehicleMotorcycle {
    private static final double AXLE = .76;
    private static final VehicleVector PILLION = new VehicleVector(0, .95, -.88);
    private static final VehicleVector SADDLE = new VehicleVector(0, .88, -.25);

    private VehicleMotorcycle() { }

    static VehicleDefinition model(String id) {
        var parts = new ArrayList<VehicleDefinition.Part>();
        for (double z : List.of(-AXLE, AXLE)) {
            // Three bands give each tyre a flat contact patch and rounded shoulders in side view.
            parts.add(block("black_concrete", 0, .07, z, .22, .14, .40));
            parts.add(block("black_concrete", 0, .33, z, .22, .38, .64));
            parts.add(block("black_concrete", 0, .59, z, .22, .14, .40));
            parts.add(block("polished_andesite", 0, .33, z, .24, .26, .26));
        }
        parts.add(block("polished_deepslate", 0, .48, -.14, .32, .20, 1.34));
        parts.add(block("smooth_stone", 0, .61, .06, .37, .26, .47));
        parts.add(block("red_concrete", 0, .86, .23, .42, .28, .52));
        parts.add(block("black_concrete", 0, .82, -.32, .38, .12, .62));
        parts.add(block("black_concrete", 0, .89, -.83, .36, .12, .42));
        for (double x : List.of(-.15, .15)) parts.add(block("iron_block", x, .69, AXLE, .07, .75, .08));
        parts.add(block("polished_blackstone", 0, 1.08, AXLE, .73, .09, .10));
        parts.add(block("ochre_froglight[axis=z]", 0, .98, .84, .21, .17, .12));
        var seats = List.of(new VehicleDefinition.Seat(SADDLE, new VehicleVector(1, 0, SADDLE.coordinateZ()), true),
                new VehicleDefinition.Seat(PILLION, new VehicleVector(-1, 0, PILLION.coordinateZ()), false));
        var supports = List.of(new VehicleVector(0, .3, AXLE), new VehicleVector(0, .3, -AXLE));
        return VehicleDefinition.preset(id, VehicleDefinition.Kind.MOTORCYCLE, parts, VehicleModel.bounds(parts), seats, supports);
    }

    private static VehicleDefinition.Part block(String material, double x, double y, double z, double width, double height, double length) {
        var transform = new Matrix4f().translation((float) (x - width / 2), (float) (y - height / 2), (float) (z - length / 2))
                .scale((float) width, (float) height, (float) length);
        return VehicleModelDraft.part(VehicleDefinition.PartKind.BLOCK, "minecraft:" + material, transform);
    }
}
