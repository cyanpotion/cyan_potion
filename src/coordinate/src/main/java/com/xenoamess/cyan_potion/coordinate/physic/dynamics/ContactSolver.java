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

import com.xenoamess.cyan_potion.coordinate.physic.dynamics.CollisionGeometry.Contact;
import com.xenoamess.cyan_potion.coordinate.physic.dynamics.PhysicsWorld2D.Body;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Resolves contacts for one fixed step in ascending body-handle order. */
final class ContactSolver {
    private static final int VELOCITY_ITERATIONS = 8;
    private static final int POSITION_ITERATIONS = 8;
    // The thresholds use the world's position units and units per second, respectively.
    private static final double POSITION_SLOP = 0.001;
    private static final double BOUNCE_SPEED = 0.5;
    private static final double POSITION_CORRECTION_RATE = 0.8;
    private static final double MAX_POSITION_CORRECTION = 0.25;
    private static final double SAME_NORMAL_DOT = 1 - 1e-12;
    // Carry impulses across up to five degrees of normal drift and tolerate low solver residual speeds.
    private static final double WARM_START_NORMAL_DOT = Math.cos(Math.toRadians(5));
    private static final double WARM_START_SEPARATION_SPEED = 0.05;

    private ContactSolver() {
    }

    static Step solveVelocitiesBeforeMove(List<Body> bodies, Cache cache) {
        Map<BodyPair, VelocityConstraint> constraints = collect(bodies, Map.of());
        // All restitution targets must use velocities captured before the first cached impulse.
        for (var entry : constraints.entrySet()) {
            entry.getValue().warmStart(cache.impulses.get(entry.getKey()));
        }
        solveVelocities(constraints.values());
        return new Step(constraints);
    }

    private static Map<BodyPair, VelocityConstraint> collect(List<Body> bodies,
                                                            Map<BodyPair, VelocityConstraint> previous) {
        Map<BodyPair, VelocityConstraint> constraints = new LinkedHashMap<>();
        for (int first = 0; first < bodies.size(); first++) {
            Body a = bodies.get(first);
            for (int second = first + 1; second < bodies.size(); second++) {
                Body b = bodies.get(second);
                if (!requiresResponse(a, b)) {
                    continue;
                }
                Contact contact = contactBetween(a, b);
                if (contact == null) {
                    continue;
                }
                BodyPair pair = new BodyPair(a.handle, b.handle);
                VelocityConstraint existing = previous.get(pair);
                // The earlier constraint already applied its accumulated impulses.
                if (existing != null && existing.hasSimilarNormal(contact)) {
                    constraints.put(pair, existing);
                } else {
                    constraints.put(pair, new VelocityConstraint(a, b, contact, existing == null));
                }
            }
        }
        return constraints;
    }

    private static void solveVelocities(Collection<VelocityConstraint> constraints) {
        if (constraints.isEmpty()) {
            return;
        }
        for (int iteration = 0; iteration < VELOCITY_ITERATIONS; iteration++) {
            for (VelocityConstraint constraint : constraints) {
                constraint.solve();
            }
        }
    }

    private static void correctPositions(List<Body> bodies) {
        for (int iteration = 0; iteration < POSITION_ITERATIONS; iteration++) {
            boolean corrected = false;
            for (int first = 0; first < bodies.size(); first++) {
                Body a = bodies.get(first);
                for (int second = first + 1; second < bodies.size(); second++) {
                    Body b = bodies.get(second);
                    if (!requiresResponse(a, b)) {
                        continue;
                    }
                    // Earlier corrections in this iteration may have changed this contact.
                    Contact contact = contactBetween(a, b);
                    if (contact != null && contact.depth() > POSITION_SLOP) {
                        correctPosition(a, b, contact);
                        corrected = true;
                    }
                }
            }
            if (!corrected) {
                return;
            }
        }
    }

    private static void correctPosition(Body a, Body b, Contact contact) {
        double correction = POSITION_CORRECTION_RATE * Math.min(
                contact.depth() - POSITION_SLOP, MAX_POSITION_CORRECTION);
        MassShares shares = MassShares.of(a, b);
        double offsetX = correction * contact.normalX();
        double offsetY = correction * contact.normalY();
        if (shares.a() > 0) {
            a.nextX -= shares.a() * offsetX;
            a.nextY -= shares.a() * offsetY;
        }
        if (shares.b() > 0) {
            b.nextX += shares.b() * offsetX;
            b.nextY += shares.b() * offsetY;
        }
    }

    private static boolean requiresResponse(Body a, Body b) {
        return !a.definition.sensor() && !b.definition.sensor() && (a.inverseMass > 0 || b.inverseMass > 0);
    }

    private static Contact contactBetween(Body a, Body b) {
        return CollisionGeometry.between(a.definition.shape(), a.nextX, a.nextY, b.definition.shape(),
                b.nextX, b.nextY);
    }

    static final class Step {
        private final Map<BodyPair, VelocityConstraint> beforeMove;

        private Step(Map<BodyPair, VelocityConstraint> beforeMove) {
            this.beforeMove = beforeMove;
        }

        Cache solveAfterMove(List<Body> bodies) {
            Map<BodyPair, VelocityConstraint> afterMove = collect(bodies, beforeMove);
            solveVelocities(afterMove.values());
            correctPositions(bodies);
            Map<BodyPair, CachedImpulse> impulses = new LinkedHashMap<>();
            for (var entry : afterMove.entrySet()) {
                CachedImpulse impulse = entry.getValue().cacheImpulse();
                if (impulse != null) {
                    impulses.put(entry.getKey(), impulse);
                }
            }
            return impulses.isEmpty() ? Cache.EMPTY : new Cache(impulses);
        }
    }

    static final class Cache {
        static final Cache EMPTY = new Cache(Map.of());

        private final Map<BodyPair, CachedImpulse> impulses;

        private Cache(Map<BodyPair, CachedImpulse> impulses) {
            this.impulses = Map.copyOf(impulses);
        }
    }

    private record CachedImpulse(double normalX, double normalY, double normalChange, double tangentChange) {
    }

    private record BodyPair(BodyHandle a, BodyHandle b) {
    }

    private record MassShares(double a, double b) {
        private static MassShares of(Body a, Body b) {
            // Divide by the larger inverse mass before adding to avoid overflow.
            double scale = Math.max(a.inverseMass, b.inverseMass);
            double scaledA = a.inverseMass / scale;
            double scaledB = b.inverseMass / scale;
            double sum = scaledA + scaledB;
            return new MassShares(scaledA / sum, scaledB / sum);
        }
    }

    private static final class VelocityConstraint {
        private final Body a;
        private final Body b;
        private final MassShares shares;
        private final double normalX;
        private final double normalY;
        private final double friction;
        private final double initialNormalSpeed;
        private final double targetNormalSpeed;
        // Accumulated changes in relative speed equal impulse multiplied by total inverse mass.
        private double normalChange;
        private double tangentChange;

        private VelocityConstraint(Body a, Body b, Contact contact, boolean canBounce) {
            this.a = a;
            this.b = b;
            this.shares = MassShares.of(a, b);
            this.normalX = contact.normalX();
            this.normalY = contact.normalY();
            PhysicsMaterial materialA = a.definition.material();
            PhysicsMaterial materialB = b.definition.material();
            this.friction = Math.sqrt(materialA.friction()) * Math.sqrt(materialB.friction());
            this.initialNormalSpeed = relativeSpeed(normalX, normalY);
            this.targetNormalSpeed = canBounce && initialNormalSpeed < -BOUNCE_SPEED
                    ? -initialNormalSpeed * Math.max(materialA.restitution(), materialB.restitution()) : 0;
        }

        private boolean hasSimilarNormal(Contact contact) {
            return normalAlignment(contact.normalX(), contact.normalY()) >= SAME_NORMAL_DOT;
        }

        private double normalAlignment(double otherX, double otherY) {
            return normalX * otherX + normalY * otherY;
        }

        private void warmStart(CachedImpulse impulse) {
            if (impulse == null || initialNormalSpeed > WARM_START_SEPARATION_SPEED || targetNormalSpeed != 0) {
                return;
            }
            double dot = normalAlignment(impulse.normalX(), impulse.normalY());
            if (dot < WARM_START_NORMAL_DOT) {
                return;
            }
            double cross = impulse.normalX() * normalY - impulse.normalY() * normalX;
            double normal = Math.max(0, dot * impulse.normalChange() + cross * impulse.tangentChange());
            double tangent = clampTangent(-cross * impulse.normalChange() + dot * impulse.tangentChange(), normal);
            if (!Double.isFinite(normal) || !Double.isFinite(tangent)) {
                return;
            }
            normalChange = normal;
            tangentChange = tangent;
            apply(normalChange, normalX, normalY);
            apply(tangentChange, -normalY, normalX);
        }

        private CachedImpulse cacheImpulse() {
            if (normalChange == 0 || targetNormalSpeed != 0) {
                return null;
            }
            Contact finalContact = contactBetween(a, b);
            if (finalContact == null
                    || normalAlignment(finalContact.normalX(), finalContact.normalY()) < WARM_START_NORMAL_DOT) {
                return null;
            }
            return new CachedImpulse(normalX, normalY, normalChange, tangentChange);
        }

        private void solve() {
            double normalSpeed = relativeSpeed(normalX, normalY);
            double nextNormalChange = Math.max(0, normalChange + (targetNormalSpeed - normalSpeed));
            apply(nextNormalChange - normalChange, normalX, normalY);
            normalChange = nextNormalChange;

            if (friction > 0) {
                double tangentX = -normalY;
                double tangentY = normalX;
                double nextTangentChange = clampTangent(tangentChange - relativeSpeed(tangentX, tangentY),
                        normalChange);
                apply(nextTangentChange - tangentChange, tangentX, tangentY);
                tangentChange = nextTangentChange;
            }
        }

        private double clampTangent(double tangent, double normal) {
            double limit = friction * normal;
            return Math.max(-limit, Math.min(limit, tangent));
        }

        private double relativeSpeed(double axisX, double axisY) {
            double speed = 0;
            if (axisX != 0) {
                speed += (b.nextVelocityX - a.nextVelocityX) * axisX;
            }
            if (axisY != 0) {
                speed += (b.nextVelocityY - a.nextVelocityY) * axisY;
            }
            return speed;
        }

        private void apply(double relativeChange, double axisX, double axisY) {
            if (!Double.isFinite(relativeChange)) {
                throw new ArithmeticException("Contact velocity change is outside the supported range");
            }
            if (relativeChange == 0) {
                return;
            }
            if (shares.a() > 0) {
                double changeA = relativeChange * shares.a();
                a.nextVelocityX -= changeA * axisX;
                a.nextVelocityY -= changeA * axisY;
            }
            if (shares.b() > 0) {
                double changeB = relativeChange * shares.b();
                b.nextVelocityX += changeB * axisX;
                b.nextVelocityY += changeB * axisY;
            }
        }
    }
}
