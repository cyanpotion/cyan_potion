/*
 * MIT License
 *
 * Copyright (c) 2020 XenoAmess
 *
 * Permission is hereby granted, free of charge, to any person obtaining a copy
 * of this software and associated documentation files (the "Software"), to deal
 * in the Software without restriction, including without limitation the rights
 * to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
 * copies of the Software, and to permit persons to whom the Software is
 * furnished to do so, subject to the following conditions:
 *
 * The above copyright notice and this permission notice shall be included in all
 * copies or substantial portions of the Software.
 *
 * THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
 * IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
 * FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
 * AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
 * LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
 * OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
 * SOFTWARE.
 */

package com.xenoamess.cyan_potion.coordinate.physic.dynamics;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DistanceJointTest {
    private static final double STEP = 1.0 / 60;
    private static final double EPSILON = 1e-9;

    @Test
    void distributesPositionAndVelocityCorrectionsAccordingToMass() {
        PhysicsWorld2D world = new PhysicsWorld2D(0.1, 0, 0);
        ColliderShape shape = new ColliderShape.Circle(0.125);
        BodyHandle a = body(world, BodyType.DYNAMIC, shape, 0, 0, 0, 1, false);
        BodyHandle b = body(world, BodyType.DYNAMIC, shape, 4.4, 0, 4, 3, false);
        world.createDistanceJoint(a, b, 4);

        world.step();

        assertEquals(0.6, world.state(a).x(), EPSILON);
        assertEquals(4.6, world.state(b).x(), EPSILON);
        assertEquals(3, world.state(a).velocityX(), EPSILON);
        assertEquals(3, world.state(b).velocityX(), EPSILON);
    }

    @Test
    void movesTheDynamicBodyWithItsKinematicAnchor() {
        PhysicsWorld2D world = new PhysicsWorld2D(STEP, 0, 0);
        ColliderShape shape = new ColliderShape.Circle(0.125);
        BodyHandle anchor = body(world, BodyType.KINEMATIC, shape, 0, 0, 2, 0, false);
        BodyHandle moving = body(world, BodyType.DYNAMIC, shape, 1, 0, 0, 1, false);
        world.createDistanceJoint(anchor, moving, 1);

        world.step();

        assertEquals(2 * STEP, world.state(anchor).x(), EPSILON);
        assertEquals(1 + 2 * STEP, world.state(moving).x(), EPSILON);
        assertEquals(2, world.state(anchor).velocityX(), EPSILON);
        assertEquals(2, world.state(moving).velocityX(), EPSILON);
    }

    @Test
    void separatesCoincidentCentersAlongAnAxisIndependentOfEndpointOrder() {
        for (boolean reversed : new boolean[]{false, true}) {
            PhysicsWorld2D world = new PhysicsWorld2D(STEP, 0, 0);
            BodyHandle anchor = anchor(world, 0, 0);
            BodyHandle moving = body(world, BodyType.DYNAMIC, new ColliderShape.Circle(0.125),
                    0, 0, 0, 1, false);
            world.createDistanceJoint(reversed ? moving : anchor, reversed ? anchor : moving, 1);

            world.step();

            assertEquals(1, world.state(moving).x(), EPSILON);
            assertEquals(0, world.state(moving).y(), EPSILON);
            assertEquals(0, world.state(anchor).x(), EPSILON);
        }
    }

    @Test
    void jointlyResolvesAFeasibleDistanceAndFloorContact() {
        PhysicsWorld2D world = new PhysicsWorld2D(STEP, 0, 0);
        floor(world);
        BodyHandle anchor = anchor(world, 0, 0);
        BodyHandle moving = body(world, BodyType.DYNAMIC, new ColliderShape.Circle(1.5),
                1.25, 0.8, 0, 1, false);
        world.createDistanceJoint(anchor, moving, 2.5);

        world.step();

        BodyState state = world.state(moving);
        assertEquals(2.5, Math.hypot(state.x(), state.y()), EPSILON);
        assertTrue(state.y() >= 1.5 - 0.00101);
    }

    @Test
    void jointCorrectionFindsContactsCreatedLaterInTheSamePass() {
        var settings = new PhysicsSolverSettings(1, 1, 0, 0.25, 0.5, 0.05);
        var world = new PhysicsWorld2D(STEP, 0, 0, settings);
        var shape = new ColliderShape.Circle(0.5);
        var anchor = anchor(world, -5, 0);
        var first = body(world, BodyType.DYNAMIC, shape, 0, 0, 0, 1, false);
        var middle = body(world, BodyType.DYNAMIC, shape, 1.03, 0, 0, 1, false);
        var last = body(world, BodyType.DYNAMIC, shape, 2.05, 0, 0, 1, false);
        world.createDistanceJoint(anchor, first, 5.4);

        var contacts = world.step();

        assertEquals(2.094032, world.state(last).x(), EPSILON);
        assertEquals(List.of(new ContactEvent(1, ContactEvent.Type.BEGIN, first, middle, false),
                new ContactEvent(1, ContactEvent.Type.BEGIN, middle, last, false)), contacts);
    }

    @Test
    void prioritizesContactWhenTheFloorAndFixedDistanceConflict() {
        PhysicsWorld2D world = new PhysicsWorld2D(STEP, 0, -9.8);
        floor(world);
        BodyHandle anchor = anchor(world, 0, 0);
        BodyHandle moving = body(world, BodyType.DYNAMIC, new ColliderShape.Circle(1.5),
                0, 1, 0, 1, false);
        world.createDistanceJoint(anchor, moving, 1);

        for (int i = 0; i < 60; i++) {
            world.step();
        }

        BodyState state = world.state(moving);
        assertTrue(1.5 - state.y() < 0.00101);
        assertTrue(Math.hypot(state.x(), state.y()) - 1 > 0.49);
        assertEquals(0, state.velocityY(), EPSILON);
    }

    @Test
    void maintainsATwentyLinkChainAndReplaysTheIdenticalStates() {
        assertStableChain(false);
        assertStableChain(true);
    }

    private static void assertStableChain(boolean reverseJointOrder) {
        PhysicsWorld2D first = new PhysicsWorld2D(STEP, 0, -9.8);
        PhysicsWorld2D second = new PhysicsWorld2D(STEP, 0, -9.8);
        List<BodyHandle> firstChain = chain(first, reverseJointOrder);
        List<BodyHandle> secondChain = chain(second, reverseJointOrder);

        for (int i = 0; i < 600; i++) {
            assertTrue(first.step().isEmpty());
            assertTrue(second.step().isEmpty());
            for (int link = 0; link < firstChain.size(); link++) {
                BodyState a = first.state(firstChain.get(link));
                BodyState b = second.state(secondChain.get(link));
                assertEquals(a.x(), b.x());
                assertEquals(a.y(), b.y());
                assertEquals(a.velocityX(), b.velocityX());
                assertEquals(a.velocityY(), b.velocityY());
                if (i >= 300 && link > 0) {
                    BodyState previous = first.state(firstChain.get(link - 1));
                    assertEquals(1, Math.hypot(a.x() - previous.x(), a.y() - previous.y()), 0.001);
                    assertTrue(Math.hypot(a.velocityX(), a.velocityY()) < 0.005);
                }
            }
        }

        assertEquals(4, first.state(firstChain.get(20)).y(), 0.01);
    }

    @Test
    void rejectsInvalidHandlesAndReleasesCachedSupportWhenAJointOrBodyIsRemoved() {
        PhysicsWorld2D world = new PhysicsWorld2D(STEP, 0, -9.8);
        PhysicsWorld2D other = new PhysicsWorld2D(STEP, 0, 0);
        ColliderShape shape = new ColliderShape.Circle(0.125);
        BodyHandle anchor = anchor(world, 0, 5);
        BodyHandle upper = body(world, BodyType.DYNAMIC, shape, 0, 4, 0, 1, false);
        BodyHandle lower = body(world, BodyType.DYNAMIC, shape, 0, 3, 0, 1, false);
        BodyHandle kinematic = body(world, BodyType.KINEMATIC, shape, -5, 2, 0, 0, false);
        BodyHandle foreign = anchor(other, 0, 5);
        BodyHandle foreignMover = body(other, BodyType.DYNAMIC, shape, 0, 4, 0, 1, false);
        DistanceJointHandle foreignJoint = other.createDistanceJoint(foreign, foreignMover, 1);

        assertThrows(IllegalArgumentException.class, () -> world.createDistanceJoint(anchor, upper, 0));
        assertThrows(IllegalArgumentException.class, () -> world.createDistanceJoint(anchor, upper, Double.NaN));
        assertThrows(IllegalArgumentException.class, () -> world.createDistanceJoint(anchor, upper, Double.POSITIVE_INFINITY));
        assertThrows(IllegalArgumentException.class, () -> world.createDistanceJoint(upper, upper, 1));
        assertThrows(IllegalArgumentException.class, () -> world.createDistanceJoint(anchor, kinematic, 1));
        assertThrows(IllegalArgumentException.class, () -> world.createDistanceJoint(foreign, upper, 1));

        DistanceJointHandle support = world.createDistanceJoint(anchor, upper, 1);
        DistanceJointHandle link = world.createDistanceJoint(upper, lower, 1);
        assertEquals(foreignJoint.id(), support.id());
        assertThrows(IllegalArgumentException.class, () -> world.removeDistanceJoint(foreignJoint));

        for (int i = 0; i < 120; i++) {
            world.step();
        }
        assertEquals(0, world.state(lower).velocityY(), EPSILON);
        world.removeDistanceJoint(support);
        assertThrows(IllegalArgumentException.class, () -> world.removeDistanceJoint(support));

        world.step();

        assertEquals(-9.8 * STEP, world.state(upper).velocityY(), EPSILON);
        assertEquals(-9.8 * STEP, world.state(lower).velocityY(), EPSILON);
        world.removeBody(upper);
        assertThrows(IllegalArgumentException.class, () -> world.removeDistanceJoint(link));
        assertThrows(IllegalArgumentException.class, () -> world.createDistanceJoint(upper, lower, 1));
        world.step();
        assertEquals(-2 * 9.8 * STEP, world.state(lower).velocityY(), EPSILON);
    }

    @Test
    void opposingTangentialVelocitiesCanHaveAZeroJointProjection() {
        var world = new PhysicsWorld2D(Double.MIN_VALUE, 0, 0);
        var circle = new ColliderShape.Circle(0.125);
        var first = world.createBody(new BodyDefinition(BodyType.DYNAMIC, circle, 64, 64, 1e308, -1e308, 1,
                PhysicsMaterial.DEFAULT, false));
        var second = world.createBody(new BodyDefinition(BodyType.DYNAMIC, circle, 65, 65, -1e308, 1e308, 1,
                PhysicsMaterial.DEFAULT, false));
        world.createDistanceJoint(first, second, Math.hypot(1, 1));
        var before = world.bodies();

        world.step();
        world.step();

        assertEquals(2, world.tick());
        assertEquals(before, world.bodies());
    }

    @Test
    void removesAFiniteObliqueJointSpeedWhenOneDifferenceOverflows() {
        var world = new PhysicsWorld2D(Double.MIN_VALUE, 0, 0);
        var circle = new ColliderShape.Circle(0.125);
        var first = body(world, BodyType.DYNAMIC, circle, 64, 64, 1e308, 1, false);
        var second = body(world, BodyType.DYNAMIC, circle, 64.125, 65, -1e308, 1, false);
        world.createDistanceJoint(first, second, Math.hypot(0.125, 1));

        world.step();

        assertEquals(1, world.tick());
        var a = world.state(first);
        var b = world.state(second);
        assertEquals(64.0 / 65, a.velocityX() / 1e308, 1e-15);
        assertEquals(-8.0 / 65, a.velocityY() / 1e308, 1e-15);
        assertEquals(-a.velocityX(), b.velocityX());
        assertEquals(-a.velocityY(), b.velocityY());
    }

    @Test
    void unrepresentableAxialJointSpeedRollsBackAndCanBeRetried() {
        var world = new PhysicsWorld2D(Double.MIN_VALUE, 0, 0);
        var circle = new ColliderShape.Circle(0.125);
        var first = body(world, BodyType.DYNAMIC, circle, 64, 64, 1e308, 1, false);
        var second = body(world, BodyType.DYNAMIC, circle, 65, 64, -1e308, 1, false);
        world.createDistanceJoint(first, second, 1);
        var before = world.bodies();

        assertThrows(ArithmeticException.class, world::step);
        assertEquals(0, world.tick());
        assertEquals(before, world.bodies());

        world.setVelocity(second, 1e308, 0);
        world.step();
        assertEquals(1, world.tick());
        assertEquals(1e308, world.state(first).velocityX());
        assertEquals(1e308, world.state(second).velocityX());
    }

    @Test
    void axialJointResolvesTheFiniteErrorOfAnOverflowingCenterDistance() {
        var settings = new PhysicsSolverSettings(1, 1, 0, Double.MAX_VALUE, 0, 0);
        var world = new PhysicsWorld2D(1, 0, 0, settings);
        var shape = new ColliderShape.Circle(0.125);
        double max = Double.MAX_VALUE;
        var first = body(world, BodyType.DYNAMIC, shape, -max, 0, 1, 1, true);
        var second = body(world, BodyType.DYNAMIC, shape, max, 0, -1, 1, true);
        world.createDistanceJoint(first, second, max);

        assertTrue(world.step().isEmpty());

        assertEquals(-max * 0.5, world.state(first).x());
        assertEquals(max * 0.5, world.state(second).x());
        assertEquals(0, world.state(first).velocityX());
        assertEquals(0, world.state(second).velocityX());
    }

    @Test
    void reversedVerticalJointHandlesWideSeparationFromAFixedAnchor() {
        var settings = new PhysicsSolverSettings(1, 1, 0, Double.MAX_VALUE, 0, 0);
        var world = new PhysicsWorld2D(1, 0, 0, settings);
        double endpoint = 0x1.8p1023;
        var anchor = anchor(world, 0, -endpoint);
        var mover = body(world, BodyType.DYNAMIC, new ColliderShape.Circle(0.125), 0, endpoint, 0, 1, true);
        var pinned = world.state(anchor);
        world.setVelocity(mover, 0, -1);
        world.createDistanceJoint(mover, anchor, endpoint);

        assertTrue(world.step().isEmpty());

        assertEquals(pinned, world.state(anchor));
        assertEquals(0, world.state(mover).y());
        assertEquals(0, world.state(mover).velocityY());
    }

    @Test
    void axialErrorAtTheRoundingBoundaryRollsBackBeforeTheFiniteNeighborSucceeds() {
        var settings = new PhysicsSolverSettings(1, 1, 0, Double.MAX_VALUE, 0, 0);
        var world = new PhysicsWorld2D(1, 0, 0, settings);
        var shape = new ColliderShape.Circle(0.125);
        var witness = body(world, BodyType.DYNAMIC, shape, 0, 5, 0, 1, true);
        var first = body(world, BodyType.DYNAMIC, shape, -0x1p1023, 0, 0, 1, true);
        var second = body(world, BodyType.DYNAMIC, shape, 0x1p1023, 0, 0, 1, true);
        var link = world.createDistanceJoint(first, second, 0x1p970);
        var before = world.bodies();
        world.applyForce(witness, 0, 0.125);

        var failure = assertThrows(ArithmeticException.class, world::step);
        assertEquals("Distance exceeds the supported range for joint " + link.id(), failure.getMessage());
        assertEquals(0, world.tick());
        assertEquals(before, world.bodies());

        world.removeDistanceJoint(link);
        world.createDistanceJoint(first, second, Math.nextUp(0x1p970));
        assertTrue(world.step().isEmpty());

        assertEquals(-0x1p970, world.state(first).x());
        assertEquals(0x1p970, world.state(second).x());
        assertEquals(0.125, world.state(witness).velocityY());
    }

    @Test
    void failedJointCalculationKeepsPreviousStateAndQueuedForces() {
        PhysicsWorld2D world = new PhysicsWorld2D(STEP, 0, 0);
        ColliderShape shape = new ColliderShape.Circle(0.125);
        BodyHandle mover = body(world, BodyType.DYNAMIC, shape, 0, 0, 0, 1, false);
        BodyHandle anchor = anchor(world, -Double.MAX_VALUE, 0);
        BodyHandle distant = body(world, BodyType.DYNAMIC, shape, Double.MAX_VALUE, 0, 0, 1, false);
        DistanceJointHandle joint = world.createDistanceJoint(anchor, distant, 1);

        world.applyForce(mover, 0, 60);
        assertThrows(ArithmeticException.class, world::step);
        assertEquals(0, world.tick());
        assertEquals(0, world.state(mover).velocityY());

        world.removeDistanceJoint(joint);
        world.step();

        assertEquals(1, world.tick());
        assertEquals(1, world.state(mover).velocityY(), EPSILON);
    }

    @Test
    void failedAfterMoveJointUpdatePreservesCommittedStatesAndForces() {
        var world = new PhysicsWorld2D(1, 0, 0);
        var shape = new ColliderShape.Circle(0.125);
        var localAnchor = anchor(world, 8, 8);
        var local = body(world, BodyType.DYNAMIC, shape, 8, 9, 0, 1, true);
        world.createDistanceJoint(localAnchor, local, 1);
        var farAnchor = anchor(world, -0x1p1023, 0);
        var remote = body(world, BodyType.DYNAMIC, shape, 0, 0, 0, 1, true);
        var distant = world.createDistanceJoint(farAnchor, remote, 0x1p1023);
        world.applyForce(local, 0, 0.125);
        world.step();
        var before = world.bodies();

        world.applyForce(remote, 0, Double.MAX_VALUE);
        var failure = assertThrows(ArithmeticException.class, world::step);

        assertEquals("Distance exceeds the supported range for joint " + distant.id(), failure.getMessage());
        assertEquals(1, world.tick());
        assertEquals(before, world.bodies());

        world.applyForce(remote, 0, -Double.MAX_VALUE);
        assertTrue(world.step().isEmpty());
        assertEquals(2, world.tick());
        assertEquals(before, world.bodies());
    }

    private static List<BodyHandle> chain(PhysicsWorld2D world, boolean reverseJointOrder) {
        ColliderShape shape = new ColliderShape.Circle(0.125);
        List<BodyHandle> result = new ArrayList<>();
        result.add(anchor(world, 0, 24));
        for (int i = 1; i <= 20; i++) {
            result.add(body(world, BodyType.DYNAMIC, shape, 0, 24 - i, 0, 1, false));
        }
        for (int i = 1; i < result.size(); i++) {
            int link = reverseJointOrder ? result.size() - i : i;
            world.createDistanceJoint(result.get(link - 1), result.get(link), 1);
        }
        return result;
    }

    private static BodyHandle anchor(PhysicsWorld2D world, double x, double y) {
        return body(world, BodyType.STATIC, new ColliderShape.Circle(0.125), x, y, 0, 0, true);
    }

    private static void floor(PhysicsWorld2D world) {
        body(world, BodyType.STATIC, new ColliderShape.Box(10, 0.5), 0, -0.5, 0, 0, false);
    }

    private static BodyHandle body(PhysicsWorld2D world, BodyType type, ColliderShape shape,
                                   double x, double y, double velocityX, double mass, boolean sensor) {
        return world.createBody(new BodyDefinition(type, shape, x, y, velocityX, 0, mass,
                PhysicsMaterial.DEFAULT, sensor));
    }
}
