package org.encinet.mik.feature.world.vehicle;

import org.joml.Quaterniond;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class VehiclePhysicsTest {
    @Test void carAcceleratesThroughPowertrainAndBrakesWithoutReversing() {
        VehicleBody body = VehicleFixtures.body(VehicleDefinition.Kind.CAR, VehicleVector.ZERO);
        body.engineRunning = true;
        body.transmission.select(VehicleTransmission.Selector.D, 0, body.definition.engine());
        var environment = VehicleFixtures.environment(0, -100);
        VehicleFixtures.simulate(body, new VehicleInput(1, 0, false, true), environment, 600);
        assertTrue(body.velocity.coordinateZ() > 5, "speed=" + body.velocity);
        double fuel = body.fuel;
        VehicleFixtures.simulate(body, new VehicleInput(-1, 0, false, true), environment, 400);
        assertTrue(Math.abs(body.velocity.coordinateZ()) < 0.5, "speed=" + body.velocity);
        assertTrue(body.velocity.coordinateZ() > -0.1);
        assertTrue(body.fuel < fuel);
    }

    @Test void theStarterMotorcycleBanksIntoEitherTurnAndRightsItselfWhenSteeringIsReleased() throws Exception {
        try (var h = new VehicleEditorHarness()) {
            h.editor.create(h.player, "bike", VehicleDefinition.Kind.MOTORCYCLE, VehicleModelEditor.Source.NEW);
            h.click("apply");
            var model = h.saved.get();
            assertEquals(2, model.supports().size());
            assertFalse(model.parts().isEmpty());
            assertEquals(45, model.maximumLean());
            assertEquals(2, model.seats().size());
            assertTrue(model.seats().getFirst().driver());
            assertFalse(model.seats().getLast().driver());
            assertTrue(model.seats().getLast().position().coordinateZ() < model.seats().getFirst().position().coordinateZ());
            var ground = VehicleFixtures.environment(0, -100);
            for (int side : new int[]{-1, 1}) {
                var body = new VehicleBody(model, VehicleVector.ZERO, new Quaterniond());
                body.engineRunning = true;
                VehicleControls.apply(body, new VehicleControls.Select(VehicleTransmission.Selector.D));
                VehicleFixtures.simulate(body, new VehicleInput(1, 0, false, true), ground, 300);
                assertTrue(body.velocity.coordinateZ() > 5);
                VehicleFixtures.simulate(body, new VehicleInput(1, side, false, true), ground, 100);
                assertTrue(body.forward().coordinateX() * side < -.1, "heading " + body.forward());
                assertTrue(Math.toDegrees(body.bank()) * side > 12, "bank " + Math.toDegrees(body.bank()));
                VehicleFixtures.simulate(body, new VehicleInput(0, 0, false, true), ground, 250);
                assertTrue(Math.abs(Math.toDegrees(body.bank())) < 3, "released " + Math.toDegrees(body.bank()));
            }
            var parked = new VehicleBody(model, VehicleVector.ZERO, new Quaterniond());
            VehicleFixtures.simulate(parked, new VehicleInput(0, 1, false, true), ground, 200);
            assertEquals(0, parked.bank(), .01);
            var airborne = new VehicleBody(model, new VehicleVector(0, 100, 0), new Quaterniond().rotateZ(.3));
            airborne.velocity = new VehicleVector(0, 0, 15);
            VehicleFixtures.simulate(airborne, new VehicleInput(1, -1, false, true), ground, 80);
            assertEquals(.3, airborne.bank(), 1.0E-8);
            assertFalse(airborne.grounded);
        }
    }

    @Test void aTwoWheeledRoadModelUsesItsConfiguredLeanRegardlessOfTheTypeLabel() {
        var draft = VehicleModelDraft.create("custom_road", VehicleDefinition.Kind.MOTORCYCLE);
        draft.set("kind", "CAR");
        var ground = VehicleFixtures.environment(0, -100);
        for (int limit : new int[]{0, 20}) {
            draft.set("maximum-lean", Integer.toString(limit));
            var body = new VehicleBody(draft.validate(), VehicleVector.ZERO, new Quaterniond());
            body.engineRunning = true;
            VehicleControls.apply(body, new VehicleControls.Select(VehicleTransmission.Selector.D));
            body.velocity = new VehicleVector(0, 0, 14);
            VehicleFixtures.simulate(body, new VehicleInput(1, 1, false, true), ground, 140);
            double bank = Math.toDegrees(body.bank());
            if (limit == 0) assertEquals(0, bank, 1);
            else assertTrue(bank > 6 && bank <= limit + 2, "configured bank " + bank);
        }
    }

    @Test void reverseRequiresExplicitGearAndStillUsesForwardThrottle() {
        VehicleBody body = VehicleFixtures.body(VehicleDefinition.Kind.CAR, VehicleVector.ZERO);
        body.engineRunning = true;
        body.transmission.select(VehicleTransmission.Selector.R, 0, body.definition.engine());
        VehicleFixtures.simulate(body, new VehicleInput(1, 0, false, true), VehicleFixtures.environment(0, -100), 300);
        assertTrue(body.velocity.coordinateZ() < -2, "speed=" + body.velocity);
        assertEquals(-1, body.transmission.gear);
    }

    @Test void airborneCarCannotGenerateGroundTractionOrSteering() {
        VehicleBody body = VehicleFixtures.body(VehicleDefinition.Kind.CAR, new VehicleVector(0, 100, 0));
        body.engineRunning = true;
        body.transmission.gear = 1;
        body.transmission.selector = VehicleTransmission.Selector.D;
        VehicleFixtures.simulate(body, new VehicleInput(1, 1, false, true), VehicleFixtures.environment(0, -100), 100);
        assertEquals(0, body.velocity.coordinateX(), 1.0E-8);
        assertEquals(0, body.velocity.coordinateZ(), 1.0E-8);
        assertTrue(body.velocity.coordinateY() < -5);
        assertEquals(0, body.angularVelocity.length(), 1.0E-8);
    }

    @Test void boatFloatsAndUsesWaterThrustRatherThanGroundTires() {
        VehicleBody body = VehicleFixtures.body(VehicleDefinition.Kind.BOAT, VehicleVector.ZERO);
        body.engineRunning = true;
        var environment = VehicleFixtures.environment(-100, 2);
        VehicleFixtures.simulate(body, new VehicleInput(1, 0, false, true), environment, 800);
        assertTrue(body.floating);
        assertFalse(body.grounded);
        assertTrue(body.origin().coordinateY() > 0.5 && body.origin().coordinateY() < 2.5, "origin=" + body.origin());
        assertTrue(body.velocity.coordinateZ() > 1);
        assertTrue(Math.abs(body.velocity.coordinateY()) < 0.1);
    }

    @Test void dryBoatDoesNotProducePropulsion() {
        VehicleBody body = VehicleFixtures.body(VehicleDefinition.Kind.BOAT, VehicleVector.ZERO);
        body.engineRunning = true;
        VehicleFixtures.simulate(body, new VehicleInput(1, 1, false, true), VehicleFixtures.environment(0, -100), 200);
        assertEquals(0, body.velocity.coordinateZ(), 1.0E-8);
        assertFalse(body.floating);
    }

    @Test void planeCannotHoverAndStallsAtExcessiveAngleOfAttack() {
        VehicleBody body = VehicleFixtures.body(VehicleDefinition.Kind.PLANE, new VehicleVector(0, 100, 0));
        var environment = VehicleFixtures.environment(0, -100);
        new VehiclePhysics().step(body, new VehicleInput(0, 0, false, true), environment, 0.01);
        assertTrue(body.velocity.coordinateY() < 0);
        body.velocity = new VehicleVector(0, -20, 40);
        new VehiclePhysics().step(body, new VehicleInput(0, 0, false, true), environment, 0.01);
        assertTrue(body.stalled);
        assertTrue(Double.isFinite(body.velocity.length()));
    }

    @Test void powerlessPlaneRetainsMomentumAndFuelStopsEngine() {
        VehicleBody body = VehicleFixtures.body(VehicleDefinition.Kind.PLANE, new VehicleVector(0, 100, 0));
        body.velocity = new VehicleVector(0, 0, 30);
        body.engineRunning = true;
        body.fuel = 0;
        new VehiclePhysics().step(body, VehicleInput.EMPTY, VehicleFixtures.environment(0, -100), 0.01);
        assertFalse(body.engineRunning);
        assertTrue(body.velocity.coordinateZ() > 29);
    }

    @Test void centerOfMassRotationDoesNotMoveItsPhysicalPosition() {
        VehicleBody body = VehicleFixtures.body(VehicleDefinition.Kind.CAR, VehicleVector.ZERO);
        VehicleVector center = body.position;
        body.orientation.set(new Quaterniond().rotateZ(0.5));
        assertEquals(center, body.position);
        assertEquals(center.coordinateX(), body.point(body.definition.centerOfMass()).coordinateX(), 1.0E-9);
        assertEquals(center.coordinateY(), body.point(body.definition.centerOfMass()).coordinateY(), 1.0E-9);
    }
}
