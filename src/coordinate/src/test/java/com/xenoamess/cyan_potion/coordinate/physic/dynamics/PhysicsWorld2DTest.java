package com.xenoamess.cyan_potion.coordinate.physic.dynamics;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PhysicsWorld2DTest {
    private static final double STEP = 1.0 / 64;
    private static final double EPSILON = 1e-9;
    private static final ColliderShape.Circle CIRCLE = new ColliderShape.Circle(0.5);

    @Test
    void integratesGravityAndAccumulatedForceAtTheConfiguredFixedStep() {
        double gravityY = -16;
        PhysicsWorld2D world = new PhysicsWorld2D(STEP, 0, gravityY);
        BodyHandle body = world.createBody(new BodyDefinition(BodyType.DYNAMIC, CIRCLE, 0, 20, 0, 0, 2,
                PhysicsMaterial.DEFAULT, false));

        world.applyImpulse(body, 4, 0);
        assertEquals(2, world.state(body).velocityX(), EPSILON);
        world.applyForce(body, 64, 0);
        world.applyForce(body, 64, 0);
        int steps = 8;
        for (int i = 0; i < steps; i++) {
            assertTrue(world.step().isEmpty());
        }

        BodyState result = world.state(body);
        assertEquals(STEP, world.stepSeconds());
        assertEquals(steps, world.tick());
        assertEquals(3, result.velocityX(), EPSILON);
        assertEquals(3 * steps * STEP, result.x(), EPSILON);
        assertEquals(gravityY * steps * STEP, result.velocityY(), EPSILON);
        assertEquals(20 + gravityY * STEP * STEP * steps * (steps + 1) / 2, result.y(), EPSILON);
    }

    @Test
    void elasticHeadOnCollisionConservesMomentumAndKineticEnergyAcrossUnequalMasses() {
        PhysicsWorld2D world = new PhysicsWorld2D(1.0 / 8, 0, 0);
        PhysicsMaterial elastic = new PhysicsMaterial(0, 1);
        BodyHandle lightBody = world.createBody(new BodyDefinition(BodyType.DYNAMIC, CIRCLE, -1, 0, 3, 0, 1,
                elastic, false));
        BodyHandle heavyBody = world.createBody(new BodyDefinition(BodyType.DYNAMIC, CIRCLE, 1, 0, -1, 0, 3,
                elastic, false));

        world.step();
        world.step();
        world.step();

        double lightVelocity = world.state(lightBody).velocityX();
        double heavyVelocity = world.state(heavyBody).velocityX();
        assertEquals(-3, lightVelocity, EPSILON);
        assertEquals(1, heavyVelocity, EPSILON);
        assertEquals(0, lightVelocity + 3 * heavyVelocity, EPSILON);
        assertEquals(6, (lightVelocity * lightVelocity + 3 * heavyVelocity * heavyVelocity) / 2, EPSILON);
    }

    @Test
    void circleSettlesOnStaticBoxAndFrictionSlowsSliding() {
        PhysicsWorld2D slippery = new PhysicsWorld2D(STEP, 0, -16);
        PhysicsWorld2D rough = new PhysicsWorld2D(STEP, 0, -16);
        PhysicsMaterial friction = new PhysicsMaterial(0.8, 0);
        ColliderShape.Box floorShape = new ColliderShape.Box(100, 1);
        BodyDefinition slipperyFloor = new BodyDefinition(BodyType.STATIC, floorShape, 0, -1, 0, 0, 0,
                PhysicsMaterial.DEFAULT, false);
        BodyHandle floor = rough.createBody(new BodyDefinition(BodyType.STATIC, floorShape, 0, -1, 0, 0, 0,
                friction, false));
        slippery.createBody(slipperyFloor);
        BodyHandle sliding = slippery.createBody(new BodyDefinition(BodyType.DYNAMIC, CIRCLE, 0, 3, 4, 0, 1,
                PhysicsMaterial.DEFAULT, false));
        BodyHandle slowing = rough.createBody(new BodyDefinition(BodyType.DYNAMIC, CIRCLE, 0, 3, 4, 0, 1,
                friction, false));
        BodyState initialFloor = rough.state(floor);

        for (int i = 0; i < 128; i++) {
            slippery.step();
            rough.step();
        }

        assertEquals(0.5, rough.state(slowing).y(), 0.02);
        assertEquals(0, rough.state(slowing).velocityY(), EPSILON);
        assertEquals(4, slippery.state(sliding).velocityX(), EPSILON);
        assertEquals(0, rough.state(slowing).velocityX(), EPSILON);
        assertTrue(rough.state(slowing).x() < slippery.state(sliding).x());
        assertEquals(initialFloor, rough.state(floor));
    }

    @Test
    void staticFrictionHoldsBodyUnderSustainedSubthresholdForce() {
        PhysicsWorld2D world = new PhysicsWorld2D(STEP, 0, -10);
        PhysicsMaterial material = new PhysicsMaterial(0.5, 0);
        world.createBody(new BodyDefinition(BodyType.STATIC, new ColliderShape.Box(10, 1), 0, -1, 0, 0, 0,
                material, false));
        BodyHandle body = world.createBody(new BodyDefinition(BodyType.DYNAMIC, new ColliderShape.Box(0.5, 0.5),
                0, 0.5, 0, 0, 1, material, false));

        for (int i = 0; i < 64; i++) {
            world.applyForce(body, 4, 0);
            world.step();
            assertEquals(0, world.state(body).x(), EPSILON);
            assertEquals(0, world.state(body).velocityX(), EPSILON);
        }
    }

    @Test
    void movingKinematicBodyPushesDynamicBodyWithoutChangingItsOwnMotion() {
        PhysicsWorld2D world = new PhysicsWorld2D(0.25, 0, 0);
        BodyHandle mover = world.createBody(new BodyDefinition(BodyType.KINEMATIC, CIRCLE, -1.25, 0, 2, 0, 0,
                PhysicsMaterial.DEFAULT, false));
        BodyHandle dynamic = world.createBody(dynamicCircle(0, 0, 0));

        world.step();

        assertEquals(-0.75, world.state(mover).x(), EPSILON);
        assertEquals(2, world.state(mover).velocityX(), EPSILON);
        assertEquals(2, world.state(dynamic).velocityX(), EPSILON);
    }

    @Test
    void sensorEventsStayOrderedByPairWhenSweepOrderChanges() {
        PhysicsWorld2D world = new PhysicsWorld2D(0.25, 0, 0);
        ColliderShape.Box sensorShape = new ColliderShape.Box(0.5, 0.5);
        BodyHandle left = world.createBody(new BodyDefinition(BodyType.STATIC, sensorShape, 0, 0, 0, 0, 0,
                PhysicsMaterial.DEFAULT, true));
        BodyHandle right = world.createBody(new BodyDefinition(BodyType.STATIC, sensorShape, 6, 0, 0, 0, 0,
                PhysicsMaterial.DEFAULT, true));
        BodyHandle first = world.createBody(dynamicCircle(0, 0, 0));
        BodyHandle second = world.createBody(dynamicCircle(6, 0, 0));

        assertEquals(List.of(new ContactEvent(1, ContactEvent.Type.BEGIN, left, first, true),
                new ContactEvent(1, ContactEvent.Type.BEGIN, right, second, true)), world.step());
        world.setVelocity(first, 24, 0);
        world.setVelocity(second, -24, 0);
        assertEquals(List.of(new ContactEvent(2, ContactEvent.Type.END, left, first, true),
                new ContactEvent(2, ContactEvent.Type.BEGIN, left, second, true),
                new ContactEvent(2, ContactEvent.Type.BEGIN, right, first, true),
                new ContactEvent(2, ContactEvent.Type.END, right, second, true)), world.step());
        assertEquals(6, world.state(first).x(), EPSILON);
        assertEquals(24, world.state(first).velocityX(), EPSILON);
        assertEquals(0, world.state(second).x(), EPSILON);
        assertEquals(-24, world.state(second).velocityX(), EPSILON);

        world.setVelocity(first, 0, 0);
        world.setVelocity(second, 0, 0);
        assertTrue(world.step().isEmpty());
        assertEquals(List.of(new ContactEvent(3, ContactEvent.Type.END, right, first, true)), world.removeBody(first));
        assertTrue(world.step().isEmpty());
    }

    @Test
    void circleSensorKeepsContactThroughTangencyBeforeSeparating() {
        var world = new PhysicsWorld2D(1, 0, 0);
        var sensor = world.createBody(new BodyDefinition(BodyType.STATIC, new ColliderShape.Circle(2),
                0, 0, 0, 0, 0, PhysicsMaterial.DEFAULT, true));
        var moving = world.createBody(new BodyDefinition(BodyType.KINEMATIC, new ColliderShape.Circle(3),
                1, 1, 0, 0, 0, PhysicsMaterial.DEFAULT, false));
        assertEquals(List.of(new ContactEvent(1, ContactEvent.Type.BEGIN, sensor, moving, true)), world.step());

        world.setVelocity(moving, 2, 3);
        assertTrue(world.step().isEmpty());

        double outside = Math.nextUp(4.0);
        world.setVelocity(moving, 0, outside - 4);
        assertEquals(List.of(new ContactEvent(3, ContactEvent.Type.END, sensor, moving, true)), world.step());

        world.setVelocity(moving, -2, 1 - outside);
        assertEquals(List.of(new ContactEvent(4, ContactEvent.Type.BEGIN, sensor, moving, true)), world.step());
    }

    @Test
    void mergesStartingAndEndingSensorContactsInPairOrder() {
        var world = new PhysicsWorld2D(1, 0, 0);
        var right = world.createBody(new BodyDefinition(BodyType.STATIC, CIRCLE, 4, 0, 0, 0, 0,
                PhysicsMaterial.DEFAULT, true));
        var left = world.createBody(new BodyDefinition(BodyType.STATIC, CIRCLE, 0, 0, 0, 0, 0,
                PhysicsMaterial.DEFAULT, true));
        var fartherRight = world.createBody(new BodyDefinition(BodyType.STATIC, CIRCLE, 4.25, 0, 0, 0, 0,
                PhysicsMaterial.DEFAULT, true));
        var moving = world.createBody(new BodyDefinition(BodyType.KINEMATIC, CIRCLE, 0, 0, 0, 0, 0,
                PhysicsMaterial.DEFAULT, true));
        assertEquals(List.of(new ContactEvent(1, ContactEvent.Type.BEGIN, right, fartherRight, true),
                new ContactEvent(1, ContactEvent.Type.BEGIN, left, moving, true)), world.step());

        world.setVelocity(moving, 4, 0);
        assertEquals(List.of(new ContactEvent(2, ContactEvent.Type.BEGIN, right, moving, true),
                new ContactEvent(2, ContactEvent.Type.END, left, moving, true),
                new ContactEvent(2, ContactEvent.Type.BEGIN, fartherRight, moving, true)), world.step());
        assertEquals(List.of(new ContactEvent(2, ContactEvent.Type.END, right, moving, true),
                new ContactEvent(2, ContactEvent.Type.END, fartherRight, moving, true)), world.removeBody(moving));
        assertTrue(world.step().isEmpty());
    }

    @Test
    void movingSensorsStillIntegrateAndReportOrderedContactsWithoutSolidDynamicBodies() {
        PhysicsWorld2D world = new PhysicsWorld2D(1, 0, 0);
        BodyHandle left = world.createBody(new BodyDefinition(BodyType.STATIC, CIRCLE, 0, 0, 0, 0, 0,
                PhysicsMaterial.DEFAULT, false));
        BodyHandle right = world.createBody(new BodyDefinition(BodyType.STATIC, CIRCLE, 4, 0, 0, 0, 0,
                PhysicsMaterial.DEFAULT, false));
        BodyHandle kinematic = world.createBody(new BodyDefinition(BodyType.KINEMATIC, CIRCLE, -2, 0, 2, 0, 0,
                PhysicsMaterial.DEFAULT, true));
        BodyHandle dynamic = world.createBody(new BodyDefinition(BodyType.DYNAMIC, CIRCLE, 6, 0, 0, 0, 1,
                PhysicsMaterial.DEFAULT, true));
        world.applyForce(dynamic, -2, 0);

        assertEquals(List.of(new ContactEvent(1, ContactEvent.Type.BEGIN, left, kinematic, true),
                new ContactEvent(1, ContactEvent.Type.BEGIN, right, dynamic, true)), world.step());
        assertEquals(-2, world.state(dynamic).velocityX(), EPSILON);

        world.setVelocity(kinematic, 4, 0);
        world.setVelocity(dynamic, -4, 0);
        assertEquals(List.of(new ContactEvent(2, ContactEvent.Type.END, left, kinematic, true),
                new ContactEvent(2, ContactEvent.Type.BEGIN, left, dynamic, true),
                new ContactEvent(2, ContactEvent.Type.BEGIN, right, kinematic, true),
                new ContactEvent(2, ContactEvent.Type.END, right, dynamic, true)), world.step());
        assertEquals(4, world.state(kinematic).x(), EPSILON);
        assertEquals(0, world.state(dynamic).x(), EPSILON);
        assertEquals(-4, world.state(dynamic).velocityX(), EPSILON);
    }

    @Test
    void distanceJointStillSolvesWhenTheOnlyDynamicBodyIsASensor() {
        PhysicsWorld2D world = new PhysicsWorld2D(0.25, 0, 0);
        BodyHandle anchor = world.createBody(new BodyDefinition(BodyType.STATIC, CIRCLE, 0, 0, 0, 0, 0,
                PhysicsMaterial.DEFAULT, false));
        BodyHandle sensor = world.createBody(new BodyDefinition(BodyType.DYNAMIC, CIRCLE, 2, 0, 0, 0, 1,
                PhysicsMaterial.DEFAULT, true));
        assertTrue(world.step().isEmpty());

        DistanceJointHandle joint = world.createDistanceJoint(anchor, sensor, 2);
        world.setVelocity(sensor, 2, 0);
        assertTrue(world.step().isEmpty());
        assertEquals(2, world.state(sensor).x(), EPSILON);
        assertEquals(0, world.state(sensor).velocityX(), EPSILON);

        world.removeDistanceJoint(joint);
        world.setVelocity(sensor, 2, 0);
        assertTrue(world.step().isEmpty());
        assertEquals(2.5, world.state(sensor).x(), EPSILON);
    }

    @Test
    void keepsSensorJointAndContactEventsForASingleSolidBody() {
        var world = new PhysicsWorld2D(0.125, 0, -8);
        var anchor = world.createBody(new BodyDefinition(BodyType.STATIC, CIRCLE, 0, 2, 0, 0, 0,
                PhysicsMaterial.DEFAULT, true));
        var body = world.createBody(dynamicCircle(0, 1.25, 0));
        var joint = world.createDistanceJoint(anchor, body, 0.75);

        assertEquals(List.of(new ContactEvent(1, ContactEvent.Type.BEGIN, anchor, body, true)), world.step());
        assertEquals(1.25, world.state(body).y());
        assertEquals(0, world.state(body).velocityY());

        world.applyForce(body, 0, 16);
        assertTrue(world.step().isEmpty());
        assertEquals(1.25, world.state(body).y());
        assertEquals(0, world.state(body).velocityY());

        world.removeDistanceJoint(joint);
        assertTrue(world.step().isEmpty());
        assertEquals(1.125, world.state(body).y());
        assertEquals(-1, world.state(body).velocityY());

        assertEquals(List.of(new ContactEvent(4, ContactEvent.Type.END, anchor, body, true)), world.step());
        assertEquals(0.875, world.state(body).y());
    }

    @Test
    void addingAndReplacingTheOnlySolidDynamicBodyRetainsContactResponse() {
        PhysicsWorld2D world = new PhysicsWorld2D(1, 0, 0);
        BodyHandle wall = world.createBody(new BodyDefinition(BodyType.STATIC, CIRCLE, 0, 0, 0, 0, 0,
                PhysicsMaterial.DEFAULT, false));
        assertTrue(world.step().isEmpty());

        BodyHandle first = world.createBody(dynamicCircle(-2, 0, 1));
        assertEquals(List.of(new ContactEvent(2, ContactEvent.Type.BEGIN, wall, first, false)), world.step());
        assertEquals(0, world.state(first).velocityX(), EPSILON);
        assertEquals(List.of(new ContactEvent(2, ContactEvent.Type.END, wall, first, false)),
                world.removeBody(first));
        assertTrue(world.step().isEmpty());

        BodyHandle second = world.createBody(dynamicCircle(2, 0, -1));
        assertEquals(List.of(new ContactEvent(4, ContactEvent.Type.BEGIN, wall, second, false)), world.step());
        assertEquals(0, world.state(second).velocityX(), EPSILON);
    }

    @Test
    void removingAndReplacingSolidGeometryKeepsSensorEventsAndResponseIndependent() {
        var world = new PhysicsWorld2D(0.125, 0, -8);
        var box = new ColliderShape.Box(4, 0.5);
        var floorDefinition = new BodyDefinition(BodyType.STATIC, box, 0, -0.5, 0, 0, 0,
                PhysicsMaterial.DEFAULT, false);
        var floor = world.createBody(floorDefinition);
        var sensor = world.createBody(new BodyDefinition(BodyType.STATIC, box, 0, -0.5, 0, 0, 0,
                PhysicsMaterial.DEFAULT, true));
        var moving = world.createBody(dynamicCircle(0, 0.5, 0));

        assertEquals(List.of(new ContactEvent(1, ContactEvent.Type.BEGIN, floor, sensor, true),
                new ContactEvent(1, ContactEvent.Type.BEGIN, floor, moving, false),
                new ContactEvent(1, ContactEvent.Type.BEGIN, sensor, moving, true)), world.step());
        assertEquals(0, world.state(moving).velocityY());

        assertEquals(List.of(new ContactEvent(1, ContactEvent.Type.END, floor, sensor, true),
                new ContactEvent(1, ContactEvent.Type.END, floor, moving, false)), world.removeBody(floor));
        assertTrue(world.step().isEmpty());
        assertEquals(0.375, world.state(moving).y());
        assertEquals(-1, world.state(moving).velocityY());

        var replacement = world.createBody(floorDefinition);
        assertEquals(List.of(new ContactEvent(3, ContactEvent.Type.BEGIN, sensor, replacement, true),
                new ContactEvent(3, ContactEvent.Type.BEGIN, moving, replacement, false)), world.step());
        assertEquals(0, world.state(moving).velocityY());

        assertEquals(List.of(new ContactEvent(3, ContactEvent.Type.END, sensor, moving, true),
                new ContactEvent(3, ContactEvent.Type.END, sensor, replacement, true)), world.removeBody(sensor));
        assertTrue(world.step().isEmpty());
        assertEquals(0, world.state(moving).velocityY());
    }

    @Test
    void sensorIncludesContactCreatedByPositionCorrectionInThisStep() {
        PhysicsWorld2D world = new PhysicsWorld2D(STEP, 0, 0);
        ColliderShape.Box box = new ColliderShape.Box(0.5, 0.5);
        world.createBody(new BodyDefinition(BodyType.STATIC, box, -0.75, 0, 0, 0, 0,
                PhysicsMaterial.DEFAULT, false));
        BodyHandle body = world.createBody(dynamicCircle(0, 0, 0));
        BodyHandle sensor = world.createBody(new BodyDefinition(BodyType.STATIC, box, 1.015625, 0, 0, 0, 0,
                PhysicsMaterial.DEFAULT, true));

        List<ContactEvent> sensorEvents = world.step().stream().filter(ContactEvent::sensor).toList();

        assertTrue(world.state(body).x() > 0.015625);
        assertEquals(List.of(new ContactEvent(1, ContactEvent.Type.BEGIN, body, sensor, true)), sensorEvents);
    }

    @Test
    void circleCorrectionCanCreateAnotherContactWithinTheSamePass() {
        var settings = new PhysicsSolverSettings(1, 1, 0, 1, 0, 0);
        var world = new PhysicsWorld2D(STEP, 0, 0, settings);
        world.createBody(new BodyDefinition(BodyType.STATIC, CIRCLE, 0, 0, 0, 0, 0,
                PhysicsMaterial.DEFAULT, false));
        BodyHandle body = world.createBody(dynamicCircle(0.5, 0, 0));
        world.createBody(new BodyDefinition(BodyType.STATIC, CIRCLE, 1.65, 0.125, 0, 0, 0,
                PhysicsMaterial.DEFAULT, false));

        world.step();

        double distance = Math.hypot(1.65 - 0.9, 0.125);
        double correction = 0.8 * (1 - distance);
        assertEquals(0.9 - correction * (1.65 - 0.9) / distance, world.state(body).x(), EPSILON);
        assertEquals(-correction * 0.125 / distance, world.state(body).y(), EPSILON);
    }

    @Test
    void positionCorrectionChecksLaterPairsAtTheirUpdatedPositions() {
        var settings = new PhysicsSolverSettings(1, 1, 0, 1, 0, 0);
        var world = new PhysicsWorld2D(STEP, 0, 0, settings);
        var box = new ColliderShape.Box(0.5, 0.5);
        world.createBody(new BodyDefinition(BodyType.STATIC, box, -0.75, 0, 0, 0, 0,
                PhysicsMaterial.DEFAULT, false));
        world.createBody(new BodyDefinition(BodyType.DYNAMIC, box, 0, 0, 0, 0, 1,
                PhysicsMaterial.DEFAULT, true));
        BodyHandle body = world.createBody(dynamicCircle(0, 0, 0));
        world.createBody(new BodyDefinition(BodyType.KINEMATIC, box, 1.1, 0, 0, 0, 0,
                PhysicsMaterial.DEFAULT, false));

        world.step();

        // The left wall pushes the body to 0.2, creating an overlap with the right wall in the same pass.
        assertEquals(0.12, world.state(body).x(), EPSILON);
    }

    @Test
    void positionCorrectionUsesExactOverlapWhenRoundedBoundsTie() {
        var settings = new PhysicsSolverSettings(1, 1, 0, 1, 0, 0);
        var world = new PhysicsWorld2D(STEP, 0, 0, settings);
        double wallHalfWidth = Math.nextUp(0.5);
        var mover = world.createBody(new BodyDefinition(BodyType.DYNAMIC, new ColliderShape.Box(0.5, 0.5),
                0, 0, 0, 0, 1, PhysicsMaterial.DEFAULT, false));
        var wall = world.createBody(new BodyDefinition(BodyType.STATIC, new ColliderShape.Box(wallHalfWidth, 0.5),
                1, 0, 0, 0, 0, PhysicsMaterial.DEFAULT, false));

        assertEquals(1, 0.5 + wallHalfWidth);
        assertEquals(List.of(new ContactEvent(1, ContactEvent.Type.BEGIN, mover, wall, false)), world.step());
        assertEquals(-0.8 * (wallHalfWidth - 0.5), world.state(mover).x());
    }

    @Test
    void supportsAtThePositionToleranceAndCorrectsTheSameDepthAboveTolerance() {
        for (double tolerance : new double[]{0.125, 0.0625}) {
            var settings = new PhysicsSolverSettings(1, 1, tolerance, 1, 0, 0);
            var world = new PhysicsWorld2D(0.125, 0, -8, settings);
            var floor = world.createBody(new BodyDefinition(BodyType.STATIC, new ColliderShape.Box(4, 0.5),
                    0, -0.5, 0, 0, 0, PhysicsMaterial.DEFAULT, false));
            var supported = world.createBody(dynamicCircle(0, 0.375, 0));

            assertEquals(List.of(new ContactEvent(1, ContactEvent.Type.BEGIN, floor, supported, false)), world.step());

            assertEquals(0, world.state(supported).velocityY());
            double depth = 0.125;
            double firstCorrection = 0.8 * (depth - tolerance);
            assertEquals(0.375 + firstCorrection, world.state(supported).y(), EPSILON);

            assertTrue(world.step().isEmpty());
            assertEquals(0, world.state(supported).velocityY());
            assertEquals(0.375 + firstCorrection + 0.8 * (depth - firstCorrection - tolerance),
                    world.state(supported).y(), EPSILON);
        }
    }

    @Test
    void rechecksDepthWhenTheSameContactDeepensDuringMovement() {
        var settings = new PhysicsSolverSettings(1, 1, 0.125, 1, 0, 0);
        var world = new PhysicsWorld2D(1, 0, 0, settings);
        var box = new ColliderShape.Box(4, 0.5);
        var floor = world.createBody(new BodyDefinition(BodyType.STATIC, box,
                0, -0.5, 0, 0, 0, PhysicsMaterial.DEFAULT, false));
        var supported = world.createBody(dynamicCircle(0, 0.5, 0));
        var ceiling = world.createBody(new BodyDefinition(BodyType.KINEMATIC, box,
                0, 1.5, 0, -0.25, 0, PhysicsMaterial.DEFAULT, false));

        assertEquals(List.of(new ContactEvent(1, ContactEvent.Type.BEGIN, floor, supported, false),
                new ContactEvent(1, ContactEvent.Type.BEGIN, supported, ceiling, false)), world.step());

        assertEquals(0.35, world.state(supported).y(), EPSILON);
        assertEquals(1.25, world.state(ceiling).y());
    }

    @Test
    void sensorOnlyStepStillReportsContactBeforeTheFirstSolidOverlap() {
        var settings = new PhysicsSolverSettings(1, 1, 0, 1, 0, 0);
        var world = new PhysicsWorld2D(0.5, 0, 0, settings);
        var wall = world.createBody(new BodyDefinition(BodyType.STATIC, new ColliderShape.Box(0.5, 2),
                0, 0, 0, 0, 0, PhysicsMaterial.DEFAULT, false));
        var mover = world.createBody(dynamicCircle(-2, 0, 1.5));
        var sensor = world.createBody(new BodyDefinition(BodyType.STATIC, new ColliderShape.Box(0.125, 0.125),
                -1.25, 0, 0, 0, 0, PhysicsMaterial.DEFAULT, true));

        assertEquals(List.of(new ContactEvent(1, ContactEvent.Type.BEGIN, mover, sensor, true)), world.step());
        assertEquals(-1.25, world.state(mover).x());
        assertEquals(1.5, world.state(mover).velocityX());

        assertEquals(List.of(new ContactEvent(2, ContactEvent.Type.BEGIN, wall, mover, false)), world.step());
        assertEquals(-0.9, world.state(mover).x(), EPSILON);
        assertEquals(0, world.state(mover).velocityX());
    }

    @Test
    void addingAndRemovingTheFirstResponderKeepsSensorJointsAndEventsActive() {
        var settings = new PhysicsSolverSettings(1, 1, 0, 1, 0, 0);
        var world = new PhysicsWorld2D(0.125, 0, -8, settings);
        var floor = world.createBody(new BodyDefinition(BodyType.STATIC, new ColliderShape.Box(4, 0.5),
                0, -0.5, 0, 0, 0, PhysicsMaterial.DEFAULT, false));
        var anchor = world.createBody(new BodyDefinition(BodyType.STATIC, CIRCLE,
                0, 4, 0, 0, 0, PhysicsMaterial.DEFAULT, true));
        var trigger = world.createBody(new BodyDefinition(BodyType.STATIC, CIRCLE,
                0, 2, 0, 0, 0, PhysicsMaterial.DEFAULT, true));
        var linked = world.createBody(new BodyDefinition(BodyType.DYNAMIC, CIRCLE,
                0, 2, 0, 0, 1, PhysicsMaterial.DEFAULT, true));
        world.createDistanceJoint(anchor, linked, 2);
        var linkedAtRest = world.state(linked);

        assertEquals(List.of(new ContactEvent(1, ContactEvent.Type.BEGIN, trigger, linked, true)), world.step());
        assertEquals(linkedAtRest, world.state(linked));

        var responder = world.createBody(dynamicCircle(3, 0.25, 0));
        assertEquals(List.of(new ContactEvent(2, ContactEvent.Type.BEGIN, floor, responder, false)), world.step());
        assertEquals(0.49, world.state(responder).y(), EPSILON);
        assertEquals(0, world.state(responder).velocityY());
        assertEquals(linkedAtRest, world.state(linked));

        assertEquals(List.of(new ContactEvent(2, ContactEvent.Type.END, floor, responder, false)),
                world.removeBody(responder));
        assertTrue(world.step().isEmpty());
        assertEquals(linkedAtRest, world.state(linked));
        assertEquals(List.of(new ContactEvent(3, ContactEvent.Type.END, trigger, linked, true)), world.removeBody(trigger));
    }

    @Test
    void correctsTheSolidContactCreatedByTheFirstJointDisplacement() {
        var settings = new PhysicsSolverSettings(1, 1, 0, 4, 0, 0);
        var world = new PhysicsWorld2D(1, 0, 0, settings);
        var anchor = world.createBody(new BodyDefinition(BodyType.STATIC, new ColliderShape.Circle(0.125),
                0, 0, 0, 0, 0, PhysicsMaterial.DEFAULT, true));
        var wall = world.createBody(new BodyDefinition(BodyType.STATIC, new ColliderShape.Box(0.125, 2),
                0.625, 0, 0, 0, 0, PhysicsMaterial.DEFAULT, false));
        var mover = world.createBody(dynamicCircle(3, 0, 0));
        world.createDistanceJoint(anchor, mover, 1);

        assertEquals(List.of(new ContactEvent(1, ContactEvent.Type.BEGIN, wall, mover, false)), world.step());
        assertEquals(1.24, world.state(mover).x(), EPSILON);
        assertEquals(0, world.state(mover).velocityX());
    }

    @Test
    void aBalancedJointDoesNotSkipAnExistingPenetration() {
        var settings = new PhysicsSolverSettings(1, 1, 0, 4, 0, 0);
        var world = new PhysicsWorld2D(1, 0, 0, settings);
        var floor = world.createBody(new BodyDefinition(BodyType.STATIC, new ColliderShape.Box(4, 0.5),
                0, -0.5, 0, 0, 0, PhysicsMaterial.DEFAULT, false));
        var responder = world.createBody(dynamicCircle(0, 0.25, 0));
        var first = world.createBody(dynamicCircle(20, 0, 0));
        var second = world.createBody(dynamicCircle(24, 0, 0));
        world.createDistanceJoint(first, second, 4);

        assertEquals(List.of(new ContactEvent(1, ContactEvent.Type.BEGIN, floor, responder, false)), world.step());
        assertTrue(world.state(responder).y() > 0.25);
        assertEquals(20, world.state(first).x());
        assertEquals(24, world.state(second).x());
    }

    @Test
    void finiteColliderSpanningBillionsOfLegacyCellsReportsEveryContactOnce() {
        PhysicsWorld2D world = new PhysicsWorld2D(STEP, 0, 0);
        BodyHandle sensor = world.createBody(new BodyDefinition(BodyType.STATIC, new ColliderShape.Box(1e15, 1e15),
                0, 0, 0, 0, 0, PhysicsMaterial.DEFAULT, true));
        BodyHandle right = world.createBody(dynamicCircle(500, 0, 0));
        BodyHandle left = world.createBody(dynamicCircle(-500, 0, 0));
        world.createBody(dynamicCircle(2e15, 0, 0));

        assertEquals(List.of(new ContactEvent(1, ContactEvent.Type.BEGIN, sensor, right, true),
                new ContactEvent(1, ContactEvent.Type.BEGIN, sensor, left, true)), world.step());
        assertTrue(world.step().isEmpty());
    }

    @Test
    void coincidentStaticSensorCirclesReportContactEvenWhenPenetrationExceedsFiniteRange() {
        PhysicsWorld2D world = new PhysicsWorld2D(STEP, 0, 0);
        BodyDefinition definition = new BodyDefinition(BodyType.STATIC, new ColliderShape.Circle(Double.MAX_VALUE),
                0, 0, 0, 0, 0, PhysicsMaterial.DEFAULT, true);
        BodyHandle first = world.createBody(definition);
        BodyHandle second = world.createBody(definition);

        assertEquals(List.of(new ContactEvent(1, ContactEvent.Type.BEGIN, first, second, true)), world.step());
        assertTrue(world.step().isEmpty());
    }

    @Test
    void invalidCommandsLeaveStateAndPreviouslyQueuedForceUntouched() {
        PhysicsWorld2D world = new PhysicsWorld2D(STEP, 0, 0);
        BodyHandle body = world.createBody(dynamicCircle(0, 0, 0));
        BodyState original = world.state(body);
        world.applyForce(body, 64, 0);

        assertThrows(IllegalArgumentException.class, () -> world.setVelocity(body, 5, Double.NaN));
        assertThrows(IllegalArgumentException.class, () -> world.applyForce(body, 5, Double.NaN));
        assertThrows(IllegalArgumentException.class, () -> world.applyImpulse(body, 5, Double.POSITIVE_INFINITY));
        assertEquals(original, world.state(body));
        assertEquals(0, world.tick());

        world.step();
        assertEquals(1, world.state(body).velocityX(), EPSILON);
        assertEquals(STEP, world.state(body).x(), EPSILON);
    }

    @Test
    void staticContactsRefreshOnFilterAndAdditionAndEndImmediatelyOnRemoval() {
        PhysicsWorld2D world = new PhysicsWorld2D(1, 0, 0);
        BodyDefinition solid = new BodyDefinition(BodyType.STATIC, CIRCLE, 0, 0, 0, 0, 0,
                PhysicsMaterial.DEFAULT, false);
        BodyHandle first = world.createBody(solid);
        BodyHandle sensor = world.createBody(new BodyDefinition(BodyType.STATIC, CIRCLE, 0, 0, 0, 0, 0,
                PhysicsMaterial.DEFAULT, true));

        assertEquals(List.of(new ContactEvent(1, ContactEvent.Type.BEGIN, first, sensor, true)), world.step());
        assertTrue(world.step().isEmpty());
        world.setCollisionFilter(first, new CollisionFilter(1, 0));
        assertEquals(List.of(new ContactEvent(3, ContactEvent.Type.END, first, sensor, true)), world.step());
        world.setCollisionFilter(first, CollisionFilter.DEFAULT);
        assertEquals(List.of(new ContactEvent(4, ContactEvent.Type.BEGIN, first, sensor, true)), world.step());

        BodyHandle added = world.createBody(solid);
        assertEquals(List.of(new ContactEvent(5, ContactEvent.Type.BEGIN, first, added, false),
                new ContactEvent(5, ContactEvent.Type.BEGIN, sensor, added, true)), world.step());
        assertEquals(List.of(new ContactEvent(5, ContactEvent.Type.END, first, sensor, true),
                new ContactEvent(5, ContactEvent.Type.END, first, added, false)), world.removeBody(first));
        assertTrue(world.step().isEmpty());
        assertEquals(List.of(new ContactEvent(6, ContactEvent.Type.END, sensor, added, true)),
                world.removeBody(sensor));
    }

    @Test
    void publishesChangesAfterALongContactPrefixWithoutChangingEarlierEvents() {
        var world = new PhysicsWorld2D(1, 0, 0);
        var box = new ColliderShape.Box(0.5, 0.5);
        for (int i = 0; i < 8; i++) {
            var pair = new BodyDefinition(BodyType.STATIC, box, 4 * i, 0, 0, 0, 0, PhysicsMaterial.DEFAULT, true);
            world.createBody(pair);
            world.createBody(pair);
        }
        var tail = new BodyDefinition(BodyType.STATIC, box, 40, 0, 0, 0, 0, PhysicsMaterial.DEFAULT, true);
        var a = world.createBody(tail);
        var b = world.createBody(tail);
        var c = world.createBody(new BodyDefinition(BodyType.KINEMATIC, box, 41.25, 0, 0, 0, 0,
                PhysicsMaterial.DEFAULT, true));

        var initialEvents = world.step();
        assertEquals(9, initialEvents.size());
        world.setCollisionFilter(b, new CollisionFilter(1, 0));
        world.setVelocity(c, -0.5, 0);
        var overflow = world.createBody(new BodyDefinition(BodyType.KINEMATIC, box, Double.MAX_VALUE, 0,
                Double.MAX_VALUE, 0, 0, PhysicsMaterial.DEFAULT, true));
        assertThrows(ArithmeticException.class, world::step);
        assertEquals(1, world.tick());
        assertTrue(world.removeBody(overflow).isEmpty());

        assertEquals(List.of(new ContactEvent(2, ContactEvent.Type.END, a, b, true),
                new ContactEvent(2, ContactEvent.Type.BEGIN, a, c, true)), world.step());

        world.setVelocity(c, 0, 0);
        world.setCollisionFilter(b, CollisionFilter.DEFAULT);
        assertEquals(List.of(new ContactEvent(3, ContactEvent.Type.BEGIN, a, b, true),
                new ContactEvent(3, ContactEvent.Type.BEGIN, b, c, true)), world.step());
        assertEquals(List.of(new ContactEvent(3, ContactEvent.Type.END, a, c, true),
                new ContactEvent(3, ContactEvent.Type.END, b, c, true)), world.removeBody(c));
        world.setCollisionFilter(b, new CollisionFilter(1, 0));
        assertEquals(List.of(new ContactEvent(4, ContactEvent.Type.END, a, b, true)), world.step());

        world.setCollisionFilter(b, CollisionFilter.DEFAULT);
        assertEquals(List.of(new ContactEvent(5, ContactEvent.Type.BEGIN, a, b, true)), world.step());
        assertTrue(world.step().isEmpty());
        assertEquals(new ContactEvent(1, ContactEvent.Type.BEGIN, a, b, true), initialEvents.get(8));
    }

    @Test
    void stableContactPrefixSurvivesMiddleChangesAndTrailingEnds() {
        var world = new PhysicsWorld2D(1, 0, 0);
        var sensors = List.of(0.0, 0.0, 4.0, 4.0, 4.0, 8.0, 8.0).stream()
                .map(x -> world.createBody(new BodyDefinition(BodyType.KINEMATIC, CIRCLE,
                        x, 0, 0, 0, 0, PhysicsMaterial.DEFAULT, true)))
                .toList();
        var excluded = new CollisionFilter(1, 0);
        world.setCollisionFilter(sensors.get(4), excluded);

        assertEquals(List.of(new ContactEvent(1, ContactEvent.Type.BEGIN, sensors.get(0), sensors.get(1), true),
                new ContactEvent(1, ContactEvent.Type.BEGIN, sensors.get(2), sensors.get(3), true),
                new ContactEvent(1, ContactEvent.Type.BEGIN, sensors.get(5), sensors.get(6), true)), world.step());
        assertTrue(world.step().isEmpty());

        world.setCollisionFilter(sensors.get(3), excluded);
        world.setCollisionFilter(sensors.get(4), CollisionFilter.DEFAULT);
        world.setCollisionFilter(sensors.get(6), excluded);
        assertEquals(List.of(new ContactEvent(3, ContactEvent.Type.END, sensors.get(2), sensors.get(3), true),
                new ContactEvent(3, ContactEvent.Type.BEGIN, sensors.get(2), sensors.get(4), true),
                new ContactEvent(3, ContactEvent.Type.END, sensors.get(5), sensors.get(6), true)), world.step());
        assertTrue(world.step().isEmpty());

        world.setCollisionFilter(sensors.get(4), excluded);
        assertEquals(List.of(new ContactEvent(5, ContactEvent.Type.END, sensors.get(2), sensors.get(4), true)), world.step());
        assertEquals(List.of(new ContactEvent(5, ContactEvent.Type.END, sensors.get(0), sensors.get(1), true)),
                world.removeBody(sensors.get(0)));
        assertTrue(world.step().isEmpty());
    }

    @Test
    void boxCircleSensorTransitionsFromFaceToCornerInBothBodyOrders() {
        var box = new BodyDefinition(BodyType.STATIC, new ColliderShape.Box(1, 1),
                0, 0, 0, 0, 0, PhysicsMaterial.DEFAULT, false);
        var circle = new BodyDefinition(BodyType.KINEMATIC, new ColliderShape.Circle(0.625),
                0, 1.625, 0, 0, 0, PhysicsMaterial.DEFAULT, true);
        for (boolean reverse : new boolean[]{false, true}) {
            var world = new PhysicsWorld2D(1, 0, 0);
            var first = world.createBody(reverse ? circle : box);
            var second = world.createBody(reverse ? box : circle);
            var moving = reverse ? first : second;

            assertEquals(List.of(new ContactEvent(1, ContactEvent.Type.BEGIN, first, second, true)), world.step());

            world.setVelocity(moving, 1.375, -0.125);
            assertTrue(world.step().isEmpty());

            double gap = Math.ulp(1.5);
            world.setVelocity(moving, 0, gap);
            assertEquals(List.of(new ContactEvent(3, ContactEvent.Type.END, first, second, true)), world.step());

            world.setVelocity(moving, 0, -gap);
            assertEquals(List.of(new ContactEvent(4, ContactEvent.Type.BEGIN, first, second, true)), world.step());
        }
    }

    @Test
    void filterChangesRemainPendingThroughFailureAndReturnToAStaticWorld() {
        PhysicsWorld2D world = new PhysicsWorld2D(2, 0, 0);
        BodyDefinition solid = new BodyDefinition(BodyType.STATIC, CIRCLE, 0, 0, 0, 0, 0,
                PhysicsMaterial.DEFAULT, false);
        BodyHandle first = world.createBody(solid);
        BodyHandle second = world.createBody(solid);
        BodyHandle moving = world.createBody(new BodyDefinition(BodyType.KINEMATIC, CIRCLE, 10, 0, 0, 0, 0,
                PhysicsMaterial.DEFAULT, false));
        assertEquals(List.of(new ContactEvent(1, ContactEvent.Type.BEGIN, first, second, false)), world.step());

        world.setCollisionFilter(first, new CollisionFilter(1, 0));
        world.setVelocity(moving, Double.MAX_VALUE, 0);
        assertThrows(ArithmeticException.class, world::step);
        assertEquals(1, world.tick());
        assertEquals(10, world.state(moving).x(), EPSILON);

        assertTrue(world.removeBody(moving).isEmpty());
        assertEquals(List.of(new ContactEvent(2, ContactEvent.Type.END, first, second, false)), world.step());
        assertTrue(world.step().isEmpty());
    }

    @Test
    void resumesContactSolvingAndForcesAfterRemovingTheLastMovingBody() {
        var world = new PhysicsWorld2D(0.125, 0, -8);
        var floor = world.createBody(new BodyDefinition(BodyType.STATIC, new ColliderShape.Box(4, 0.5),
                0, -0.5, 0, 0, 0, PhysicsMaterial.DEFAULT, false));
        var resting = new BodyDefinition(BodyType.DYNAMIC, CIRCLE, 0, 0.5, 0, 0, 1,
                PhysicsMaterial.DEFAULT, false);
        var first = world.createBody(resting);
        assertEquals(List.of(new ContactEvent(1, ContactEvent.Type.BEGIN, floor, first, false)), world.step());
        assertEquals(0, world.state(first).velocityY());
        assertEquals(List.of(new ContactEvent(1, ContactEvent.Type.END, floor, first, false)),
                world.removeBody(first));

        var floorAfterRemoval = world.state(floor);
        for (int tick = 2; tick <= 9; tick++) {
            assertTrue(world.step().isEmpty());
            assertEquals(tick, world.tick());
            assertEquals(floorAfterRemoval, world.state(floor));
        }

        var second = world.createBody(resting);
        assertEquals(List.of(new ContactEvent(10, ContactEvent.Type.BEGIN, floor, second, false)), world.step());
        assertEquals(0.5, world.state(second).y());
        assertEquals(0, world.state(second).velocityY());

        world.applyForce(second, 0, 16);
        assertEquals(List.of(new ContactEvent(11, ContactEvent.Type.END, floor, second, false)), world.step());
        assertEquals(0.625, world.state(second).y());
        assertEquals(1, world.state(second).velocityY());
    }

    @Test
    void aPreviouslyStationaryKinematicBodyStillUpdatesContactsWhenItMoves() {
        PhysicsWorld2D world = new PhysicsWorld2D(1, 0, 0);
        BodyHandle wall = world.createBody(new BodyDefinition(BodyType.STATIC, CIRCLE, 0, 0, 0, 0, 0,
                PhysicsMaterial.DEFAULT, false));
        BodyHandle moving = world.createBody(new BodyDefinition(BodyType.KINEMATIC, CIRCLE, 2, 0, 0, 0, 0,
                PhysicsMaterial.DEFAULT, false));
        assertTrue(world.step().isEmpty());

        world.setVelocity(moving, -2, 0);
        assertEquals(List.of(new ContactEvent(2, ContactEvent.Type.BEGIN, wall, moving, false)), world.step());
        world.setVelocity(moving, 2, 0);
        assertEquals(List.of(new ContactEvent(3, ContactEvent.Type.END, wall, moving, false)), world.step());
    }

    @Test
    void diagonalContactHandlesAnOverflowingAxisDifferenceWithFiniteProjection() {
        PhysicsWorld2D world = new PhysicsWorld2D(Double.MIN_VALUE, 0, 0);
        BodyHandle first = world.createBody(dynamicCircle(0, 0, 1e308));
        BodyHandle second = world.createBody(dynamicCircle(0.5, 0.5, -1e308));

        assertEquals(List.of(new ContactEvent(1, ContactEvent.Type.BEGIN, first, second, false)), world.step());
        double expected = 5e307;
        double tolerance = 8 * Math.ulp(expected);
        assertEquals(expected, world.state(first).velocityX(), tolerance);
        assertEquals(-expected, world.state(first).velocityY(), tolerance);
        assertEquals(-expected, world.state(second).velocityX(), tolerance);
        assertEquals(expected, world.state(second).velocityY(), tolerance);
    }

    @Test
    void diagonalContactCombinesOppositeOverflowingTermsBeforeRounding() {
        PhysicsWorld2D world = new PhysicsWorld2D(Double.MIN_VALUE, 0, 0);
        BodyHandle first = world.createBody(new BodyDefinition(BodyType.DYNAMIC, CIRCLE, 0, 0, 1e308, -1e308, 1,
                PhysicsMaterial.DEFAULT, false));
        BodyHandle second = world.createBody(new BodyDefinition(BodyType.DYNAMIC, CIRCLE, 0.5, 0.5, -1e308, 1e308, 1,
                PhysicsMaterial.DEFAULT, false));

        assertEquals(List.of(new ContactEvent(1, ContactEvent.Type.BEGIN, first, second, false)), world.step());
        assertEquals(1e308, world.state(first).velocityX());
        assertEquals(-1e308, world.state(first).velocityY());
        assertEquals(-1e308, world.state(second).velocityX());
        assertEquals(1e308, world.state(second).velocityY());
    }

    @Test
    void unrepresentableContactResponseRetainsTheCommittedState() {
        PhysicsWorld2D world = new PhysicsWorld2D(Double.MIN_VALUE, 0, 0);
        world.createBody(new BodyDefinition(BodyType.DYNAMIC, CIRCLE, 0, 0, 1e308, 1e308, 1,
                PhysicsMaterial.DEFAULT, false));
        world.createBody(new BodyDefinition(BodyType.DYNAMIC, CIRCLE, 0.5, 0.5, -1e308, -1e308, 1,
                PhysicsMaterial.DEFAULT, false));
        List<BodyState> original = world.bodies();

        assertThrows(ArithmeticException.class, world::step);
        assertEquals(original, world.bodies());
        assertEquals(0, world.tick());
    }

    @Test
    void integratesFiniteVelocityWhenAccelerationOverflowsOnBothAxes() {
        var world = new PhysicsWorld2D(0x1p-6, 0x1p1022, -0x1p1022);
        var body = world.createBody(new BodyDefinition(BodyType.DYNAMIC, CIRCLE, 0, 0,
                0x1p1017, -0x1p1017, 0.5, PhysicsMaterial.DEFAULT, false));
        world.applyForce(body, 0x1.8p1023, -0x1.8p1023);

        world.step();

        var state = world.state(body);
        assertEquals(1, world.tick());
        assertEquals(0x1.2p1019, state.velocityX());
        assertEquals(-0x1.2p1019, state.velocityY());
        assertEquals(0x1.2p1013, state.x());
        assertEquals(-0x1.2p1013, state.y());
    }

    @Test
    void integratesAnOverflowingAccelerationThatCancelsPartOfTheInitialVelocity() {
        var world = new PhysicsWorld2D(1, 0, 0);
        var body = world.createBody(new BodyDefinition(BodyType.DYNAMIC, CIRCLE, 0, 0,
                -1e308, 0.5, 0.5, PhysicsMaterial.DEFAULT, false));
        world.applyForce(body, 1e308, 0.125);

        world.step();

        var state = world.state(body);
        assertEquals(1, world.tick());
        assertEquals(1e308, state.velocityX());
        assertEquals(1e308, state.x());
        assertEquals(0.75, state.velocityY());
        assertEquals(0.75, state.y());
    }

    @Test
    void roundsIntegratedVelocityAtTheOverflowMidpoint() {
        double max = Double.MAX_VALUE;
        double halfUlp = Math.ulp(max) * 0.5;
        for (double gravity : new double[]{Math.nextDown(halfUlp), halfUlp}) {
            var world = new PhysicsWorld2D(1, gravity, 0);
            var body = world.createBody(new BodyDefinition(BodyType.DYNAMIC, CIRCLE, 0, 0,
                    -max, 0, 0.5, PhysicsMaterial.DEFAULT, false));
            world.applyForce(body, max, 0);

            if (gravity < halfUlp) {
                world.step();
                assertEquals(1, world.tick());
                assertEquals(max, world.state(body).velocityX());
                assertEquals(max, world.state(body).x());
            } else {
                assertThrows(ArithmeticException.class, world::step);
                assertEquals(0, world.tick());
                assertEquals(-max, world.state(body).velocityX());
            }
        }
    }

    @Test
    void unrepresentableIntegratedVelocityKeepsQueuedForcesForRetry() {
        var world = new PhysicsWorld2D(0.5, 0, 0);
        var witness = world.createBody(dynamicCircle(0, 0, 0));
        var overflowing = world.createBody(new BodyDefinition(BodyType.DYNAMIC, CIRCLE, 10, 0, 0, 0, 0.25,
                PhysicsMaterial.DEFAULT, false));
        world.applyForce(witness, 2, 0);
        world.applyForce(overflowing, Double.MAX_VALUE, 0);
        var before = world.bodies();

        var failure = assertThrows(ArithmeticException.class, world::step);
        assertEquals("Non-finite state during step for body " + overflowing.id(), failure.getMessage());
        assertEquals(0, world.tick());
        assertEquals(before, world.bodies());

        world.removeBody(overflowing);
        world.step();
        assertEquals(1, world.tick());
        assertEquals(1, world.state(witness).velocityX());
        assertEquals(0.5, world.state(witness).x());
    }

    @Test
    void overflowingStepDoesNotCommitEarlierBodyUpdatesOrConsumeQueuedForce() {
        PhysicsWorld2D world = new PhysicsWorld2D(2, 0, 0);
        BodyHandle first = world.createBody(dynamicCircle(-10, 0, 1));
        BodyHandle second = world.createBody(dynamicCircle(10, 0, Double.MAX_VALUE));
        world.applyForce(first, 1, 0);
        List<BodyState> original = world.bodies();

        assertThrows(ArithmeticException.class, world::step);
        assertEquals(original, world.bodies());
        assertEquals(0, world.tick());

        world.setVelocity(second, 0, 0);
        assertTrue(world.step().isEmpty());
        assertEquals(1, world.tick());
        assertEquals(3, world.state(first).velocityX(), EPSILON);
        assertEquals(-4, world.state(first).x(), EPSILON);
    }

    private static BodyDefinition dynamicCircle(double x, double y, double velocityX) {
        return new BodyDefinition(BodyType.DYNAMIC, CIRCLE, x, y, velocityX, 0, 1, PhysicsMaterial.DEFAULT, false);
    }
}
