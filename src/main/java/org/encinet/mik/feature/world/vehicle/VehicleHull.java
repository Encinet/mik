package org.encinet.mik.feature.world.vehicle;

import java.util.ArrayList;
import java.util.List;
import org.joml.Matrix4f;
import org.joml.Matrix4fc;

final class VehicleHull {
    private record MovingPart(VehicleDefinition.Part part, List<VehicleCollision.Box> boxes, VehicleCollision.Box target) { }
    private final List<VehicleCollision.Box> fixed = new ArrayList<>();
    private final List<VehicleCollision.Box> fixedTargets = new ArrayList<>();
    private final List<MovingPart> moving = new ArrayList<>();
    private List<VehicleCollision.Box> current;
    private List<VehicleCollision.Box> targets;
    private double wheel, steering, propeller;

    VehicleHull(VehicleDefinition definition) {
        for (var collider : definition.colliders())
            fixed.add(VehicleCollision.Box.axisAligned(collider.center().subtract(collider.halfSize()), collider.center().add(collider.halfSize())));
        fixedTargets.addAll(fixed);
        if (definition.colliders().isEmpty()) {
            for (var part : definition.parts()) {
                if (Math.abs(part.transform().determinant3x3()) < 1.0E-12) continue;
                var boxes = VehicleDisplayGeometry.vanilla().part(part);
                if (boxes.isEmpty()) continue;
                var target = VehicleCollision.Box.enclosing(boxes);
                if (part.animation() == VehicleDefinition.Animation.BODY) {
                    append(fixed, boxes, part.transform());
                    fixedTargets.add(target.transformed(part.transform()));
                } else moving.add(new MovingPart(part, boxes, target));
            }
            if (fixed.isEmpty() && moving.isEmpty()) throw new IllegalArgumentException("Model has no solid display geometry");
        }
        if (moving.isEmpty()) { current = List.copyOf(fixed); targets = List.copyOf(fixedTargets); }
    }

    static Matrix4f pose(VehicleDefinition.Part part, VehicleBody body) {
        Matrix4f matrix = new Matrix4f(part.transform());
        return switch (part.animation()) {
            case FRONT_WHEEL -> matrix.rotateY((float) (-body.steering * .55)).rotateX((float) body.wheelAngle);
            case WHEEL -> matrix.rotateX((float) body.wheelAngle);
            case PROPELLER -> matrix.rotateZ((float) body.propellerAngle);
            case RUDDER -> matrix.rotateY((float) (-body.steering * .55));
            case BODY -> matrix;
        };
    }

    List<VehicleCollision.Box> local(VehicleBody body) {
        if (!moving.isEmpty() && (current == null || wheel != body.wheelAngle || steering != body.steering || propeller != body.propellerAngle)) {
            var boxes = new ArrayList<>(fixed);
            var nextTargets = new ArrayList<>(fixedTargets);
            for (var part : moving) {
                var matrix = pose(part.part(), body);
                append(boxes, part.boxes(), matrix);
                nextTargets.add(part.target().transformed(matrix));
            }
            targets = List.copyOf(nextTargets);
            current = List.copyOf(boxes);
            wheel = body.wheelAngle;
            steering = body.steering;
            propeller = body.propellerAngle;
        }
        return current;
    }

    double radius(VehicleVector center) {
        double radius = fixed.stream().mapToDouble(box -> box.center().subtract(center).length() + box.extent().length()).max().orElse(0);
        for (var part : moving) {
            var matrix = part.part().transform();
            var pivot = new VehicleVector(matrix.m30(), matrix.m31(), matrix.m32());
            // A spinning or steered display can extend farther than its unanimated pose.
            double scale = matrix.getScale(new org.joml.Vector3f()).length();
            double reach = part.target().center().length() + part.target().extent().length();
            radius = Math.max(radius, pivot.subtract(center).length() + scale * reach);
        }
        return radius;
    }

    List<VehicleCollision.Box> targets(VehicleBody body) {
        local(body);
        return targets;
    }

    private static void append(List<VehicleCollision.Box> result, List<VehicleCollision.Box> boxes, Matrix4fc matrix) {
        for (var box : boxes) result.add(box.transformed(matrix));
    }
}
