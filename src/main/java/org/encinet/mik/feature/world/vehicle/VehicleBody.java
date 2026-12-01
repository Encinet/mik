package org.encinet.mik.feature.world.vehicle;

import java.util.List;
import org.joml.Quaterniond;

final class VehicleBody {
    final VehicleDefinition definition;
    final VehicleHull hull;
    final double collisionRadius;
    final VehicleTransmission transmission = new VehicleTransmission();
    final Quaterniond orientation;
    private final Quaterniond alignment;
    private final VehicleVector centerOfMass;
    final double wheelbase;
    VehicleVector position;
    VehicleVector velocity = VehicleVector.ZERO;
    VehicleVector angularVelocity = VehicleVector.ZERO;
    double fuel;
    double health = 100;
    double throttle;
    double steering;
    double brake;
    boolean handbrake;
    double wheelAngle;
    double propellerAngle;
    boolean engineRunning;
    boolean assisted = true;
    boolean grounded;
    boolean stalled;
    boolean floating;
    boolean blocked;

    VehicleBody(VehicleDefinition definition, VehicleVector origin, Quaterniond orientation) {
        this.definition = definition;
        hull = new VehicleHull(definition);
        this.orientation = new Quaterniond(orientation).normalize();
        alignment = definition.rotation().orientation();
        centerOfMass = definition.rotation().toBody(definition.centerOfMass());
        var axles = definition.supports().stream().map(definition.rotation()::toBody).mapToDouble(VehicleVector::coordinateZ).summaryStatistics();
        wheelbase = Math.max(0.5, axles.getMax() - axles.getMin());
        collisionRadius = hull.radius(definition.centerOfMass());
        position = origin.add(centerOfMass.rotate(this.orientation));
        fuel = definition.fuelCapacity();
    }

    VehicleVector origin() { return position.subtract(centerOfMass.rotate(orientation)); }
    Quaterniond modelOrientation() { return new Quaterniond(orientation).mul(alignment); }
    VehicleVector point(VehicleVector local) { return position.add(local.subtract(definition.centerOfMass()).rotate(modelOrientation())); }
    List<VehicleCollision.Box> boxes(Quaterniond chassis) { return placed(hull.local(this), chassis); }
    List<VehicleCollision.Box> placed(List<VehicleCollision.Box> local, Quaterniond chassis) {
        var origin = position.subtract(centerOfMass.rotate(chassis));
        var rotation = new Quaterniond(chassis).mul(alignment);
        return local.stream().map(box -> box.placed(origin, rotation)).toList();
    }
    VehicleVector torqueFor(VehicleVector acceleration) { return inertia(acceleration, false); }
    VehicleVector accelerationFor(VehicleVector torque) { return inertia(torque, true); }
    private VehicleVector inertia(VehicleVector vector, boolean inverse) {
        var local = definition.rotation().toModel(vector);
        var moments = definition.inertia();
        var result = inverse ? new VehicleVector(local.coordinateX() / moments.coordinateX(), local.coordinateY() / moments.coordinateY(), local.coordinateZ() / moments.coordinateZ())
                : new VehicleVector(local.coordinateX() * moments.coordinateX(), local.coordinateY() * moments.coordinateY(), local.coordinateZ() * moments.coordinateZ());
        return definition.rotation().toBody(result);
    }
    double bank() {
        var vertical = VehicleVector.UP.rotate(new Quaterniond(orientation).conjugate());
        return Math.atan2(vertical.coordinateX(), vertical.coordinateY());
    }
    VehicleVector forward() { return new VehicleVector(0, 0, 1).rotate(orientation); }
    VehicleVector up() { return VehicleVector.UP.rotate(orientation); }
    VehicleVector localVelocity() { return velocity.rotate(new Quaterniond(orientation).conjugate()); }
    boolean resting() { return (grounded || floating) && velocity.length() < 0.03 && angularVelocity.length() < 0.03 && !engineRunning; }
}
