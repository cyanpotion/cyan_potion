package com.xenoamess.cyan_potion.coordinate.physic.dynamics;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ContactWarmStartTest {
    private static final double GRAVITY_Y = -10;
    private static final double STEP = 1.0 / 64;
    private static final int SETTLE_TICKS = 1024;
    private static final int OBSERVATION_TICKS = 512;
    private static final ColliderShape.Box BOX = new ColliderShape.Box(0.5, 0.5);
    private static final PhysicsMaterial MATERIAL = new PhysicsMaterial(0.5, 0);

    @Test
    void tenBoxStackRemainsAtRest() {
        assertStableStack(createStack(10, false, 0));
    }

    @Test
    void twentyBoxStackDroppedWithReverseCreationOrderLimitsResidualCompression() {
        assertStableStack(createStack(20, true, 0.125));
    }

    @Test
    void removingSupportReleasesEveryBoxImmediately() {
        Stack stack = createStack(20, true, 0);
        settle(stack.world());
        stack.world().removeBody(stack.floor());

        stack.world().step();

        for (BodyHandle box : stack.boxes()) {
            assertEquals(GRAVITY_Y * STEP, stack.world().state(box).velocityY(), 1e-8);
        }
    }

    @Test
    void failedStepPreservesWarmStartStateForTheNextSuccessfulStep() {
        Stack tested = createStack(20, true, 0);
        Stack control = createStack(20, true, 0);
        double smallMass = 0x1p-7;
        BodyHandle testedRemote = addRemoteBody(tested.world(), smallMass);
        addRemoteBody(control.world(), smallMass);
        settle(tested.world());
        settle(control.world());

        List<BodyState> beforeFailure = tested.world().bodies();
        tested.world().applyForce(testedRemote, Double.MAX_VALUE, 0);
        assertThrows(ArithmeticException.class, tested.world()::step);
        assertEquals(SETTLE_TICKS, tested.world().tick());
        assertEquals(beforeFailure, tested.world().bodies());

        tested.world().applyForce(testedRemote, -Double.MAX_VALUE, 0);
        assertTrue(control.world().step().isEmpty());
        assertTrue(tested.world().step().isEmpty());
        assertEquals(control.world().tick(), tested.world().tick());
        List<BodyState> expected = control.world().bodies();
        List<BodyState> actual = tested.world().bodies();
        assertEquals(expected.size(), actual.size());
        for (int i = 0; i < actual.size(); i++) {
            BodyState a = actual.get(i);
            BodyState e = expected.get(i);
            assertEquals(e.handle().id(), a.handle().id());
            assertEquals(e.x(), a.x());
            assertEquals(e.y(), a.y());
            assertEquals(e.velocityX(), a.velocityX());
            assertEquals(e.velocityY(), a.velocityY());
        }
    }

    @Test
    void unrelatedBodyEditsLeaveTheSettledStackUnchanged() {
        Stack tested = createStack(20, true, 0);
        Stack control = createStack(20, true, 0);
        PhysicsWorld2D world = tested.world();
        BodyHandle remote = addRemoteBody(world, 0.5);
        addRemoteBody(control.world(), 0.5);
        settle(world);
        settle(control.world());

        BodyHandle sensor = world.createBody(new BodyDefinition(BodyType.STATIC, BOX,
                200, 100, 0, 0, 0, MATERIAL, true));
        assertSameStackAfterStep(control, tested, "adding an unrelated body");
        world.setVelocity(remote, 2, 0);
        assertSameStackAfterStep(control, tested, "changing an unrelated velocity");
        world.applyImpulse(remote, 1, 0);
        assertSameStackAfterStep(control, tested, "applying an unrelated impulse");
        world.setCollisionFilter(remote, new CollisionFilter(1, 0));
        assertSameStackAfterStep(control, tested, "changing an unrelated filter");
        assertTrue(world.removeBody(sensor).isEmpty());
        assertTrue(world.removeBody(remote).isEmpty());
        assertSameStackAfterStep(control, tested, "removing unrelated bodies");
    }

    private static void assertSameStackAfterStep(Stack control, Stack tested, String edit) {
        assertTrue(control.world().step().isEmpty(), edit);
        assertTrue(tested.world().step().isEmpty(), edit);
        for (int i = 0; i < tested.boxes().length; i++) {
            BodyState expected = control.world().state(control.boxes()[i]);
            BodyState actual = tested.world().state(tested.boxes()[i]);
            assertEquals(expected.x(), actual.x(), edit);
            assertEquals(expected.y(), actual.y(), edit);
            assertEquals(expected.velocityX(), actual.velocityX(), edit);
            assertEquals(expected.velocityY(), actual.velocityY(), edit);
        }
    }

    private static void assertStableStack(Stack stack) {
        PhysicsWorld2D world = stack.world();
        BodyHandle[] boxes = stack.boxes();
        settle(world);
        double settledHeight = world.state(boxes[boxes.length - 1]).y() + 0.5;
        double maxCompression = 0;
        double maxOverlap = 0;
        double maxSpeed = 0;
        double maxDrift = 0;
        int eventCount = 0;
        for (int i = 0; i < OBSERVATION_TICKS; i++) {
            eventCount += world.step().size();
            double lowerY = world.state(stack.floor()).y();
            for (BodyHandle box : boxes) {
                BodyState state = world.state(box);
                maxOverlap = Math.max(maxOverlap, 1 - (state.y() - lowerY));
                maxSpeed = Math.max(maxSpeed, Math.hypot(state.velocityX(), state.velocityY()));
                lowerY = state.y();
            }
            double height = lowerY + 0.5;
            maxCompression = Math.max(maxCompression, Math.abs(boxes.length - height));
            maxDrift = Math.max(maxDrift, Math.abs(settledHeight - height));
        }

        assertTrue(maxCompression < 0.0025 * boxes.length, "stack height error was " + maxCompression);
        assertTrue(maxOverlap < 0.003, "maximum pair overlap was " + maxOverlap);
        assertTrue(maxSpeed < 0.01, "maximum residual speed was " + maxSpeed);
        assertTrue(maxDrift < 0.001, "maximum height drift was " + maxDrift);
        assertEquals(0, eventCount);
    }

    private static Stack createStack(int count, boolean reverseOrder, double gap) {
        PhysicsWorld2D world = new PhysicsWorld2D(STEP, 0, GRAVITY_Y);
        BodyHandle floor = world.createBody(new BodyDefinition(BodyType.STATIC, new ColliderShape.Box(10, 0.5),
                0, -0.5, 0, 0, 0, MATERIAL, false));
        BodyHandle[] boxes = new BodyHandle[count];
        for (int created = 0; created < count; created++) {
            int level = reverseOrder ? count - 1 - created : created;
            double height = 0.5 + level + (level + 1) * gap;
            boxes[level] = world.createBody(new BodyDefinition(BodyType.DYNAMIC, BOX, 0, height, 0, 0, 1,
                    MATERIAL, false));
        }
        return new Stack(world, floor, boxes);
    }

    private static void settle(PhysicsWorld2D world) {
        for (int i = 0; i < SETTLE_TICKS; i++) {
            world.step();
        }
    }

    private static BodyHandle addRemoteBody(PhysicsWorld2D world, double mass) {
        return world.createBody(new BodyDefinition(BodyType.DYNAMIC, BOX, 100, 0, 0, 0, mass, MATERIAL, false));
    }

    private record Stack(PhysicsWorld2D world, BodyHandle floor, BodyHandle[] boxes) {
    }
}
