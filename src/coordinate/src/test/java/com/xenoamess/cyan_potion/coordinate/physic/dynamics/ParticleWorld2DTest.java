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

import com.xenoamess.cyan_potion.coordinate.physic.dynamics.ColliderSlide2D.Obstacle;
import com.xenoamess.cyan_potion.coordinate.physic.dynamics.ParticleWorld2D.DistanceConstraintHandle;
import com.xenoamess.cyan_potion.coordinate.physic.dynamics.ParticleWorld2D.ParticleDefinition;
import com.xenoamess.cyan_potion.coordinate.physic.dynamics.ParticleWorld2D.ParticleHandle;
import com.xenoamess.cyan_potion.coordinate.physic.dynamics.ParticleWorld2D.ParticleState;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ParticleWorld2DTest {
    private static final double STEP = 1.0 / 60;
    private static final double EPSILON = 1e-9;

    @Test
    void integratesGravityAndConsumesForceOnExactlyOneStep() {
        ParticleWorld2D world = new ParticleWorld2D(0.25, 0, -4);
        ParticleHandle pin = particle(world, 3, 2, -0.0, 0, 0, 0.125);
        ParticleHandle moving = particle(world, 0, 1, 0, 0, 2, 0.125);
        ParticleState fixed = world.state(pin);
        world.applyForce(moving, 8, 0);
        world.applyForce(moving, 0, 8);

        world.step();

        assertEquals(1, world.tick());
        assertEquals(fixed, world.state(pin));
        assertEquals(0.25, world.state(moving).x(), EPSILON);
        assertEquals(1, world.state(moving).y(), EPSILON);
        assertEquals(1, world.state(moving).velocityX(), EPSILON);
        assertEquals(0, world.state(moving).velocityY(), EPSILON);

        world.step();

        assertEquals(2, world.tick());
        assertEquals(fixed, world.state(pin));
        assertEquals(0.5, world.state(moving).x(), EPSILON);
        assertEquals(0.75, world.state(moving).y(), EPSILON);
        assertEquals(1, world.state(moving).velocityX(), EPSILON);
        assertEquals(-1, world.state(moving).velocityY(), EPSILON);
    }

    @Test
    void preservesComplianceAcrossDifferentFixedStepDurations() {
        double at60 = relaxedSpringLength(60);
        double at120 = relaxedSpringLength(120);

        assertEquals(1.05, at60, 2e-4);
        assertEquals(1.05, at120, 2e-4);
        assertEquals(at60, at120, 2e-4);
    }

    @Test
    void keepsARopeNearItsRestLengthsAndReplaysExactPositions() {
        ParticleWorld2D first = new ParticleWorld2D(STEP, 0, -10);
        ParticleWorld2D second = new ParticleWorld2D(STEP, 0, -10);
        List<ParticleHandle> firstRope = rope(first);
        List<ParticleHandle> secondRope = rope(second);
        ParticleState pin = first.state(firstRope.get(0));
        double worstError = 0;
        double finalError = 0;
        for (int tick = 0; tick < 600; tick++) {
            first.step();
            second.step();
            assertEquals(pin, first.state(firstRope.get(0)));
            finalError = 0;
            for (int i = 1; i < firstRope.size(); i++) {
                ParticleState a = first.state(firstRope.get(i));
                sameMotion(a, second.state(secondRope.get(i)));
                ParticleState previous = first.state(firstRope.get(i - 1));
                finalError = Math.max(finalError, Math.abs(distance(a, previous) - 0.25));
            }
            worstError = Math.max(worstError, finalError);
        }
        assertTrue(worstError < 0.025, "Peak rope stretch error: " + worstError);
        assertTrue(finalError < 0.02, "Final rope stretch error: " + finalError);
    }

    @Test
    void keepsClothPinsFixedAndTheStretchAndShearNetworkAboveTheFloor() {
        ParticleWorld2D world = new ParticleWorld2D(STEP, 0, -10);
        world.setObstacles(List.of(floor()));
        ParticleHandle[][] grid = new ParticleHandle[4][4];
        for (int row = 0; row < 4; row++) {
            for (int col = 0; col < 4; col++) {
                double mass = row == 0 && (col == 0 || col == 3) ? 0 : 1;
                grid[row][col] = particle(world, col * 0.5, 1.6 - row * 0.5,
                        0, 0, mass, 0.075);
            }
        }

        List<Edge> edges = new ArrayList<>();
        for (int row = 0; row < 4; row++) {
            for (int col = 0; col < 4; col++) {
                if (row < 3) {
                    link(world, edges, grid[row][col], grid[row + 1][col], 0.5);
                }
                if (col < 3) {
                    link(world, edges, grid[row][col], grid[row][col + 1], 0.5);
                }
                if (row < 3 && col < 3) {
                    link(world, edges, grid[row][col], grid[row + 1][col + 1], Math.sqrt(0.5));
                    link(world, edges, grid[row][col + 1], grid[row + 1][col], Math.sqrt(0.5));
                }
            }
        }

        ParticleState leftPin = world.state(grid[0][0]);
        ParticleState rightPin = world.state(grid[0][3]);
        double worstError = 0;
        for (int tick = 0; tick < 600; tick++) {
            world.step();
            assertEquals(leftPin, world.state(grid[0][0]));
            assertEquals(rightPin, world.state(grid[0][3]));
            assertTrue(world.particles().stream().allMatch(p -> p.y() >= p.radius() - EPSILON));
            for (Edge edge : edges) {
                double error = Math.abs(distance(world.state(edge.a), world.state(edge.b)) - edge.restLength);
                worstError = Math.max(worstError, error);
            }
        }
        assertTrue(worstError < 0.025, "Maximum cloth edge error: " + worstError);
    }

    @Test
    void clipsInwardMotionAndKeepsObstacleOrderIndependentOfTheInputList() {
        Obstacle floor = floor();
        Obstacle circle = new Obstacle(-5, new ColliderShape.Circle(0.5), 2, 0.45);
        ParticleWorld2D first = new ParticleWorld2D(0.125, 0, 0);
        ParticleWorld2D second = new ParticleWorld2D(0.125, 0, 0);
        List<Obstacle> mutable = new ArrayList<>(List.of(floor, circle));
        first.setObstacles(mutable);
        mutable.clear();
        second.setObstacles(List.of(circle, floor));
        List<ParticleHandle> a = collisionParticles(first);
        List<ParticleHandle> b = collisionParticles(second);

        first.step();
        second.step();

        ParticleState floorContact = first.state(a.get(0));
        assertEquals(0.25, floorContact.y(), EPSILON);
        assertEquals(0, floorContact.velocityY(), EPSILON);
        assertEquals(2, floorContact.velocityX(), EPSILON);

        ParticleState circleContact = first.state(a.get(1));
        double normalX = circleContact.x() - circle.x();
        double normalY = circleContact.y() - circle.y();
        assertEquals(0.75, Math.hypot(normalX, normalY), EPSILON);
        assertEquals(0, normalX * circleContact.velocityX() + normalY * circleContact.velocityY(), EPSILON);
        assertTrue(Math.hypot(circleContact.velocityX(), circleContact.velocityY()) > 0);

        for (int tick = 0; tick < 10; tick++) {
            for (int i = 0; i < a.size(); i++) {
                sameMotion(first.state(a.get(i)), second.state(b.get(i)));
            }
            first.step();
            second.step();
        }
    }

    @Test
    void clipsVelocityAcrossATinyGapWithoutMovingTheParticleToContact() {
        double startX = Math.nextDown(-0.5);
        for (ColliderShape shape : List.of(new ColliderShape.Box(0.25, 1), new ColliderShape.Circle(0.25))) {
            ParticleWorld2D world = new ParticleWorld2D(1, 0, 0);
            world.setObstacles(List.of(new Obstacle(1, shape, 0, 0)));
            ParticleHandle moving = particle(world, startX, 0, 0.125, 0, 1, 0.125);

            world.step();

            ParticleState state = world.state(moving);
            assertEquals(startX + 0.125, state.x());
            assertTrue(state.x() < -0.375);
            assertEquals(0, state.velocityX());
        }
    }

    @Test
    void clipsWideInwardContactSpeedAndPreservesWideOutwardMotion() {
        double speed = 0x1.8p1023;
        var obstacle = new Obstacle(1, new ColliderShape.Circle(4.5), 0, 0);
        for (var mode : ParticleWorld2D.CollisionDetection.values()) {
            var world = new ParticleWorld2D(0x1p-1023, 0, 0, mode);
            world.setObstacles(List.of(obstacle));
            var inward = particle(world, 4.5, 5.5, -speed, -speed, 1, 0.5);
            var outward = particle(world, 1.5, 2.5, speed, speed, 1, 0.5);

            world.step();

            var clipped = world.state(inward);
            assertEquals(3, clipped.x());
            assertEquals(4, clipped.y());
            // The contact normal is (3/5, 4/5), so the inward speed is -1.4 * speed.
            double tolerance = 4 * Math.ulp(speed);
            assertEquals(-0.16 * speed, clipped.velocityX(), tolerance);
            assertEquals(0.12 * speed, clipped.velocityY(), tolerance);
            assertEquals(new ParticleState(outward, 3, 4, speed, speed, 1, 0.5), world.state(outward));
            assertEquals(1, world.tick());
        }
    }

    @Test
    void stopsPurelyRadialMotionWithAWideContactSpeed() {
        double max = Double.MAX_VALUE;
        var world = new ParticleWorld2D(1, 0, 0);
        world.setObstacles(List.of(new Obstacle(1, new ColliderShape.Circle(2), 1, 1)));
        var moving = particle(world, -max, -max, max, max, 1, 0.125);

        world.step();

        var contact = world.state(moving);
        assertEquals(contact.x(), contact.y());
        assertEquals(2.125, Math.hypot(1 - contact.x(), 1 - contact.y()), EPSILON);
        assertEquals(0, Math.abs(contact.velocityX()));
        assertEquals(0, Math.abs(contact.velocityY()));

        world.step();

        var resting = world.state(moving);
        assertEquals(contact.x(), resting.x());
        assertEquals(contact.y(), resting.y());
        assertEquals(0, Math.abs(resting.velocityX()));
        assertEquals(0, Math.abs(resting.velocityY()));
    }

    @Test
    void keepsQueuedForcesWhenTheProjectedContactVelocityExceedsTheFiniteRange() {
        double step = 0x1p-1023;
        double speed = 0x1.ep1023;
        var obstacle = new Obstacle(1, new ColliderShape.Circle(4.5), 0, 0);
        for (var mode : ParticleWorld2D.CollisionDetection.values()) {
            var world = new ParticleWorld2D(step, 0, 0, mode);
            world.setObstacles(List.of(obstacle));
            var witness = particle(world, 12, 0, 0, 0, 1, 0.5);
            var moving = particle(world, 5.875, 1.125, -speed, speed, 1, 0.5);
            var previous = world.particles();
            world.applyForce(witness, 0, 0x1p1023);

            // The contact normal is (4/5, 3/5), so the projected Y component is 1.12 * speed.
            var failure = assertThrows(ArithmeticException.class, world::step);
            assertEquals("Particle contact velocity exceeds the finite range", failure.getMessage());
            assertEquals(previous, world.particles());
            assertEquals(0, world.tick());

            world.setObstacles(List.of());
            world.step();
            assertEquals(new ParticleState(witness, 12, step, 0, 1, 1, 0.5), world.state(witness));
            assertEquals(new ParticleState(moving, 4, 3, -speed, speed, 1, 0.5), world.state(moving));
            assertEquals(1, world.tick());
        }
    }

    @Test
    void preservesNegativeZeroVelocityAfterASubnormalProjection() {
        var obstacle = new Obstacle(1, new ColliderShape.Box(0.5, 0.5), 5, 0);
        for (var mode : ParticleWorld2D.CollisionDetection.values()) {
            var world = new ParticleWorld2D(2, 0, 0, mode);
            var pin = particle(world, -2 * Double.MIN_VALUE, 0, 0, 0, 0, 0.125);
            var moving = particle(world, 0, 0, 0, 0, 1, 0.125);
            world.createDistanceConstraint(pin, moving, Double.MIN_VALUE, 0);
            world.setObstacles(List.of(obstacle));

            world.step();

            assertEquals(-Double.MIN_VALUE, world.state(moving).x());
            assertEquals(-0.0, world.state(moving).velocityX());
            assertEquals(0, world.state(moving).velocityY());
        }
    }

    @Test
    void checksPaddedContactDepthAtRestWhenTheGeometryCanOverflow() {
        double half = Double.MAX_VALUE * 0.5;
        double center = 0x1p1023;
        var shape = new ColliderShape.Circle(half);
        var left = new Obstacle(1, shape, -center, 0);
        var right = new Obstacle(2, shape, center, 0);
        for (var mode : ParticleWorld2D.CollisionDetection.values()) {
            var world = new ParticleWorld2D(1, 0, 0, mode);
            var moving = particle(world, -half, 0, 0, 0, 1, center);
            world.step();
            var before = world.state(moving);

            // Each ordered projection is finite and together they return the particle to its start.
            world.setObstacles(List.of(right, left));
            var failure = assertThrows(ArithmeticException.class, world::step);
            assertEquals("Collision penetration exceeds the available numeric range", failure.getMessage());
            assertEquals(1, world.tick());
            assertEquals(before, world.state(moving));

            world.setObstacles(List.of());
            world.step();
            assertEquals(2, world.tick());
            assertEquals(before, world.state(moving));
        }
    }

    @Test
    void sweepsHighSpeedParticlesAgainstThinWallsAndPreservesTangentialVelocity() {
        Obstacle wall = new Obstacle(1, new ColliderShape.Box(0.05, 10), 0, 0);
        ParticleWorld2D discrete = new ParticleWorld2D(1.0 / 6, 0, 0);
        ParticleWorld2D continuous = new ParticleWorld2D(1.0 / 6, 0, 0,
                ParticleWorld2D.CollisionDetection.CONTINUOUS);
        discrete.setObstacles(List.of(wall));
        continuous.setObstacles(List.of(wall));
        ParticleHandle fast = particle(discrete, -3, 0, 36, 6, 1, 0.25);
        ParticleHandle sliding = particle(continuous, -3, 0, 36, 6, 1, 0.25);

        discrete.step();
        continuous.step();

        assertEquals(3, discrete.state(fast).x(), EPSILON);
        ParticleState contact = continuous.state(sliding);
        assertEquals(-0.30, contact.x(), EPSILON);
        assertEquals(1, contact.y(), EPSILON);
        assertEquals(0, contact.velocityX(), EPSILON);
        assertEquals(6, contact.velocityY(), EPSILON);
        continuous.step();
        assertEquals(-0.30, continuous.state(sliding).x(), EPSILON);
        assertEquals(2, continuous.state(sliding).y(), EPSILON);
    }

    @Test
    void sweepsConstraintProjectionsWithoutMovingThePin() {
        Obstacle wall = new Obstacle(1, new ColliderShape.Box(0.05, 10), 0, 0);
        ParticleWorld2D world = new ParticleWorld2D(STEP, 0, 0,
                ParticleWorld2D.CollisionDetection.CONTINUOUS);
        world.setObstacles(List.of(wall));
        ParticleHandle pin = particle(world, 4, 0, 0, 0, 0, 0.25);
        ParticleHandle moving = particle(world, -3, 0, 0, 0, 1, 0.25);
        ParticleState fixed = world.state(pin);
        world.createDistanceConstraint(pin, moving, 1, 0);

        for (int i = 0; i < 3; i++) {
            world.step();
            assertEquals(-0.30, world.state(moving).x(), EPSILON);
            assertEquals(0, world.state(moving).velocityX(), EPSILON);
            assertEquals(fixed, world.state(pin));
        }
    }

    @Test
    void clipsBothCornerContactsAndLeavesFreeParticleVelocityAlone() {
        var floor = new Obstacle(1, new ColliderShape.Box(8, 0.125), 0, 0);
        var wall = new Obstacle(2, new ColliderShape.Box(0.125, 8), 0, 0);
        var world = new ParticleWorld2D(1, 0, 0, ParticleWorld2D.CollisionDetection.CONTINUOUS);
        world.setObstacles(List.of(wall, floor));
        var moving = particle(world, -1, 1, 2, -2, 1, 0.125);
        var free = particle(world, -16, 16, 1, 1, 1, 0.125);

        world.step();

        assertEquals(new ParticleState(moving, -0.25, 0.25, 0, 0, 1, 0.125), world.state(moving));
        assertEquals(new ParticleState(free, -15, 17, 1, 1, 1, 0.125), world.state(free));

        world.setObstacles(List.of(floor));
        world.applyForce(moving, 0.5, -0.5);
        world.step();

        assertEquals(new ParticleState(moving, 0.25, 0.25, 0.5, 0, 1, 0.125), world.state(moving));
        assertEquals(new ParticleState(free, -14, 18, 1, 1, 1, 0.125), world.state(free));
    }

    @Test
    void resolvesExistingOverlapAndSweepsTheNextStep() {
        ParticleWorld2D world = new ParticleWorld2D(1, 0, 0,
                ParticleWorld2D.CollisionDetection.CONTINUOUS);
        world.setObstacles(List.of(
                new Obstacle(2, new ColliderShape.Circle(0.1), 2, 0),
                new Obstacle(1, new ColliderShape.Box(0.1, 10), 0, 0)));
        ParticleHandle moving = particle(world, 0.09, 0, 0, 0, 1, 0.125);
        world.step();
        assertEquals(0.225, world.state(moving).x(), EPSILON);

        world.applyForce(moving, 4, 0);
        world.step();
        assertEquals(1.775, world.state(moving).x(), EPSILON);
        assertEquals(0, world.state(moving).velocityX(), EPSILON);
    }

    @Test
    void checksNewObstaclesAndRevisitsAnEarlierObstacleAfterACorrection() {
        var floor = new ColliderShape.Box(0.25, 0.125);
        var pushRight = new Obstacle(2, new ColliderShape.Box(0.375, 3), -0.75, 0);
        for (var mode : ParticleWorld2D.CollisionDetection.values()) {
            var world = new ParticleWorld2D(1, 0, 0, mode);
            world.setObstacles(List.of(new Obstacle(1, floor, 5, 5)));
            ParticleHandle moving = particle(world, -0.5625, 0.25, 0, 0, 1, 0.25);
            ParticleHandle pin = particle(world, -5, 5, 0, 0, 0, 0.25);
            world.step();
            assertEquals(-0.5625, world.state(moving).x());
            assertEquals(0.25, world.state(moving).y());

            world.setObstacles(List.of(pushRight, new Obstacle(1, floor, 0, 0)));
            world.step();

            assertEquals(-0.125, world.state(moving).x());
            assertEquals(0.375, world.state(moving).y());
            assertEquals(new ParticleState(pin, -5, 5, 0, 0, 0, 0.25), world.state(pin));
            assertEquals(2, world.tick());
        }
    }

    @Test
    void removesOnlyTheConstraintsIncidentToAParticleAfterExplicitUnlinking() {
        var world = new ParticleWorld2D(1, 0, 0);
        var pin = particle(world, 0, 0, 0, 0, 0, 0.125);
        var hub = particle(world, 1, 0, 0, 0, 1, 0.125);
        var leaf = particle(world, 3, 0, 0, 0, 1, 0.125);
        var other = particle(world, 4, 0, 0, 0, 1, 0.125);
        var first = world.createDistanceConstraint(pin, hub, 1, 0);
        var explicit = world.createDistanceConstraint(hub, leaf, 1, 0);
        var parallel = world.createDistanceConstraint(leaf, hub, 1, 0);
        var surviving = world.createDistanceConstraint(pin, leaf, 2, 0);
        var last = world.createDistanceConstraint(hub, other, 1, 0);

        world.removeDistanceConstraint(explicit);
        world.removeParticle(hub);

        assertThrows(IllegalArgumentException.class, () -> world.removeDistanceConstraint(first));
        assertThrows(IllegalArgumentException.class, () -> world.removeDistanceConstraint(parallel));
        assertThrows(IllegalArgumentException.class, () -> world.removeDistanceConstraint(last));
        world.step();
        assertEquals(2, world.state(leaf).x());
        assertEquals(4, world.state(other).x());

        world.removeParticle(leaf);
        assertThrows(IllegalArgumentException.class, () -> world.removeDistanceConstraint(surviving));
        world.removeParticle(pin);
        assertEquals(List.of(world.state(other)), world.particles());
    }

    @Test
    void validatesWorldOwnershipDefinitionsAndConstraintLifetimes() {
        assertThrows(IllegalArgumentException.class, () -> new ParticleWorld2D(0, 0, 0));
        assertThrows(IllegalArgumentException.class, () -> new ParticleWorld2D(STEP, Double.NaN, 0));
        assertThrows(IllegalArgumentException.class, () -> new ParticleDefinition(0, 0, 1, 0, 0, 0.1));
        assertThrows(IllegalArgumentException.class, () -> new ParticleDefinition(0, 0, 0, 0, Double.MIN_VALUE, 0.1));
        assertThrows(IllegalArgumentException.class, () -> new ParticleDefinition(0, 0, 0, 0, -1, 0.1));
        assertThrows(IllegalArgumentException.class, () -> new ParticleDefinition(0, 0, 0, 0, 1, Double.POSITIVE_INFINITY));

        ParticleWorld2D world = new ParticleWorld2D(STEP, 0, -10);
        ParticleWorld2D other = new ParticleWorld2D(STEP, 0, 0);
        ParticleHandle pin = particle(world, 0, 3, 0, 0, 0, 0.1);
        ParticleHandle otherPin = particle(world, 1, 3, 0, 0, 0, 0.1);
        ParticleHandle moving = particle(world, 0, 2, 0, 0, 1, 0.1);
        ParticleHandle foreignPin = particle(other, 0, 3, 0, 0, 0, 0.1);
        ParticleHandle foreignMoving = particle(other, 0, 2, 0, 0, 1, 0.1);
        DistanceConstraintHandle foreign = other.createDistanceConstraint(foreignPin, foreignMoving, 1, 0);
        assertEquals(pin.id(), foreignPin.id());
        assertThrows(IllegalArgumentException.class, () -> world.state(foreignPin));
        assertThrows(IllegalArgumentException.class, () -> world.applyForce(pin, 0, 1));
        assertThrows(IllegalArgumentException.class, () -> world.createDistanceConstraint(foreignPin, moving, 1, 0));
        assertThrows(IllegalArgumentException.class, () -> world.createDistanceConstraint(pin, pin, 1, 0));
        assertThrows(IllegalArgumentException.class, () -> world.createDistanceConstraint(pin, otherPin, 1, 0));
        assertThrows(IllegalArgumentException.class, () -> world.createDistanceConstraint(pin, moving, 0, 0));
        assertThrows(IllegalArgumentException.class, () -> world.createDistanceConstraint(pin, moving, 1, -1));
        assertThrows(IllegalArgumentException.class,
                () -> world.createDistanceConstraint(pin, moving, 1, Double.POSITIVE_INFINITY));
        assertThrows(IllegalArgumentException.class, () -> world.setObstacles(List.of(floor(), floor())));
        assertThrows(UnsupportedOperationException.class, () -> world.particles().clear());

        DistanceConstraintHandle constraint = world.createDistanceConstraint(pin, moving, 1, 0);
        assertEquals(constraint.id(), foreign.id());
        assertThrows(IllegalArgumentException.class, () -> world.removeDistanceConstraint(foreign));
        world.step();
        assertEquals(2, world.state(moving).y(), EPSILON);
        world.removeDistanceConstraint(constraint);
        assertThrows(IllegalArgumentException.class, () -> world.removeDistanceConstraint(constraint));
        DistanceConstraintHandle replacement = world.createDistanceConstraint(pin, moving, 1, 0);
        world.removeParticle(pin);
        assertThrows(IllegalArgumentException.class, () -> world.removeParticle(pin));
        assertThrows(IllegalArgumentException.class, () -> world.removeDistanceConstraint(replacement));

        world.step();

        assertEquals(-10 * STEP, world.state(moving).velocityY(), EPSILON);
        assertEquals(List.of(otherPin, moving), world.particles().stream().map(ParticleState::handle).toList());
    }

    @Test
    void recoversBothVelocitiesWhenTheDisplacementsOverflow() {
        double max = Double.MAX_VALUE;
        for (var mode : ParticleWorld2D.CollisionDetection.values()) {
            for (double step : new double[]{2, max}) {
                var world = new ParticleWorld2D(step, 0, 0, mode);
                double speed = step == 2 ? max : 2;
                var mover = particle(world, -max, max, speed, -speed, 1, 0.125);

                world.step();

                ParticleState state = world.state(mover);
                assertEquals(1, world.tick());
                assertEquals(max, state.x());
                assertEquals(-max, state.y());
                assertEquals(speed, state.velocityX());
                assertEquals(-speed, state.velocityY());
            }
        }
    }

    @Test
    void continuousPredictionAcceptsWideMovementWithProvableAxisSeparation() {
        for (boolean vertical : new boolean[]{false, true}) {
            var world = new ParticleWorld2D(2, 0, 0, ParticleWorld2D.CollisionDetection.CONTINUOUS);
            var box = vertical ? new ColliderShape.Box(0.875, 0.25) : new ColliderShape.Box(0.25, 0.875);
            double offset = -0x1p-55;
            world.setObstacles(List.of(new Obstacle(1, box, vertical ? offset : 0, vertical ? 0 : offset),
                    new Obstacle(2, new ColliderShape.Circle(0.25), vertical ? 3 : 0, vertical ? 0 : 3)));
            double max = Double.MAX_VALUE;
            var mover = particle(world, vertical ? 1 : -max, vertical ? max : 1,
                    vertical ? 0 : max, vertical ? -max : 0, 1, 0.125);

            world.step();

            assertEquals(new ParticleState(mover, vertical ? 1 : max, vertical ? -max : 1,
                    vertical ? 0 : max, vertical ? -max : 0, 1, 0.125), world.state(mover));
        }
    }

    @Test
    void wideSweepThatCanMeetAnObstacleRollsBackAndLeavesForcesAvailable() {
        var world = new ParticleWorld2D(2, 0, 0, ParticleWorld2D.CollisionDetection.CONTINUOUS);
        var wall = new ColliderShape.Box(0.125, 0.5);
        world.setObstacles(List.of(new Obstacle(1, wall, 0, 0)));
        var witness = particle(world, 10, 5, 0, 0, 1, 0.125);
        var mover = particle(world, -Double.MAX_VALUE, 0.625, Double.MAX_VALUE, 0, 1, 0.125);
        var before = world.particles();
        world.applyForce(witness, 0.125, 0);

        var failure = assertThrows(ArithmeticException.class, world::step);
        assertEquals("Particle sweep displacement exceeds the finite range", failure.getMessage());
        assertEquals(0, world.tick());
        assertEquals(before, world.particles());

        world.setObstacles(List.of(new Obstacle(1, wall, 0, -2)));
        world.step();

        assertEquals(1, world.tick());
        assertEquals(Double.MAX_VALUE, world.state(mover).x());
        assertEquals(10.5, world.state(witness).x());
        assertEquals(0.25, world.state(witness).velocityX());
    }

    @Test
    void verifiesAWideSweepAfterTwoDistanceProjections() {
        var world = new ParticleWorld2D(2, 0, 0, ParticleWorld2D.CollisionDetection.CONTINUOUS);
        world.setObstacles(List.of(new Obstacle(1, new ColliderShape.Box(0.125, 0.5), 0, -2)));
        double unit = 0x1p1022;
        var leftPin = particle(world, 0, 0, 0, 0, 0, 0.125);
        var rightPin = particle(world, 2.75 * unit, 0, 0, 0, 0, 0.125);
        var mover = particle(world, -3 * unit, 0, 0, 0, 1, 0.125);
        world.createDistanceConstraint(leftPin, mover, 1.75 * unit, 0);
        world.createDistanceConstraint(rightPin, mover, unit, 0);

        world.step();

        assertEquals(new ParticleState(mover, 1.75 * unit, 0, 2.375 * unit, 0, 1, 0.125), world.state(mover));
    }

    @Test
    void recoversBothPredictedPositionsWhenTheShortStepScalesAnOverflowingAcceleration() {
        for (var mode : ParticleWorld2D.CollisionDetection.values()) {
            var world = new ParticleWorld2D(0x1p-6, 0x1p1021, -0x1p1021, mode);
            var mover = particle(world, 0, 0, 0, 0, 0.5, 0.125);
            world.applyForce(mover, 0x1p1023, -0x1p1023);

            world.step();

            assertEquals(new ParticleState(mover, 0x1.2p1012, -0x1.2p1012,
                    0x1.2p1018, -0x1.2p1018, 0.5, 0.125), world.state(mover));
        }
    }

    @Test
    void recoversWhenInitialVelocityCancelsPartOfAnOverflowingAcceleration() {
        var world = new ParticleWorld2D(1, 0x1p1021, -0.25);
        var mover = particle(world, 0, 0.375, -0x1p1023, 0.5, 0.5, 0.125);
        world.applyForce(mover, 0x1p1023, 0);

        world.step();

        assertEquals(new ParticleState(mover, 0x1.4p1023, 0.625, 0x1.4p1023, 0.25, 0.5, 0.125),
                world.state(mover));
    }

    @Test
    void recoveredPredictionStillSweepsAThinObstacleInContinuousMode() {
        double radius = 0x1p-980;
        var wall = new Obstacle(1, new ColliderShape.Box(radius, 16 * radius), 8 * radius, 0);
        for (var mode : ParticleWorld2D.CollisionDetection.values()) {
            var world = new ParticleWorld2D(0x1p-1000, 0, 0, mode);
            world.setObstacles(List.of(wall));
            var mover = particle(world, 0, 0, 0, 0, 0.5, radius);
            world.applyForce(mover, 0x1p1023, 0);

            world.step();

            boolean sweeps = mode == ParticleWorld2D.CollisionDetection.CONTINUOUS;
            assertEquals((sweeps ? 6 : 16) * radius, world.state(mover).x());
            assertEquals(sweeps ? 0 : 0x1p24, world.state(mover).velocityX());
        }
    }

    @Test
    void truePredictionOverflowPreservesStateAndForceBeforeTheFiniteNeighborSucceeds() {
        var world = new ParticleWorld2D(1, 0, 0);
        var witness = particle(world, 0, 0, 0, 0, 1, 0.125);
        var overflowing = particle(world, 0, 0, -0x1p970, 0, 0.5, 0.125);
        world.applyForce(witness, 0.5, 0);
        world.applyForce(overflowing, 0x1p1023, 0);
        List<ParticleState> before = world.particles();

        var failure = assertThrows(ArithmeticException.class, world::step);
        assertEquals("Predicted particle position exceeds the finite range", failure.getMessage());
        assertEquals(0, world.tick());
        assertEquals(before, world.particles());

        world.removeParticle(overflowing);
        var finite = particle(world, 0, 0, -Math.nextUp(0x1p970), 0, 0.5, 0.125);
        world.applyForce(finite, 0x1p1023, 0);
        world.step();

        assertEquals(1, world.tick());
        assertEquals(0.5, world.state(witness).velocityX());
        assertEquals(Double.MAX_VALUE, world.state(finite).x());
        assertEquals(Double.MAX_VALUE, world.state(finite).velocityX());
    }

    @Test
    void recoveredVelocityThatStillOverflowsPositionKeepsTheParticleForce() {
        var world = new ParticleWorld2D(1, 0, 0);
        var mover = particle(world, Double.MAX_VALUE, 0, -0x1p1023, 0, 0.5, 0.125);
        var before = world.state(mover);
        world.applyForce(mover, 0x1p1023, 0);

        var failure = assertThrows(ArithmeticException.class, world::step);
        assertEquals("Predicted particle position exceeds the finite range", failure.getMessage());
        assertEquals(0, world.tick());
        assertEquals(before, world.state(mover));

        world.applyForce(mover, -0x1p1023, 0);
        world.step();

        assertEquals(1, world.tick());
        assertEquals(Double.MAX_VALUE - 0x1p1023, world.state(mover).x());
        assertEquals(-0x1p1023, world.state(mover).velocityX());
    }

    @Test
    void unrepresentableReconstructedVelocityRollsBackAndRetainsForce() {
        var world = new ParticleWorld2D(1.5, 0, 0);
        var witness = particle(world, 0, 0, 0, 0, 1, 0.125);
        var mover = particle(world, -0x1.8p1023, 0, 0x1p1023, 0, 1, 0.125);
        var pin = particle(world, Double.MAX_VALUE, 0, 0, 0, 0, 0.125);
        var constraint = world.createDistanceConstraint(mover, pin, 0x1p1020, 0);
        world.applyForce(witness, 0.5, 0);
        List<ParticleState> before = world.particles();

        var failure = assertThrows(ArithmeticException.class, world::step);
        assertEquals("Reconstructed particle velocity exceeds the finite range", failure.getMessage());
        assertEquals(0, world.tick());
        assertEquals(before, world.particles());

        world.removeDistanceConstraint(constraint);
        world.step();
        assertEquals(1, world.tick());
        assertEquals(0, world.state(mover).x());
        assertEquals(0.75, world.state(witness).velocityX());
        assertEquals(1.125, world.state(witness).x());
    }

    @Test
    void projectsAxialConstraintsWhenTheCenterDistanceOverflows() {
        double max = Double.MAX_VALUE;
        double half = max * 0.5;
        for (boolean vertical : new boolean[]{false, true}) {
            var world = new ParticleWorld2D(1, 0, 0);
            var a = particle(world, vertical ? 0 : -max, vertical ? -max : 0, 0, 0, 1, 0.125);
            var b = particle(world, vertical ? 0 : max, vertical ? max : 0, 0, 0, 1, 0.125);
            world.createDistanceConstraint(vertical ? b : a, vertical ? a : b, max, 0);

            world.step();

            assertEquals(1, world.tick());
            var first = world.state(a);
            var second = world.state(b);
            assertEquals(vertical ? 0 : -half, first.x());
            assertEquals(vertical ? -half : 0, first.y());
            assertEquals(vertical ? 0 : half, second.x());
            assertEquals(vertical ? half : 0, second.y());
            assertEquals(half, vertical ? first.velocityY() : first.velocityX());
            assertEquals(-half, vertical ? second.velocityY() : second.velocityX());
        }
    }

    @Test
    void projectsAnOverflowingAxialDistanceWhileKeepingTheAnchorFixed() {
        double endpoint = 0x1.8p1023;
        var world = new ParticleWorld2D(1, 0, 0);
        var anchor = particle(world, -endpoint, 0, 0, 0, 0, 0.125);
        var moving = particle(world, endpoint, 0, 0, 0, 1, 0.125);
        world.createDistanceConstraint(anchor, moving, endpoint, 0);

        world.step();

        assertEquals(1, world.tick());
        assertEquals(-endpoint, world.state(anchor).x());
        assertEquals(0, world.state(anchor).velocityX());
        assertEquals(0, world.state(moving).x());
        assertEquals(-endpoint, world.state(moving).velocityX());
    }

    @Test
    void projectsAnObliqueDistanceThatAloneExceedsTheFiniteRange() {
        double unit = 13 * 0x1p1018;
        var world = new ParticleWorld2D(1, 0, 0);
        var a = particle(world, -1.5 * unit, -2 * unit, 0, 0, 1, 0.125);
        var b = particle(world, 1.5 * unit, 2 * unit, 0, 0, 1, 0.125);
        world.createDistanceConstraint(a, b, 3.75 * unit, 0);

        world.step();

        assertEquals(new ParticleState(a, -1.125 * unit, -1.5 * unit,
                0.375 * unit, 0.5 * unit, 1, 0.125), world.state(a));
        assertEquals(new ParticleState(b, 1.125 * unit, 1.5 * unit,
                -0.375 * unit, -0.5 * unit, 1, 0.125), world.state(b));
    }

    @Test
    void projectsAnOverflowingObliqueComponentWithTheJointReversed() {
        double unit = 5 * 0x1p1020;
        var world = new ParticleWorld2D(1, 0, 0);
        var anchor = particle(world, -1.5 * unit, -2 * unit, 0, 0, 0, 0.125);
        var moving = particle(world, 1.5 * unit, 2 * unit, 0, 0, 1, 0.125);
        var fixed = world.state(anchor);
        world.createDistanceConstraint(moving, anchor, 2.5 * unit, 0);

        world.step();

        assertEquals(fixed, world.state(anchor));
        assertEquals(new ParticleState(moving, 0, 0, -1.5 * unit, -2 * unit, 1, 0.125), world.state(moving));
    }

    @Test
    void obliqueConstraintHandlesTheFiniteErrorRoundingBoundaryOnRetry() {
        var world = new ParticleWorld2D(1, 0, 0);
        var witness = particle(world, 0, 0, 0, 0, 1, 0.125);
        var a = particle(world, -0x1p1023, 0, 0, 0, 1, 0.125);
        var b = particle(world, 0x1p1023, Double.MIN_VALUE, 0, 0, 1, 0.125);
        var constraint = world.createDistanceConstraint(a, b, 0x1p970, 0);
        var before = world.particles();
        world.applyForce(witness, 0.125, 0);

        var failure = assertThrows(ArithmeticException.class, world::step);
        assertEquals("Particle distance constraint exceeds the finite range", failure.getMessage());
        assertEquals(0, world.tick());
        assertEquals(before, world.particles());

        world.removeDistanceConstraint(constraint);
        double rest = Math.nextUp(0x1p970);
        world.createDistanceConstraint(a, b, rest, 0);
        world.step();

        assertEquals(1, world.tick());
        assertEquals(rest, world.state(b).x() - world.state(a).x());
        assertEquals(0.125, world.state(witness).velocityX());
    }

    @Test
    void appliesFiniteHardProjectionsWhenTheAccumulatedMultiplierOverflows() {
        double unit = 0x1p1022;
        for (boolean vertical : new boolean[]{false, true}) {
            var world = new ParticleWorld2D(2, 0, 0, ParticleWorld2D.CollisionDetection.CONTINUOUS);
            world.setObstacles(List.of(new Obstacle(1, new ColliderShape.Circle(0.25),
                    vertical ? 2 : 0, vertical ? 0 : 2)));
            double right = vertical ? -2.75 * unit : 2.75 * unit;
            double initial = vertical ? 3 * unit : -3 * unit;
            var middle = particle(world, 0, 0, 0, 0, 0, 0.125);
            var anchor = particle(world, vertical ? 0 : right, vertical ? right : 0, 0, 0, 0, 0.125);
            var mover = particle(world, vertical ? 0 : initial, vertical ? initial : 0, 0, 0, 1, 0.125);
            world.createDistanceConstraint(middle, mover, unit, 0);
            world.createDistanceConstraint(vertical ? mover : anchor, vertical ? anchor : mover, 0.5 * unit, 0);

            world.step();

            assertEquals(new ParticleState(mover, vertical ? 0 : 2.25 * unit, vertical ? -2.25 * unit : 0,
                    vertical ? 0 : 2.625 * unit, vertical ? -2.625 * unit : 0, 1, 0.125), world.state(mover));
        }
    }

    @Test
    void overflowingCompliantMultiplierPreservesTheStateAndForcesOnRetry() {
        double unit = 0x1p1022;
        var world = new ParticleWorld2D(2, 0, 0);
        var middle = particle(world, 0, 0, 0, 0, 0, 0.125);
        var right = particle(world, 2.75 * unit, 0, 0, 0, 0, 0.125);
        var mover = particle(world, -3 * unit, 0, 0, 0, 1, 0.125);
        var witness = particle(world, 0, 0, 0, 0, 1, 0.125);
        world.createDistanceConstraint(middle, mover, unit, 0);
        var soft = world.createDistanceConstraint(right, mover, 0.5 * unit, 0x1p-100);
        var before = world.particles();
        world.applyForce(witness, 0.125, 0);

        var failure = assertThrows(ArithmeticException.class, world::step);
        assertEquals("Particle distance constraint exceeds the finite range", failure.getMessage());
        assertEquals(0, world.tick());
        assertEquals(before, world.particles());

        world.removeDistanceConstraint(soft);
        world.createDistanceConstraint(right, mover, 0.5 * unit, 0);
        world.step();

        assertEquals(1, world.tick());
        assertEquals(2.25 * unit, world.state(mover).x());
        assertEquals(0.5, world.state(witness).x());
        assertEquals(0.25, world.state(witness).velocityX());
    }

    @Test
    void failedProjectionLeavesTickParticleStatesAndPendingForceAvailableForRetry() {
        ParticleWorld2D world = new ParticleWorld2D(STEP, 0, 0);
        ParticleHandle moving = particle(world, 0, 0, 0, 0, 1, 0.125);
        ParticleHandle pin = particle(world, -Double.MAX_VALUE, 0, 0, 0, 0, 0.125);
        ParticleHandle distant = particle(world, Double.MAX_VALUE, 0, 0, 0, 1, 0.125);
        DistanceConstraintHandle constraint = world.createDistanceConstraint(pin, distant, 1, 0);
        List<ParticleState> before = world.particles();
        world.applyForce(moving, 60, 0);

        assertThrows(ArithmeticException.class, world::step);
        assertEquals(0, world.tick());
        assertEquals(before, world.particles());

        world.removeDistanceConstraint(constraint);
        world.step();
        assertEquals(1, world.tick());
        assertEquals(STEP, world.state(moving).x(), EPSILON);
        assertEquals(1, world.state(moving).velocityX(), EPSILON);
        world.step();
        assertEquals(1, world.state(moving).velocityX(), EPSILON);
    }

    @Test
    void scalesComplianceAndInverseMassWhenTheUnscaledCoefficientWouldOverflow() {
        double step = 0.1;
        double mass = 1e-308;
        double compliance = Double.MAX_VALUE;
        ParticleWorld2D world = new ParticleWorld2D(step, 0, 0);
        ParticleHandle pin = particle(world, 0, 0, 0, 0, 0, 0.125);
        ParticleHandle moving = particle(world, 2, 0, 0, 0, mass, 0.125);
        world.createDistanceConstraint(pin, moving, 1, compliance);

        world.step();

        double relativeWeight = (1 / mass / compliance) * step * step;
        assertEquals(2 - relativeWeight / (1 + relativeWeight), world.state(moving).x(), EPSILON);
    }

    @Test
    void retainsParticleComplianceWhenTheUnscaledCoefficientRoundsToZero() {
        ParticleWorld2D world = new ParticleWorld2D(2, 0, 0);
        ParticleHandle pin = particle(world, 1, 0, 0, 0, 0, 0.125);
        ParticleHandle moving = particle(world, 3, 0, 0, 0, 0x1p1023, 0.125);
        world.createDistanceConstraint(pin, moving, 0.5, Double.MIN_VALUE);

        world.step();

        // The exact normalized compliance is 2^-53, so the final position rounds above 1.5.
        double expected = Math.nextUp(1.5);
        assertEquals(expected, world.state(moving).x());
        assertEquals((expected - 3) / 2, world.state(moving).velocityX());
        assertEquals(1, world.state(pin).x());
    }

    @Test
    void roundsParticleComplianceOnlyAfterNormalizingItsSubnormalCoefficient() {
        ParticleWorld2D world = new ParticleWorld2D(1.5, 0, 0);
        ParticleHandle moving = particle(world, 0, 3, 0, 0, 0x1p1023, 0.125);
        ParticleHandle pin = particle(world, 0, 1, 0, 0, 0, 0.125);
        world.createDistanceConstraint(moving, pin, 0.5, Double.MIN_VALUE);

        world.step();

        // The exact normalized compliance is 2^-49 / 9.
        double expected = Math.nextUp(1.5);
        assertEquals(expected, world.state(moving).y());
        assertEquals((expected - 3) / 1.5, world.state(moving).velocityY());
        assertEquals(1, world.state(pin).y());
    }

    private static double relaxedSpringLength(int frequency) {
        ParticleWorld2D world = new ParticleWorld2D(1.0 / frequency, 0, -10);
        ParticleHandle pin = particle(world, 0, 2, 0, 0, 0, 0.075);
        ParticleHandle mass = particle(world, 0, 1, 0, 0, 1, 0.075);
        world.createDistanceConstraint(pin, mass, 1, 0.005);
        for (int tick = 0; tick < 12 * frequency; tick++) {
            world.step();
        }
        return distance(world.state(pin), world.state(mass));
    }

    private static List<ParticleHandle> rope(ParticleWorld2D world) {
        List<ParticleHandle> result = new ArrayList<>();
        result.add(particle(world, 0, 3, 0, 0, 0, 0.075));
        for (int i = 1; i <= 12; i++) {
            ParticleHandle next = particle(world, i == 12 ? 0.03 : 0, 3 - 0.25 * i,
                    0, 0, 0.1, 0.075);
            world.createDistanceConstraint(result.get(i - 1), next, 0.25, 0.001);
            result.add(next);
        }
        return result;
    }

    private static void link(ParticleWorld2D world, List<Edge> edges, ParticleHandle a, ParticleHandle b, double length) {
        world.createDistanceConstraint(a, b, length, 0.0005);
        edges.add(new Edge(a, b, length));
    }

    private static List<ParticleHandle> collisionParticles(ParticleWorld2D world) {
        return List.of(
                particle(world, 0, 0.4, 2, -2, 1, 0.25),
                particle(world, 1.2, 0.75, 4, 0, 1, 0.25),
                particle(world, 1.35, 0.2, 2, 0, 1, 0.25));
    }

    private static ParticleHandle particle(ParticleWorld2D world, double x, double y,
                                           double vx, double vy, double mass, double radius) {
        return world.createParticle(new ParticleDefinition(x, y, vx, vy, mass, radius));
    }

    private static Obstacle floor() {
        return new Obstacle(10, new ColliderShape.Box(10, 0.5), 0, -0.5);
    }

    private static double distance(ParticleState a, ParticleState b) {
        return Math.hypot(b.x() - a.x(), b.y() - a.y());
    }

    private static void sameMotion(ParticleState a, ParticleState b) {
        assertEquals(a.x(), b.x());
        assertEquals(a.y(), b.y());
        assertEquals(a.velocityX(), b.velocityX());
        assertEquals(a.velocityY(), b.velocityY());
    }

    private record Edge(ParticleHandle a, ParticleHandle b, double restLength) {
    }
}
