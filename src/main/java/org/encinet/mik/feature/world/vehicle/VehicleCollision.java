package org.encinet.mik.feature.world.vehicle;

import org.joml.Quaterniondc;

import java.util.List;

final class VehicleCollision {
    private static final List<VehicleVector> WORLD_AXES = List.of(
            new VehicleVector(1, 0, 0), VehicleVector.UP, new VehicleVector(0, 0, 1));
    record Box(VehicleVector center, VehicleVector halfSize, List<VehicleVector> axes) {
        Box {
            axes = List.copyOf(axes);
            if (axes.size() != 3) throw new IllegalArgumentException("Three box axes required");
        }
        static Box axisAligned(VehicleVector minimum, VehicleVector maximum) {
            return new Box(minimum.add(maximum).multiply(0.5), maximum.subtract(minimum).multiply(0.5),
                    WORLD_AXES);
        }
        static Box enclosing(List<Box> boxes) {
            if (boxes.size() == 1) return boxes.getFirst();
            double x0 = Double.POSITIVE_INFINITY, y0 = x0, z0 = x0;
            double x1 = Double.NEGATIVE_INFINITY, y1 = x1, z1 = x1;
            for (var box : boxes) {
                var extent = box.extent();
                var lo = box.center.subtract(extent);
                var hi = box.center.add(extent);
                x0 = Math.min(x0, lo.coordinateX()); y0 = Math.min(y0, lo.coordinateY()); z0 = Math.min(z0, lo.coordinateZ());
                x1 = Math.max(x1, hi.coordinateX()); y1 = Math.max(y1, hi.coordinateY()); z1 = Math.max(z1, hi.coordinateZ());
            }
            return axisAligned(new VehicleVector(x0, y0, z0), new VehicleVector(x1, y1, z1));
        }
        static Box body(VehicleDefinition.Collider collider, VehicleVector origin, Quaterniondc orientation) {
            return new Box(origin.add(collider.center().rotate(orientation)), collider.halfSize(),
                    List.of(new VehicleVector(1, 0, 0).rotate(orientation), VehicleVector.UP.rotate(orientation),
                            new VehicleVector(0, 0, 1).rotate(orientation)));
        }
        Box transformed(org.joml.Matrix4fc matrix) {
            var transform = new org.joml.Matrix4d(matrix);
            var p = transform.transformPosition(center.coordinateX(), center.coordinateY(), center.coordinateZ(), new org.joml.Vector3d());
            var basis = new java.util.ArrayList<VehicleVector>(3);
            double[] sizes = new double[3];
            for (int i = 0; i < 3; i++) {
                var edge = axes.get(i);
                var v = transform.transformDirection(edge.coordinateX(), edge.coordinateY(), edge.coordinateZ(), new org.joml.Vector3d());
                sizes[i] = v.length() * size(i);
                basis.add(new VehicleVector(v.x, v.y, v.z).normalized());
            }
            return new Box(new VehicleVector(p.x, p.y, p.z), new VehicleVector(sizes[0], sizes[1], sizes[2]), basis);
        }
        Box placed(VehicleVector origin, Quaterniondc orientation) {
            return new Box(origin.add(center.rotate(orientation)), halfSize, List.of(axes.get(0).rotate(orientation),
                    axes.get(1).rotate(orientation), axes.get(2).rotate(orientation)));
        }
        VehicleVector normal(int axis) {
            return axes.get((axis + 1) % 3).cross(axes.get((axis + 2) % 3)).normalized();
        }
        /** Nearest point on the lowest face, edge or vertex, in the direction of gravity. */
        VehicleVector bottom(VehicleVector hint, VehicleVector up) {
            var result = center;
            var delta = hint.subtract(center);
            for (int index = 0; index < 3; index++) {
                var axis = axes.get(index);
                double half = size(index);
                double rise = axis.dot(up);
                double along = Math.abs(rise) < 1.0E-6 ? Math.clamp(delta.dot(axis), -half, half) : -Math.copySign(half, rise);
                result = result.add(axis.multiply(along));
            }
            return result;
        }
        private double size(int index) {
            return switch (index) { case 0 -> halfSize.coordinateX(); case 1 -> halfSize.coordinateY(); default -> halfSize.coordinateZ(); };
        }
        double ray(VehicleVector start, VehicleVector direction, double maximum) {
            var offset = start.subtract(center);
            double enter = 0, leave = maximum;
            for (int i = 0; i < 3; i++) {
                var axis = normal(i);
                double reach = Math.abs(axes.get(i).dot(axis)) * size(i);
                double position = offset.dot(axis), speed = direction.dot(axis);
                if (Math.abs(speed) < 1.0E-10) {
                    if (Math.abs(position) > reach + 1.0E-8) return Double.POSITIVE_INFINITY;
                } else {
                    double a = (-reach - position) / speed, b = (reach - position) / speed;
                    enter = Math.max(enter, Math.min(a, b));
                    leave = Math.min(leave, Math.max(a, b));
                    if (enter > leave) return Double.POSITIVE_INFINITY;
                }
            }
            return enter;
        }
        double radius(VehicleVector axis) {
            return Math.abs(axes.get(0).dot(axis)) * halfSize.coordinateX() + Math.abs(axes.get(1).dot(axis)) * halfSize.coordinateY()
                    + Math.abs(axes.get(2).dot(axis)) * halfSize.coordinateZ();
        }
        VehicleVector extent() {
            return new VehicleVector(
                    Math.abs(axes.get(0).coordinateX()) * halfSize.coordinateX()
                            + Math.abs(axes.get(1).coordinateX()) * halfSize.coordinateY()
                            + Math.abs(axes.get(2).coordinateX()) * halfSize.coordinateZ(),
                    Math.abs(axes.get(0).coordinateY()) * halfSize.coordinateX()
                            + Math.abs(axes.get(1).coordinateY()) * halfSize.coordinateY()
                            + Math.abs(axes.get(2).coordinateY()) * halfSize.coordinateZ(),
                    Math.abs(axes.get(0).coordinateZ()) * halfSize.coordinateX()
                            + Math.abs(axes.get(1).coordinateZ()) * halfSize.coordinateY()
                            + Math.abs(axes.get(2).coordinateZ()) * halfSize.coordinateZ());
        }
    }
    record Hit(double fraction, VehicleVector normal, double penetration) { }

    static Hit sweep(Box moving, VehicleVector displacement, Box obstacle) {
        VehicleVector difference = moving.center().subtract(obstacle.center());
        double enter = Double.NEGATIVE_INFINITY;
        double leave = Double.POSITIVE_INFINITY;
        double penetration = Double.POSITIVE_INFINITY;
        VehicleVector enterNormal = VehicleVector.ZERO;
        VehicleVector overlapNormal = VehicleVector.ZERO;
        boolean overlapping = true;
        // Test face normals first; construct cross-product axes only if the
        // boxes survived them. Most separated pairs return before that work.
        for (int index = 0; index < 15; index++) {
            VehicleVector axis;
            if (index < 3) axis = moving.normal(index);
            else if (index < 6) axis = obstacle.normal(index - 3);
            else {
                VehicleVector crossed = moving.axes().get((index - 6) / 3)
                        .cross(obstacle.axes().get((index - 6) % 3));
                if (crossed.length() <= 1.0E-7) continue;
                axis = crossed.normalized();
            }
            double radius = moving.radius(axis) + obstacle.radius(axis);
            double distance = difference.dot(axis);
            double depth = radius - Math.abs(distance);
            if (depth < 0) overlapping = false;
            if (depth < penetration) {
                penetration = depth;
                overlapNormal = axis.multiply(distance >= 0 ? 1 : -1);
            }
            double speed = displacement.dot(axis);
            if (Math.abs(speed) < 1.0E-10) {
                if (depth < -1.0E-8) return null;
                continue;
            }
            double first = (-radius - distance) / speed;
            double second = (radius - distance) / speed;
            double axisEnter = Math.min(first, second);
            if (axisEnter > enter) {
                enter = axisEnter;
                enterNormal = axis.multiply(speed > 0 ? -1 : 1);
            }
            leave = Math.min(leave, Math.max(first, second));
            if (enter > leave) return null;
        }
        if (overlapping) {
            if (penetration < 1.0E-6 && displacement.dot(overlapNormal) >= -1.0E-9) return null;
            return new Hit(0, overlapNormal, Math.max(0, penetration));
        }
        if (enter < 0 || enter > 1 || leave < 0) return null;
        return new Hit(enter, enterNormal, 0);
    }
}
