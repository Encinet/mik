package org.encinet.mik.feature.world.vehicle;

import java.util.List;

/** Directions as seen by a rider facing the model's +Z axis. */
enum VehicleEditorMovement {
    LEFT(0, 1), RIGHT(0, -1), DOWN(1, -1), UP(1, 1), BACK(2, -1), FORWARD(2, 1);

    static final double DEFAULT_STEP = 0.1;
    private static final List<Double> STEPS = List.of(0.01, 0.05, DEFAULT_STEP, 0.25, 1.0);
    final int axis;
    final int sign;

    VehicleEditorMovement(int axis, int sign) { this.axis = axis; this.sign = sign; }

    String key() { return name().toLowerCase(java.util.Locale.ROOT); }
    static VehicleEditorMovement forAxis(int axis, int sign) {
        return switch (axis) {
            case 0 -> sign < 0 ? RIGHT : LEFT;
            case 1 -> sign < 0 ? DOWN : UP;
            case 2 -> sign < 0 ? BACK : FORWARD;
            default -> throw new IllegalArgumentException("Unknown position axis");
        };
    }
    VehicleVector offset(double step) {
        return new VehicleVector(axis == 0 ? sign * step : 0, axis == 1 ? sign * step : 0, axis == 2 ? sign * step : 0);
    }
    static double nextStep(double current, int direction) {
        return STEPS.get(Math.floorMod(STEPS.indexOf(current) + direction, STEPS.size()));
    }
}
