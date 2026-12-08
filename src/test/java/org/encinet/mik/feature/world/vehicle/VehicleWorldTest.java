package org.encinet.mik.feature.world.vehicle;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.WorldBorder;
import org.bukkit.block.Block;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.data.Levelled;
import org.bukkit.entity.LivingEntity;
import org.bukkit.util.BoundingBox;
import org.bukkit.util.VoxelShape;
import org.joml.Quaterniond;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class VehicleWorldTest {
    @Test void respectsLocalVoxelShapeAndStopsHighSpeedMotion() {
        TestWorld test = new TestWorld();
        test.solid(0, 10, 0, new BoundingBox(0, 0, 0, 0.125, 1, 1));
        VehicleBody body = VehicleFixtures.body(VehicleDefinition.Kind.CAR, new VehicleVector(-3, 10, 0));
        body.velocity = new VehicleVector(40, 0, 0);
        new VehicleWorld(test.world, List.of()).move(body,
                new VehiclePhysics.Motion(new VehicleVector(10, 0, 0), new Quaterniond()));
        assertTrue(body.origin().coordinateX() < -1 && body.origin().coordinateX() > -1.1, "origin=" + body.origin());
        assertEquals(0, body.velocity.coordinateX(), 1.0E-9);
        assertTrue(body.blocked);
        assertTrue(body.health < 100);
    }

    @Test void motorcycleDropsOntoItsTyresAndKeepsContactAsItBanksEvenWithLowSupportMarkers() throws Exception {
        var test = new TestWorld();
        var floor = VehicleCollision.Box.axisAligned(new VehicleVector(-150, -2, -150), new VehicleVector(150, 0, 150));
        var world = new VehicleWorld(test.world, List.of(floor));
        var physics = new VehiclePhysics();
        var ground = VehicleFixtures.environment(0, -100);
        try (var h = new VehicleEditorHarness()) {
            h.editor.create(h.player, "road_test", VehicleDefinition.Kind.MOTORCYCLE, VehicleModelEditor.Source.NEW);
            h.editor.mutate(h.player, draft -> {
                for (int i = 0; i < 2; i++) draft.support("set", i,
                        draft.position("supports", i, false).add(new VehicleVector(0, -1, 0)));
            });
            h.click("apply");
            var body = new VehicleBody(h.saved.get(), new VehicleVector(0, .7, 0), new Quaterniond());
            var placed = world.groundPlacement(body, .5);
            assertEquals(0, placed.coordinateY(), 1.0E-6);
            var input = new VehicleInput(0, 0, false, true);
            world.move(body, physics.step(body, input, ground, .01));
            assertFalse(body.grounded);
            for (int i = 0; i < 200; i++) world.move(body, physics.step(body, input, ground, .01));
            assertTrue(body.grounded);
            assertEquals(0, underside(body), .007);
            body.engineRunning = true;
            VehicleControls.apply(body, new VehicleControls.Select(VehicleTransmission.Selector.D));
            for (int i = 0; i < 300; i++) world.move(body, physics.step(body, new VehicleInput(1, 0, false, true), ground, .01));
            for (int i = 0; i < 80; i++) world.move(body, physics.step(body, new VehicleInput(1, 1, false, true), ground, .01));
            assertTrue(body.bank() > .2, "bank " + body.bank());
            assertEquals(0, underside(body), .012);
        }
    }

    private static double underside(VehicleBody body) {
        return body.boxes(body.orientation).stream().mapToDouble(box -> box.center().coordinateY() - box.extent().coordinateY()).min().orElseThrow();
    }

    @Test void unloadedChunksAreSolidWithoutReadingTheirBlocks() {
        TestWorld test = new TestWorld();
        test.maximumChunkX = 0;
        VehicleBody body = VehicleFixtures.body(VehicleDefinition.Kind.CAR, new VehicleVector(13, 10, 0));
        body.velocity = new VehicleVector(20, 0, 0);
        new VehicleWorld(test.world, List.of()).move(body,
                new VehiclePhysics.Motion(new VehicleVector(10, 0, 0), new Quaterniond()));
        assertTrue(body.origin().coordinateX() < 15, "origin=" + body.origin());
        assertEquals(0, test.unloadedReads);
    }

    @Test void wallContactSlidesRatherThanRemovingTangentialTravel() {
        TestWorld test = new TestWorld();
        for (int blockZ = -5; blockZ <= 5; blockZ++) test.solid(0, 10, blockZ, new BoundingBox(0, 0, 0, 1, 1, 1));
        VehicleBody body = VehicleFixtures.body(VehicleDefinition.Kind.CAR, new VehicleVector(-3, 10, 0));
        body.velocity = new VehicleVector(20, 0, 8);
        new VehicleWorld(test.world, List.of()).move(body,
                new VehiclePhysics.Motion(new VehicleVector(10, 0, 2), new Quaterniond()));
        assertTrue(body.origin().coordinateX() < -1);
        assertTrue(body.origin().coordinateZ() > 1.9);
        assertEquals(8, body.velocity.coordinateZ(), 1.0E-9);
    }

    @Test void otherVehicleCollisionAndSpawnClearanceUseSameSolver() {
        TestWorld test = new TestWorld();
        var parked = VehicleCollision.Box.axisAligned(new VehicleVector(0, 10, -2), new VehicleVector(2, 11, 2));
        VehicleWorld environment = new VehicleWorld(test.world, List.of(parked));
        var overlapping = VehicleFixtures.body(VehicleDefinition.Kind.CAR, new VehicleVector(1, 10, 0));
        assertFalse(environment.clear(overlapping));
        var clear = VehicleFixtures.body(VehicleDefinition.Kind.CAR, new VehicleVector(-5, 10, 0));
        assertTrue(environment.clear(clear));
    }

    @Test void vehicleBroadPhaseIncludesWholeSweepAndRotatedExtents() {
        TestWorld test = new TestWorld();
        var wall = VehicleCollision.Box.axisAligned(new VehicleVector(20, 10, -4), new VehicleVector(20.1, 12, 4));
        var body = VehicleFixtures.body(VehicleDefinition.Kind.CAR, new VehicleVector(0, 10, 0));
        body.velocity = new VehicleVector(40, 0, 0);
        new VehicleWorld(test.world, List.of(wall)).move(body,
                new VehiclePhysics.Motion(new VehicleVector(30, 0, 0), new Quaterniond()));
        assertTrue(body.blocked);
        assertTrue(body.origin().coordinateX() < 20);

        var wing = VehicleCollision.Box.body(new VehicleDefinition.Collider(
                        VehicleVector.ZERO, new VehicleVector(8, 0.5, 0.5)),
                new VehicleVector(5, 10, -5), new Quaterniond().rotateY(Math.PI / 4));
        var overlapping = VehicleFixtures.body(VehicleDefinition.Kind.CAR, new VehicleVector(0, 10, 0));
        assertFalse(new VehicleWorld(test.world, List.of(wing)).clear(overlapping));
        var farAway = VehicleCollision.Box.axisAligned(new VehicleVector(100, 10, 100), new VehicleVector(101, 11, 101));
        assertTrue(new VehicleWorld(test.world, List.of(farAway)).clear(overlapping));
    }

    @Test void spawnClearanceIgnoresLivingEntities() {
        TestWorld test = new TestWorld();
        test.living(new BoundingBox(-7, 9, -2, -3, 12, 2));
        VehicleBody body = VehicleFixtures.body(VehicleDefinition.Kind.CAR, new VehicleVector(-5, 10, 0));
        assertTrue(new VehicleWorld(test.world, List.of(), _ -> true, (_, _) -> { }).clear(body),
                "A creature standing where the vehicle spawns must not block placement");
    }

    @Test void sweptEntityImpactIsReportedAndBlocksTheVehicle() {
        TestWorld test = new TestWorld();
        TestWorld.TestLiving target = test.living(new BoundingBox(0, 10, -0.5, 0.5, 11, 0.5));
        VehicleBody body = VehicleFixtures.body(VehicleDefinition.Kind.CAR, new VehicleVector(-3, 10, 0));
        body.velocity = new VehicleVector(20, 0, 0);
        Map<UUID, VehicleWorld.Impact> impacts = new HashMap<>();
        new VehicleWorld(test.world, List.of(), _ -> true,
                (entity, impact) -> impacts.put(entity.getUniqueId(), impact)).move(body,
                new VehiclePhysics.Motion(new VehicleVector(5, 0, 0), new Quaterniond()));
        assertTrue(body.blocked);
        assertTrue(body.origin().coordinateX() < 0);
        VehicleWorld.Impact impact = impacts.get(target.entity.getUniqueId());
        assertEquals(20, impact.speed(), 1.0E-9);
        assertEquals(1, impact.direction().coordinateX(), 1.0E-9, "Knockback follows the travel direction");
        assertEquals(0, impact.direction().coordinateZ(), 1.0E-9);
    }

    @Test void excludedEntityDoesNotBlockOrReceiveAnImpact() {
        TestWorld test = new TestWorld();
        TestWorld.TestLiving passenger = test.living(new BoundingBox(0, 10, -0.5, 0.5, 11, 0.5));
        VehicleBody body = VehicleFixtures.body(VehicleDefinition.Kind.CAR, new VehicleVector(-3, 10, 0));
        body.velocity = new VehicleVector(20, 0, 0);
        new VehicleWorld(test.world, List.of(), entity -> entity != passenger.entity,
                (_, _) -> fail("Excluded entity received an impact")).move(body,
                new VehiclePhysics.Motion(new VehicleVector(5, 0, 0), new Quaterniond()));
        assertFalse(body.blocked);
        assertEquals(2, body.origin().coordinateX(), 1.0E-6);
    }

    @Test void entityImpactDamageUsesTheVehicleCollisionThreshold() {
        assertEquals(0, VehicleModule.impactDamage(4));
        assertEquals(0.7, VehicleModule.impactDamage(5), 1.0E-9);
        assertEquals(0, VehicleModule.impactDamage(Double.POSITIVE_INFINITY));
    }

    @Test void entityKnockbackScalesWithImpactSpeedAndOnlyAboveTheThreshold() {
        assertEquals(0, VehicleModule.impactKnockback(4), "Hits at the threshold do not shove the target");
        assertEquals(2, VehicleModule.impactKnockback(5), 1.0E-9);
        assertEquals(3, VehicleModule.impactKnockback(9), 1.0E-9);
        assertEquals(3, VehicleModule.impactKnockback(50), 1.0E-9, "Knockback is capped");
        assertEquals(0, VehicleModule.impactKnockback(Double.POSITIVE_INFINITY));
        assertEquals(0.25, VehicleModule.impactKnockbackLift(20), 1.0E-9);
        assertEquals(0, VehicleModule.impactKnockbackLift(3), 1.0E-9, "Slow hits keep the target grounded");
    }

    @Test void waterColumnProducesDepthAndDryBlocksDoNot() {
        TestWorld test = new TestWorld();
        test.water(0, 10, 0);
        test.water(0, 11, 0);
        VehicleWorld environment = new VehicleWorld(test.world, List.of());
        assertTrue(environment.waterDepth(new VehicleVector(0.5, 10.2, 0.5)) > 1.5);
        assertEquals(0, environment.waterDepth(new VehicleVector(1.5, 10.2, 0.5)));
    }

    private static final class TestWorld {
        private record Position(int coordinateX, int coordinateY, int coordinateZ) { }
        private record Cell(Material material, BoundingBox shape) { }
        final Map<Position, Cell> cells = new HashMap<>();
        final List<TestLiving> livingEntities = new ArrayList<>();
        final World world;
        int maximumChunkX = Integer.MAX_VALUE;
        int unloadedReads;

        TestWorld() {
            WorldBorder border = proxy(WorldBorder.class, (name, _) -> switch (name) {
                case "getSize" -> 60000000.0;
                case "getCenter" -> new Location(null, 0, 0, 0);
                default -> null;
            });
            world = proxy(World.class, (name, arguments) -> switch (name) {
                case "isChunkLoaded" -> (int) arguments[0] <= maximumChunkX;
                case "getMinHeight" -> -64;
                case "getMaxHeight" -> 320;
                case "getWorldBorder" -> border;
                case "getNearbyEntities" -> livingEntities.stream().map(entity -> entity.entity).toList();
                case "getBlockAt" -> {
                    int blockX = (int) arguments[0];
                    if ((blockX >> 4) > maximumChunkX) unloadedReads++;
                    yield block(new Position(blockX, (int) arguments[1], (int) arguments[2]));
                }
                default -> null;
            });
        }
        void solid(int blockX, int blockY, int blockZ, BoundingBox shape) {
            cells.put(new Position(blockX, blockY, blockZ), new Cell(Material.STONE, shape));
        }
        void water(int blockX, int blockY, int blockZ) {
            cells.put(new Position(blockX, blockY, blockZ), new Cell(Material.WATER, null));
        }
        TestLiving living(BoundingBox bounds) {
            TestLiving entity = new TestLiving(bounds);
            livingEntities.add(entity);
            return entity;
        }
        private Block block(Position position) {
            Cell cell = cells.getOrDefault(position, new Cell(Material.AIR, null));
            VoxelShape shape = proxy(VoxelShape.class, (name, _) -> name.equals("getBoundingBoxes")
                    ? cell.shape() == null ? List.of() : List.of(cell.shape()) : null);
            BlockData data = cell.material() == Material.WATER ? proxy(Levelled.class, (name, _) -> name.equals("getLevel") ? 0 : null)
                    : proxy(BlockData.class, (_, _) -> null);
            return proxy(Block.class, (name, _) -> switch (name) {
                case "getType" -> cell.material();
                case "getCollisionShape" -> shape;
                case "getBlockData" -> data;
                default -> null;
            });
        }
        private interface Method { Object invoke(String name, Object[] arguments); }
        static final class TestLiving {
            final UUID uuid = UUID.randomUUID();
            final LivingEntity entity;
            TestLiving(BoundingBox bounds) {
                entity = proxy(LivingEntity.class, (name, _) -> switch (name) {
                    case "getBoundingBox" -> bounds;
                    case "getUniqueId" -> uuid;
                    case "isValid" -> true;
                    case "isDead" -> false;
                    default -> null;
                });
            }
        }
        private static <Value> Value proxy(Class<Value> type, Method method) {
            return type.cast(Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type},
                    (_, called, arguments) -> method.invoke(called.getName(), arguments)));
        }
    }
}
