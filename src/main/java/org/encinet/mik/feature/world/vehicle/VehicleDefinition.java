package org.encinet.mik.feature.world.vehicle;

import org.joml.Matrix4f;
import org.joml.Matrix4fc;

import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Map;

record VehicleDefinition(String id, Kind kind, double mass, VehicleVector centerOfMass,
                         VehicleVector inertia, List<Collider> colliders, List<Seat> seats,
                         List<VehicleVector> supports, double supportLength, double grip,
                         double maximumSpeed, double fuelCapacity, double consumption,
                         Engine engine, double buoyancy, double wingArea, double lift,
                         List<Part> parts, VehicleModelRotation rotation, double maximumLean) {
    enum Drive {
        ROAD(2), WATER(3), FLIGHT(3);
        final int minimumSupports;
        Drive(int minimumSupports) { this.minimumSupports = minimumSupports; }
    }
    enum Kind {
        CAR(Drive.ROAD, 1200, 240, 0), MOTORCYCLE(Drive.ROAD, 220, 75, 45),
        BOAT(Drive.WATER, 1800, 240, 0), PLANE(Drive.FLIGHT, 900, 1100, 0);
        final Drive drive;
        final double defaultMass;
        final double defaultTorque;
        final double defaultLean;
        Kind(Drive drive, double defaultMass, double defaultTorque, double defaultLean) {
            this.drive = drive;
            this.defaultMass = defaultMass;
            this.defaultTorque = defaultTorque;
            this.defaultLean = defaultLean;
        }
        boolean hasGearbox() { return drive == Drive.ROAD; }
    }
    enum PartKind { BLOCK, ITEM, TEXT }
    enum Animation { BODY, FRONT_WHEEL, WHEEL, PROPELLER, RUDDER }
    static final double INERTIA_LIMIT = 100000000;
    static final Map<String, Double> SCALAR_LIMITS = Map.ofEntries(
            Map.entry("mass", 1000000.0), Map.entry("support-length", 2.0), Map.entry("grip", 3.0), Map.entry("maximum-speed", 80.0),
            Map.entry("fuel.capacity", 1000000.0), Map.entry("fuel.consumption", 1000.0), Map.entry("buoyancy", 100.0),
            Map.entry("wing-area", 1000.0), Map.entry("lift", 10.0), Map.entry("engine.torque", 100000.0),
            Map.entry("engine.idle-rpm", 10000.0), Map.entry("engine.redline-rpm", 50000.0), Map.entry("engine.inertia", 100.0),
            Map.entry("engine.wheel-radius", 4.0), Map.entry("engine.final-drive", 20.0), Map.entry("engine.reverse-ratio", 20.0),
            Map.entry("engine.shift-seconds", 5.0), Map.entry("maximum-lean", 70.0));

    record Collider(VehicleVector center, VehicleVector halfSize) {
        Collider {
            Objects.requireNonNull(center);
            Objects.requireNonNull(halfSize);
            positive(halfSize.coordinateX(), "collider.x", 16);
            positive(halfSize.coordinateY(), "collider.y", 16);
            positive(halfSize.coordinateZ(), "collider.z", 16);
            if (center.length() + halfSize.length() > 24) throw new IllegalArgumentException("Collider exceeds 24 blocks");
        }
    }

    static final int MAX_SEATS = 16;
    record Seat(VehicleVector position, VehicleVector exit, boolean driver, String name) {
        Seat(VehicleVector position, VehicleVector exit, boolean driver) { this(position, exit, driver, ""); }
        Seat {
            Objects.requireNonNull(position);
            Objects.requireNonNull(exit);
            if (position.length() > 24 || exit.length() > 24) throw new IllegalArgumentException("Seat exceeds 24 blocks");
            name = cleanName(name);
        }
        static String cleanName(String value) {
            String name = value.strip();
            if (name.codePointCount(0, name.length()) > 32 || name.codePoints().anyMatch(Character::isISOControl))
                throw new IllegalArgumentException("Use a single line of at most 32 characters");
            return name;
        }
    }

    record Engine(double peakTorque, double idleRpm, double redlineRpm, double inertia,
                  double wheelRadius, double finalDrive, double reverseRatio, List<Double> ratios,
                  double shiftSeconds) {
        Engine {
            scalar("engine.torque", peakTorque);
            scalar("engine.idle-rpm", idleRpm);
            scalar("engine.redline-rpm", redlineRpm);
            if (redlineRpm <= idleRpm * 1.5) throw new IllegalArgumentException("Redline too close to idle");
            scalar("engine.inertia", inertia);
            scalar("engine.wheel-radius", wheelRadius);
            scalar("engine.final-drive", finalDrive);
            scalar("engine.reverse-ratio", reverseRatio);
            scalar("engine.shift-seconds", shiftSeconds);
            ratios = List.copyOf(ratios);
            if (ratios.isEmpty() || ratios.size() > 12) throw new IllegalArgumentException("Use 1..12 forward gears");
            double previous = Double.POSITIVE_INFINITY;
            for (double ratio : ratios) {
                positive(ratio, "gear ratio", 20);
                if (ratio >= previous) throw new IllegalArgumentException("Gear ratios must decrease");
                previous = ratio;
            }
        }
        double ratio(int gear) { return gear == 0 ? 0 : (gear < 0 ? -reverseRatio : ratios.get(gear - 1)) * finalDrive; }
    }

    record Part(PartKind kind, String payload, Matrix4fc transform, Animation animation,
                String billboard, String itemTransform, String alignment, int blockLight, int skyLight,
                int background, int lineWidth, byte textOpacity, boolean shadow, boolean seeThrough) {
        Part {
            Objects.requireNonNull(kind);
            Objects.requireNonNull(payload);
            Objects.requireNonNull(animation);
            transform = new Matrix4f(transform);
            float[] values = transform.get(new float[16]);
            for (float value : values) if (!Float.isFinite(value)) throw new IllegalArgumentException("Non-finite model matrix");
            if (Math.abs(transform.m03()) > 1.0E-6 || Math.abs(transform.m13()) > 1.0E-6
                    || Math.abs(transform.m23()) > 1.0E-6 || Math.abs(transform.m33() - 1) > 1.0E-6)
                throw new IllegalArgumentException("Model matrix must be affine");
            for (int column = 0; column < 3; column++)
                if (transform.getColumn(column, new org.joml.Vector4f()).length() > 24)
                    throw new IllegalArgumentException("Model scale exceeds 24 blocks");
            if (new org.joml.Vector3f(transform.m30(), transform.m31(), transform.m32()).length() > 24)
                throw new IllegalArgumentException("Model offset exceeds 24 blocks");
            if (payload.length() > 131072 || lineWidth < 1 || lineWidth > 2048
                    || blockLight < -1 || blockLight > 15 || skyLight < -1 || skyLight > 15)
                throw new IllegalArgumentException("Invalid display properties");
            org.bukkit.entity.Display.Billboard.valueOf(billboard);
            org.bukkit.entity.ItemDisplay.ItemDisplayTransform.valueOf(itemTransform);
            org.bukkit.entity.TextDisplay.TextAlignment.valueOf(alignment);
        }
        Part transformedBy(Matrix4fc basis) {
            return new Part(kind, payload, new Matrix4f(basis).mul(transform), animation, billboard, itemTransform,
                    alignment, blockLight, skyLight, background, lineWidth, textOpacity, shadow, seeThrough);
        }

        @Override public Matrix4fc transform() { return new Matrix4f(transform); }
    }

    static boolean validId(String id) { return id != null && id.matches("[a-z0-9][a-z0-9_-]{0,47}"); }

    VehicleDefinition {
        if (!validId(id)) throw new IllegalArgumentException("Invalid model id");
        Objects.requireNonNull(kind);
        Objects.requireNonNull(centerOfMass);
        Objects.requireNonNull(inertia);
        Objects.requireNonNull(engine);
        scalar("mass", mass);
        vector("inertia", inertia);
        vector("center-of-mass", centerOfMass);
        scalar("support-length", supportLength);
        scalar("grip", grip);
        scalar("maximum-speed", maximumSpeed);
        scalar("fuel.capacity", fuelCapacity);
        scalar("fuel.consumption", consumption);
        scalar("buoyancy", buoyancy);
        scalar("wing-area", wingArea);
        scalar("lift", lift);
        colliders = List.copyOf(colliders);
        seats = List.copyOf(seats);
        supports = List.copyOf(supports);
        parts = List.copyOf(parts);
        Objects.requireNonNull(rotation);
        scalar("maximum-lean", maximumLean);
        if (colliders.size() > 16 || parts.isEmpty() || parts.size() > 128
                || seats.isEmpty() || seats.size() > MAX_SEATS || supports.size() < kind.drive.minimumSupports || supports.size() > 16)
            throw new IllegalArgumentException("Invalid component count");
        if (seats.stream().filter(Seat::driver).count() != 1) throw new IllegalArgumentException("Exactly one driver seat required");
        if (supports.stream().anyMatch(point -> point.length() > 24))
            throw new IllegalArgumentException("Physics points exceed 24 blocks");
    }

    static VehicleDefinition preset(String id, Kind kind, List<Part> parts, Collider bounds) {
        VehicleVector half = bounds.halfSize();
        VehicleVector center = bounds.center();
        double axleHeight = center.coordinateY() - half.coordinateY() + 0.3;
        List<VehicleVector> supports = kind == Kind.MOTORCYCLE ? List.of(
                new VehicleVector(center.coordinateX(), axleHeight, center.coordinateZ() + half.coordinateZ() * 0.75),
                new VehicleVector(center.coordinateX(), axleHeight, center.coordinateZ() - half.coordinateZ() * 0.75)) : List.of(
                new VehicleVector(center.coordinateX() - half.coordinateX() * 0.8, axleHeight, center.coordinateZ() + half.coordinateZ() * 0.75),
                new VehicleVector(center.coordinateX() + half.coordinateX() * 0.8, axleHeight, center.coordinateZ() + half.coordinateZ() * 0.75),
                new VehicleVector(center.coordinateX() - half.coordinateX() * 0.8, axleHeight, center.coordinateZ() - half.coordinateZ() * 0.75),
                new VehicleVector(center.coordinateX() + half.coordinateX() * 0.8, axleHeight, center.coordinateZ() - half.coordinateZ() * 0.75));
        var seat = new Seat(center.add(new VehicleVector(0, .1, 0)), center.add(new VehicleVector(half.coordinateX() + 1, 0, 0)), true);
        return preset(id, kind, parts, bounds, List.of(seat), supports);
    }

    static VehicleDefinition preset(String id, Kind kind, List<Part> parts, Collider bounds, List<Seat> seats, List<VehicleVector> supports) {
        var half = bounds.halfSize();
        double mass = kind.defaultMass;
        return new VehicleDefinition(id, kind, mass, bounds.center(),
                new VehicleVector(mass * (half.coordinateY() * half.coordinateY() + half.coordinateZ() * half.coordinateZ()) / 3,
                        mass * (half.coordinateX() * half.coordinateX() + half.coordinateZ() * half.coordinateZ()) / 3,
                        mass * (half.coordinateX() * half.coordinateX() + half.coordinateY() * half.coordinateY()) / 3),
                List.of(), seats, supports,
                0.3, 0.95, kind == Kind.PLANE ? 65 : 40, 100, 0.015,
                new Engine(kind.defaultTorque, 800, 6500, 0.5, 0.35, 3.8, 3.2,
                List.of(3.3, 2.1, 1.45, 1.05, 0.82), 0.3), 2.5, 16, 1.1, parts, VehicleModelRotation.LEVEL, kind.defaultLean);
    }

    static Kind parseKind(String input) { return Kind.valueOf(input.toUpperCase(Locale.ROOT)); }
    static void scalar(String field, double value) {
        Double maximum = SCALAR_LIMITS.get(field);
        if (maximum == null) throw new IllegalArgumentException("Unknown scalar field: " + field);
        if (field.equals("maximum-lean") && value == 0) return;
        positive(value, field, maximum);
    }
    static void vector(String field, VehicleVector value) {
        if (field.equals("center-of-mass")) {
            if (value.length() > 24) throw new IllegalArgumentException("Center of mass exceeds 24 blocks");
        } else if (field.equals("inertia")) {
            positive(value.coordinateX(), "inertia.x", INERTIA_LIMIT);
            positive(value.coordinateY(), "inertia.y", INERTIA_LIMIT);
            positive(value.coordinateZ(), "inertia.z", INERTIA_LIMIT);
        } else throw new IllegalArgumentException("Unknown vector field: " + field);
    }
    static void positive(double value, String name, double maximum) {
        if (!Double.isFinite(value) || value <= 0 || value > maximum)
            throw new IllegalArgumentException("Invalid " + name);
    }
}
