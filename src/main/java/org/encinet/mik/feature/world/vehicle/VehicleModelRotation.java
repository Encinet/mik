package org.encinet.mik.feature.world.vehicle;

import org.joml.Quaterniond;
import org.joml.Matrix3d;

/** Alignment from authored model coordinates to the vehicle's driving frame. Angles are in degrees. */
record VehicleModelRotation(double pitch, double yaw, double roll) {
    static final VehicleModelRotation LEVEL = new VehicleModelRotation(0, 0, 0);

    VehicleModelRotation { pitch = degrees(pitch); yaw = degrees(yaw); roll = degrees(roll); }
    private static double degrees(double value) {
        if (!Double.isFinite(value)) throw new IllegalArgumentException("Finite rotation required");
        double angle = Math.IEEEremainder(value, 360);
        return angle == 0 ? 0 : angle == 180 ? -180 : angle;
    }
    Quaterniond orientation() {
        return new Quaterniond().rotationYXZ(-Math.toRadians(yaw), -Math.toRadians(pitch), Math.toRadians(roll));
    }
    VehicleVector toBody(VehicleVector model) { return equals(LEVEL) ? model : model.rotate(orientation()); }
    VehicleVector toModel(VehicleVector body) { return equals(LEVEL) ? body : body.rotate(orientation().conjugate()); }

    VehicleModelRotation rebase(int turns) {
        if (pitch == 0 && roll == 0) return this;
        var basis = VehicleModel.orientation(-turns * 90);
        var matrix = new Quaterniond(basis).mul(orientation()).mul(basis.conjugate()).get(new Matrix3d());
        double horizontal = Math.hypot(matrix.m20(), matrix.m22());
        double x = Math.atan2(-matrix.m21(), horizontal);
        // At a vertical heading yaw and roll describe the same degree of freedom.
        double y = horizontal < 1.0E-10 ? Math.atan2(-matrix.m02(), matrix.m00()) : Math.atan2(matrix.m20(), matrix.m22());
        double z = horizontal < 1.0E-10 ? 0 : Math.atan2(matrix.m01(), matrix.m11());
        return new VehicleModelRotation(-Math.toDegrees(x), -Math.toDegrees(y), Math.toDegrees(z));
    }
    VehicleModelRotation plus(int axis, double delta) {
        return switch (axis) {
            case 0 -> new VehicleModelRotation(pitch + delta, yaw, roll);
            case 1 -> new VehicleModelRotation(pitch, yaw + delta, roll);
            case 2 -> new VehicleModelRotation(pitch, yaw, roll + delta);
            default -> throw new IllegalArgumentException("Unknown rotation axis");
        };
    }
}
