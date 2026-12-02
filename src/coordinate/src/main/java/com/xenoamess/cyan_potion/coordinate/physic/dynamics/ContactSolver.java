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
import com.xenoamess.cyan_potion.coordinate.physic.dynamics.DistanceJoint.VelocityRow;
import com.xenoamess.cyan_potion.coordinate.physic.dynamics.PhysicsWorld2D.Body;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Resolves joints and contacts for one fixed step in stable handle order. */
final class ContactSolver {
    private static final double POSITION_CORRECTION_RATE = 0.8;
    private static final double SAME_NORMAL_DOT = 1 - 1e-12;
    // Carry impulses across up to five degrees of normal drift and tolerate low solver residual speeds.
    private static final double WARM_START_NORMAL_DOT = Math.cos(Math.toRadians(5));

    private ContactSolver() {
    }

    static Step solveVelocitiesBeforeMove(BodyBroadPhase broadPhase, List<Body> solidBodies,
                                          Collection<DistanceJoint> joints, Cache cache,
                                          PhysicsSolverSettings settings, boolean hasContactResponse) {
        Map<BodyPair, VelocityConstraint> constraints = hasContactResponse
                ? collect(broadPhase, solidBodies, Map.of(), settings.restitutionSpeedThreshold(), null)
                : Map.of();
        List<VelocityRow> rows = new ArrayList<>(joints.size());
        for (DistanceJoint joint : joints) {
            rows.add(joint.prepareVelocity(cache.jointImpulses.get(joint.handle)));
        }
        // All restitution targets must use velocities captured before the first cached impulse.
        for (var entry : constraints.entrySet()) {
            entry.getValue().warmStart(cache.impulses.get(entry.getKey()), settings.warmStartSeparationSpeed());
        }
        for (VelocityRow row : rows) {
            row.warmStart();
        }
        solveVelocities(constraints.values(), rows, settings.velocityIterations());
        return new Step(broadPhase, constraints, rows, settings);
    }

    private static Map<BodyPair, VelocityConstraint> collect(BodyBroadPhase broadPhase, List<Body> solidBodies,
                                                            Map<BodyPair, VelocityConstraint> previous,
                                                            double restitutionSpeedThreshold,
                                                            PositionCheck positions) {
        Map<BodyPair, VelocityConstraint> constraints = new LinkedHashMap<>();
        broadPhase.visitCandidates(solidBodies, ContactSolver::requiresResponse, (a, b) -> {
            Contact contact = contactBetween(a, b);
            if (contact == null) {
                return;
            }
            if (positions != null && contact.depth() > positions.tolerance) {
                positions.needsCorrection = true;
            }
            BodyPair pair = new BodyPair(a.handle, b.handle);
            VelocityConstraint existing = previous.get(pair);
            // The earlier constraint already applied its accumulated impulses.
            if (existing != null && existing.hasSimilarNormal(contact)) {
                constraints.put(pair, existing);
            } else {
                constraints.put(pair, new VelocityConstraint(a, b, contact, existing == null, restitutionSpeedThreshold));
            }
        });
        return constraints;
    }

    private static void solveVelocities(Collection<VelocityConstraint> constraints, List<VelocityRow> joints,
                                        int iterations) {
        if (constraints.isEmpty() && joints.isEmpty()) {
            return;
        }
        for (int iteration = 0; iteration < iterations; iteration++) {
            for (VelocityRow joint : joints) {
                joint.solveVelocity();
            }
            for (VelocityConstraint constraint : constraints) {
                constraint.solve();
            }
        }
    }

    private static void correctPositions(BodyBroadPhase broadPhase, List<Body> solidBodies, List<VelocityRow> joints,
                                         PhysicsSolverSettings settings, PositionCheck positions) {
        boolean correctedJoint = correctJointPositions(joints, settings.positionCorrectionLimit());
        boolean contactNeedsCorrection = positions != null && positions.needsCorrection;
        if (!contactNeedsCorrection && !correctedJoint) {
            return;
        }
        List<Body> movableBodies = null;
        for (int iteration = 0; iteration < settings.positionIterations(); iteration++) {
            if (iteration > 0) {
                correctedJoint = correctJointPositions(joints, settings.positionCorrectionLimit());
            }
            // A joint may create penetration after a pass that found none. Probe the new pose first.
            if (contactNeedsCorrection || (correctedJoint && positions != null
                    && hasPositionContacts(broadPhase, solidBodies, positions))) {
                if (movableBodies == null) {
                    movableBodies = new ArrayList<>();
                    for (Body body : solidBodies) {
                        if (body.inverseMass > 0) {
                            movableBodies.add(body);
                        }
                    }
                }
                // Once contact corrections begin, later pairs must see the updated positions.
                contactNeedsCorrection = correctContacts(solidBodies, movableBodies, settings);
            }
            if (!contactNeedsCorrection && !correctedJoint) {
                return;
            }
        }
        if (!joints.isEmpty() && contactNeedsCorrection) {
            // A conflicting joint can keep reintroducing penetration during the coupled passes.
            for (int iteration = 0; iteration < settings.positionIterations(); iteration++) {
                if (!correctContacts(solidBodies, movableBodies, settings)) {
                    break;
                }
            }
        }
    }

    private static boolean hasPositionContacts(BodyBroadPhase broadPhase, List<Body> solidBodies,
                                               PositionCheck positions) {
        positions.needsCorrection = false;
        broadPhase.visitCandidates(solidBodies, ContactSolver::requiresResponse, (a, b) -> {
            if (!positions.needsCorrection) {
                Contact contact = contactBetween(a, b);
                positions.needsCorrection = contact != null && contact.depth() > positions.tolerance;
            }
        });
        return positions.needsCorrection;
    }

    private static boolean correctJointPositions(List<VelocityRow> joints, double limit) {
        boolean corrected = false;
        for (VelocityRow joint : joints) {
            corrected |= joint.correctPosition(limit);
        }
        return corrected;
    }

    private static boolean correctContacts(List<Body> solidBodies, List<Body> movableBodies, PhysicsSolverSettings settings) {
        if (movableBodies.isEmpty()) {
            return false;
        }
        boolean corrected = false;
        int nextMovable = 0;
        for (int first = 0; first < solidBodies.size(); first++) {
            Body a = solidBodies.get(first);
            boolean movable = a.inverseMass > 0;
            if (movable) {
                nextMovable++;
            }
            // Each movable body is encountered in ID order, so only its successors remain in either list.
            List<Body> candidates = movable ? solidBodies : movableBodies;
            for (int second = movable ? first + 1 : nextMovable; second < candidates.size(); second++) {
                Body b = candidates.get(second);
                // Earlier corrections in this pass may have changed either position.
                if (separatedOnAxis(a.nextX, b.nextX, a.halfWidth + b.halfWidth)
                        || separatedOnAxis(a.nextY, b.nextY, a.halfHeight + b.halfHeight)
                        || !a.allowsContactWith(b)) {
                    continue;
                }
                Contact contact = contactBetween(a, b);
                if (contact != null && contact.depth() > settings.positionTolerance()) {
                    correctPosition(a, b, contact, settings);
                    corrected = true;
                }
            }
        }
        return corrected;
    }

    private static boolean separatedOnAxis(double first, double second, double extent) {
        double gap = Math.abs(first - second);
        // A strict difference between finite rounded bounds proves separation before rounding.
        return gap > extent && Double.isFinite(gap);
    }

    private static void correctPosition(Body a, Body b, Contact contact, PhysicsSolverSettings settings) {
        double correction = POSITION_CORRECTION_RATE * Math.min(
                contact.depth() - settings.positionTolerance(), settings.positionCorrectionLimit());
        ContactMass shares = ContactMass.ofInverseMasses(a.inverseMass, b.inverseMass);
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
        return (a.inverseMass > 0 || b.inverseMass > 0) && a.allowsContactWith(b);
    }

    private static Contact contactBetween(Body a, Body b) {
        return CollisionGeometry.between(a.definition.shape(), a.nextX, a.nextY, b.definition.shape(),
                b.nextX, b.nextY);
    }

    static double exactRelativeSpeed(Body a, Body b, double axisX, double axisY) {
        // The component differences can overflow even when their projection fits in a double.
        return exactProjectedDifference(a.nextVelocityX, b.nextVelocityX, axisX)
                .add(exactProjectedDifference(a.nextVelocityY, b.nextVelocityY, axisY)).doubleValue();
    }

    private static BigDecimal exactProjectedDifference(double a, double b, double axis) {
        if (!Double.isFinite(a) || !Double.isFinite(b) || !Double.isFinite(axis)) {
            throw new ArithmeticException("Contact velocity projection requires finite inputs");
        }
        return new BigDecimal(b).subtract(new BigDecimal(a)).multiply(new BigDecimal(axis));
    }

    static final class Step {
        private final BodyBroadPhase broadPhase;
        private final Map<BodyPair, VelocityConstraint> beforeMove;
        private final List<VelocityRow> joints;
        private final PhysicsSolverSettings settings;

        private Step(BodyBroadPhase broadPhase, Map<BodyPair, VelocityConstraint> beforeMove,
                     List<VelocityRow> joints, PhysicsSolverSettings settings) {
            this.broadPhase = broadPhase;
            this.beforeMove = beforeMove;
            this.joints = joints;
            this.settings = settings;
        }

        Cache solveAfterMove(List<Body> solidBodies, boolean hasContactResponse) {
            PositionCheck positions = hasContactResponse ? new PositionCheck(settings.positionTolerance()) : null;
            Map<BodyPair, VelocityConstraint> afterMove = positions == null
                    ? Map.of()
                    : collect(broadPhase, solidBodies, beforeMove, settings.restitutionSpeedThreshold(), positions);
            for (VelocityRow joint : joints) {
                joint.updateAfterMove();
            }
            solveVelocities(afterMove.values(), joints, settings.velocityIterations());
            boolean contactNeedsCorrection = positions != null && positions.needsCorrection;
            if (!joints.isEmpty() || contactNeedsCorrection) {
                correctPositions(broadPhase, solidBodies, joints, settings, positions);
            }
            Map<BodyPair, CachedImpulse> impulses = new HashMap<>();
            for (var entry : afterMove.entrySet()) {
                VelocityConstraint constraint = entry.getValue();
                CachedImpulse impulse = constraint.cacheImpulse();
                if (impulse != null) {
                    impulses.put(entry.getKey(), impulse);
                    constraint.a.nextHasWarmStart = true;
                    constraint.b.nextHasWarmStart = true;
                }
            }
            Map<DistanceJointHandle, DistanceJoint.Impulse> jointImpulses = new HashMap<>();
            for (VelocityRow joint : joints) {
                jointImpulses.put(joint.handle(), joint.stageWarmStart());
            }
            return impulses.isEmpty() && jointImpulses.isEmpty() ? Cache.EMPTY : new Cache(impulses, jointImpulses);
        }
    }

    private static final class PositionCheck {
        private final double tolerance;
        private boolean needsCorrection;

        private PositionCheck(double tolerance) {
            this.tolerance = tolerance;
        }
    }

    static final class Cache {
        static final Cache EMPTY = new Cache(Map.of(), Map.of());

        private final Map<BodyPair, CachedImpulse> impulses;
        private final Map<DistanceJointHandle, DistanceJoint.Impulse> jointImpulses;

        private Cache(Map<BodyPair, CachedImpulse> impulses,
                      Map<DistanceJointHandle, DistanceJoint.Impulse> jointImpulses) {
            this.impulses = readOnlyLookup(impulses);
            this.jointImpulses = readOnlyLookup(jointImpulses);
        }

        private static <K, V> Map<K, V> readOnlyLookup(Map<K, V> entries) {
            // The step transfers its freshly built table and retains no writer.
            return entries.size() <= 1 ? Map.copyOf(entries) : Collections.unmodifiableMap(entries);
        }
    }

    private record CachedImpulse(double normalX, double normalY, double normalChange, double tangentChange) {
    }

    private record BodyPair(BodyHandle a, BodyHandle b) {
    }

    private static final class VelocityConstraint {
        private final Body a;
        private final Body b;
        private final ContactMass shares;
        private final double normalX;
        private final double normalY;
        private final double friction;
        private final double initialNormalSpeed;
        private final double targetNormalSpeed;
        // Accumulated changes in relative speed equal impulse multiplied by total inverse mass.
        private double normalChange;
        private double tangentChange;

        private VelocityConstraint(Body a, Body b, Contact contact, boolean canBounce, double restitutionSpeedThreshold) {
            this.a = a;
            this.b = b;
            this.shares = ContactMass.ofInverseMasses(a.inverseMass, b.inverseMass);
            this.normalX = contact.normalX();
            this.normalY = contact.normalY();
            PhysicsMaterial materialA = a.definition.material();
            PhysicsMaterial materialB = b.definition.material();
            this.friction = Math.sqrt(materialA.friction()) * Math.sqrt(materialB.friction());
            this.initialNormalSpeed = relativeSpeed(normalX, normalY);
            this.targetNormalSpeed = canBounce && initialNormalSpeed < -restitutionSpeedThreshold
                    ? ContactMass.bounceSpeed(initialNormalSpeed, Math.max(materialA.restitution(), materialB.restitution())) : 0;
        }

        private boolean hasSimilarNormal(Contact contact) {
            return normalAlignment(contact.normalX(), contact.normalY()) >= SAME_NORMAL_DOT;
        }

        private double normalAlignment(double otherX, double otherY) {
            return normalX * otherX + normalY * otherY;
        }

        private void warmStart(CachedImpulse impulse, double separationSpeed) {
            if (impulse == null || initialNormalSpeed > separationSpeed || targetNormalSpeed != 0) {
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
            // An axis-aligned unit normal or tangent uses the full difference on one axis.
            if (axisX == 0) {
                return axisY == 0 ? 0 : (b.nextVelocityY - a.nextVelocityY) * axisY + 0.0;
            }
            double speed = (b.nextVelocityX - a.nextVelocityX) * axisX + 0.0;
            if (axisY == 0) {
                return speed;
            }
            speed += (b.nextVelocityY - a.nextVelocityY) * axisY;
            return Double.isFinite(speed) ? speed : exactRelativeSpeed(a, b, axisX, axisY);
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
