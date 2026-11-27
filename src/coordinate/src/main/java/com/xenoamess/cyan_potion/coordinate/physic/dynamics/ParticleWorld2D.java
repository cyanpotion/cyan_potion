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

import com.xenoamess.cyan_potion.coordinate.physic.dynamics.ColliderSlide2D.Motion;
import com.xenoamess.cyan_potion.coordinate.physic.dynamics.ColliderSlide2D.Obstacle;
import com.xenoamess.cyan_potion.coordinate.physic.dynamics.ColliderSlide2D.Touch;
import com.xenoamess.cyan_potion.coordinate.physic.dynamics.CollisionGeometry.Contact;
import java.math.BigDecimal;
import java.math.MathContext;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * A fixed-step world of circular particles, pinned points and compliant distance constraints.
 * Moving particles collide with stationary obstacles. Continuous detection can be enabled per world.
 * Use an instance from one simulation thread.
 */
public final class ParticleWorld2D {
    private static final int ITERATIONS = 8;
    private static final double RELATIVE_CONTACT_PADDING = 1e-9;

    /** Selects how moving particles interact with stationary obstacles. */
    public enum CollisionDetection {
        /** Corrects overlaps at the end of each distance-constraint iteration. */
        DISCRETE,
        /** Sweeps both predicted movement and the displacement from each constraint iteration. */
        CONTINUOUS
    }

    /**
     * Initial state of a particle.
     *
     * @param x horizontal center position
     * @param y vertical center position
     * @param velocityX horizontal velocity
     * @param velocityY vertical velocity
     * @param mass positive for a moving particle, zero for a pinned point
     * @param radius positive radius of the particle
     */
    public record ParticleDefinition(double x, double y, double velocityX, double velocityY,
                                     double mass, double radius) {
        /** Validates the initial state and requires zero velocity for a pinned point. */
        public ParticleDefinition {
            requireFinite(x, y, "Particle position");
            requireFinite(velocityX, velocityY, "Particle velocity");
            if (!Double.isFinite(mass) || mass < 0 || (mass > 0 && !Double.isFinite(1.0 / mass))) {
                throw new IllegalArgumentException("Mass and moving-particle inverse mass must be finite");
            }
            if (mass == 0 && (velocityX != 0 || velocityY != 0)) {
                throw new IllegalArgumentException("Pinned particle velocity must be zero");
            }
            if (!Double.isFinite(radius) || radius <= 0) {
                throw new IllegalArgumentException("Radius must be finite and positive");
            }
        }
    }

    /**
     * Immutable snapshot of a particle.
     *
     * @param handle identity of the particle in its world
     * @param x horizontal center position
     * @param y vertical center position
     * @param velocityX horizontal velocity
     * @param velocityY vertical velocity
     * @param mass particle mass, zero for a pinned point
     * @param radius radius of the particle
     */
    public record ParticleState(ParticleHandle handle, double x, double y, double velocityX, double velocityY,
                                double mass, double radius) {
    }

    /** Opaque identity of a particle in its owning world. */
    public static final class ParticleHandle {
        private final long id;

        private ParticleHandle(long id) {
            this.id = id;
        }

        /** @return the stable numeric ID within the owning world */
        public long id() {
            return id;
        }
    }

    /** Opaque identity of a distance constraint in its owning world. */
    public static final class DistanceConstraintHandle {
        private final long id;

        private DistanceConstraintHandle(long id) {
            this.id = id;
        }

        /** @return the stable numeric ID within the owning world */
        public long id() {
            return id;
        }
    }

    private final double stepSeconds;
    private final double gravityX;
    private final double gravityY;
    private final CollisionDetection collisionDetection;
    private final Map<ParticleHandle, Particle> particles = new LinkedHashMap<>();
    private final Map<DistanceConstraintHandle, DistanceConstraint> constraints = new LinkedHashMap<>();
    private List<Obstacle> obstacles = List.of();
    private double maximumObstacleExtent;
    private long lastParticleId;
    private long lastConstraintId;
    private long tick;

    /**
     * Creates an empty world with a fixed step and discrete collision detection.
     *
     * @param stepSeconds finite positive step duration
     * @param gravityX horizontal acceleration
     * @param gravityY vertical acceleration
     */
    public ParticleWorld2D(double stepSeconds, double gravityX, double gravityY) {
        this(stepSeconds, gravityX, gravityY, CollisionDetection.DISCRETE);
    }

    /**
     * Creates an empty world with a fixed step and the given stationary obstacle detection mode.
     *
     * @param stepSeconds finite positive step duration
     * @param gravityX horizontal acceleration
     * @param gravityY vertical acceleration
     * @param collisionDetection detection mode for moving particles and stationary obstacles
     */
    public ParticleWorld2D(double stepSeconds, double gravityX, double gravityY,
                           CollisionDetection collisionDetection) {
        if (!Double.isFinite(stepSeconds) || stepSeconds <= 0) {
            throw new IllegalArgumentException("Step duration must be finite and positive");
        }
        requireFinite(gravityX, gravityY, "Gravity");
        this.stepSeconds = stepSeconds;
        this.gravityX = gravityX;
        this.gravityY = gravityY;
        this.collisionDetection = Objects.requireNonNull(collisionDetection, "collisionDetection");
    }

    /**
     * Creates a particle.
     *
     * @param definition initial state
     * @return a handle valid in this world until the particle is removed
     */
    public ParticleHandle createParticle(ParticleDefinition definition) {
        Objects.requireNonNull(definition, "definition");
        long id = Math.incrementExact(lastParticleId);
        ParticleHandle handle = new ParticleHandle(id);
        particles.put(handle, new Particle(handle, definition));
        lastParticleId = id;
        return handle;
    }

    /**
     * Removes a particle and all of its distance constraints.
     *
     * @param handle an active particle in this world
     */
    public void removeParticle(ParticleHandle handle) {
        Particle particle = getParticle(handle);
        while (particle.firstConstraint != null) {
            removeDistanceConstraint(particle.firstConstraint.handle);
        }
        particles.remove(handle);
    }

    /**
     * Reads the last committed state of a particle.
     *
     * @param handle an active particle in this world
     * @return the particle snapshot
     */
    public ParticleState state(ParticleHandle handle) {
        return getParticle(handle).snapshot();
    }

    /** @return immutable particle snapshots ordered by creation ID */
    public List<ParticleState> particles() {
        return particles.values().stream().map(Particle::snapshot).toList();
    }

    /**
     * Accumulates an external force for the next successful step.
     *
     * @param handle an active moving particle in this world
     * @param x horizontal force
     * @param y vertical force
     */
    public void applyForce(ParticleHandle handle, double x, double y) {
        Particle particle = getParticle(handle);
        if (particle.inverseMass == 0) {
            throw new IllegalArgumentException("External forces require a moving particle");
        }
        requireFinite(x, y, "Force");
        double sumX = particle.forceX + x;
        double sumY = particle.forceY + y;
        checkFinite(sumX, sumY, "Accumulated force");
        particle.forceX = sumX;
        particle.forceY = sumY;
    }

    /**
     * Connects two particles with a distance constraint.
     *
     * @param first first active particle in this world
     * @param second second active particle in this world
     * @param restLength finite positive distance between particle centers
     * @param compliance finite nonnegative compliance, zero for a hard constraint
     * @return a handle valid until the constraint or either particle is removed
     */
    public DistanceConstraintHandle createDistanceConstraint(
            ParticleHandle first, ParticleHandle second, double restLength, double compliance) {
        Particle a = getParticle(first);
        Particle b = getParticle(second);
        if (a == b || (a.inverseMass == 0 && b.inverseMass == 0)) {
            throw new IllegalArgumentException("Distance constraint requires distinct particles and a movable particle");
        }
        if (!Double.isFinite(restLength) || restLength <= 0 || !Double.isFinite(compliance) || compliance < 0) {
            throw new IllegalArgumentException("Rest length must be finite and positive and compliance nonnegative");
        }
        long id = Math.incrementExact(lastConstraintId);
        DistanceConstraintHandle handle = new DistanceConstraintHandle(id);
        DistanceConstraint constraint = new DistanceConstraint(handle, a, b, restLength, compliance, stepSeconds);
        constraints.put(handle, constraint);
        constraint.linkAt(a);
        constraint.linkAt(b);
        lastConstraintId = id;
        return handle;
    }

    /**
     * Removes a distance constraint.
     *
     * @param handle an active constraint in this world
     */
    public void removeDistanceConstraint(DistanceConstraintHandle handle) {
        Objects.requireNonNull(handle, "handle");
        DistanceConstraint constraint = constraints.remove(handle);
        if (constraint == null) {
            throw new IllegalArgumentException("Handle does not refer to an active constraint in this world");
        }
        constraint.unlinkAt(constraint.a);
        constraint.unlinkAt(constraint.b);
    }

    /**
     * Replaces the stationary obstacles used in later steps.
     *
     * @param obstacles obstacle snapshot with unique IDs
     */
    public void setObstacles(List<Obstacle> obstacles) {
        List<Obstacle> ordered = new ArrayList<>(List.copyOf(obstacles));
        ordered.sort(Comparator.comparingLong(Obstacle::id));
        double maximumExtent = 0;
        for (int i = 0; i < ordered.size(); i++) {
            Obstacle obstacle = ordered.get(i);
            if (i > 0 && ordered.get(i - 1).id() == obstacle.id()) {
                throw new IllegalArgumentException("Obstacle IDs must be unique");
            }
            ColliderShape shape = obstacle.shape();
            double extent = shape instanceof ColliderShape.Box box
                    ? Math.max(box.halfWidth(), box.halfHeight()) : ((ColliderShape.Circle) shape).radius();
            maximumExtent = Math.max(maximumExtent, extent);
        }
        this.obstacles = List.copyOf(ordered);
        maximumObstacleExtent = maximumExtent;
    }

    /**
     * Advances one fixed step. A failed calculation keeps the previous state and the queued forces.
     */
    public void step() {
        long nextTick = Math.incrementExact(tick);
        boolean hasObstacles = !obstacles.isEmpty();
        boolean sweep = collisionDetection == CollisionDetection.CONTINUOUS && hasObstacles;
        boolean needsProjection = hasObstacles && !sweep;
        for (Particle particle : particles.values()) {
            particle.predict(stepSeconds, gravityX, gravityY);
            if (sweep) {
                particle.lastProjectionX = particle.x;
                particle.lastProjectionY = particle.y;
                needsProjection |= projectObstacles(particle, true);
            }
        }
        for (DistanceConstraint constraint : constraints.values()) {
            constraint.multiplier = 0;
        }
        boolean hasConstraints = !constraints.isEmpty();
        for (int iteration = 0; iteration < ITERATIONS && (hasConstraints || needsProjection); iteration++) {
            for (DistanceConstraint constraint : constraints.values()) {
                constraint.project();
            }
            if (hasObstacles) {
                needsProjection = false;
                for (Particle particle : particles.values()) {
                    needsProjection |= projectObstacles(particle, sweep);
                }
            }
        }
        List<Contact> endpointContacts = null;
        for (Particle particle : particles.values()) {
            if (particle.inverseMass > 0) {
                particle.rebuildVelocity(stepSeconds);
                if (hasObstacles && needsObstacleVelocityClip(particle)) {
                    if (endpointContacts == null) {
                        endpointContacts = new ArrayList<>();
                    }
                    clipObstacleVelocities(particle, endpointContacts);
                }
            }
        }
        for (Particle particle : particles.values()) {
            particle.commit();
        }
        tick = nextTick;
    }

    /** @return the number of successfully committed steps */
    public long tick() {
        return tick;
    }

    private Particle getParticle(ParticleHandle handle) {
        Objects.requireNonNull(handle, "handle");
        Particle particle = particles.get(handle);
        if (particle == null) {
            throw new IllegalArgumentException("Handle does not refer to an active particle in this world");
        }
        return particle;
    }

    private boolean projectObstacles(Particle particle, boolean sweep) {
        if (particle.inverseMass == 0 || (particle.obstacleProjectionComplete
                && Double.doubleToRawLongBits(particle.nextX) == Double.doubleToRawLongBits(particle.lastProjectionX)
                && Double.doubleToRawLongBits(particle.nextY) == Double.doubleToRawLongBits(particle.lastProjectionY))) {
            return false;
        }
        if (sweep && (particle.nextX != particle.lastProjectionX || particle.nextY != particle.lastProjectionY)) {
            double dx = particle.nextX - particle.lastProjectionX;
            double dy = particle.nextY - particle.lastProjectionY;
            if (!Double.isFinite(dx) || !Double.isFinite(dy)) {
                if (sweepMayMeetObstacle(particle)) {
                    throw new ArithmeticException("Particle sweep displacement exceeds the finite range");
                }
                particle.sweepTouches = List.of();
            } else {
                Motion motion = ColliderSlide2D.moveAndSlideOrdered(particle.shape,
                        particle.lastProjectionX, particle.lastProjectionY, dx, dy, obstacles);
                // A newly added obstacle may overlap a particle. Let the penetration solver handle the exit.
                if (motion.status() != ColliderSlide2D.Status.INITIAL_OVERLAP) {
                    particle.nextX = motion.x();
                    particle.nextY = motion.y();
                    // An iteration that cannot verify a new position does not erase the prior hit.
                    if (motion.status() != ColliderSlide2D.Status.ITERATION_LIMIT
                            || motion.appliedX() != 0 || motion.appliedY() != 0 || !motion.touches().isEmpty()) {
                        particle.sweepTouches = motion.touches();
                    }
                } else {
                    particle.sweepTouches = List.of();
                }
            }
        }
        boolean corrected = false;
        double radius = particle.shape.radius();
        for (Obstacle obstacle : obstacles) {
            Contact contact = contactBetween(obstacle, particle, radius);
            if (contact != null && contact.depth() > 0) {
                particle.move(contact.normalX() * contact.depth(), contact.normalY() * contact.depth());
                corrected = true;
            }
        }
        // A correction can move the particle into an obstacle that was already checked.
        particle.obstacleProjectionComplete = !corrected;
        particle.lastProjectionX = particle.nextX;
        particle.lastProjectionY = particle.nextY;
        return corrected;
    }

    private boolean sweepMayMeetObstacle(Particle particle) {
        double minX = Math.min(particle.lastProjectionX, particle.nextX);
        double maxX = Math.max(particle.lastProjectionX, particle.nextX);
        double minY = Math.min(particle.lastProjectionY, particle.nextY);
        double maxY = Math.max(particle.lastProjectionY, particle.nextY);
        double radius = particle.shape.radius();
        for (Obstacle obstacle : obstacles) {
            double halfWidth;
            double halfHeight;
            if (obstacle.shape() instanceof ColliderShape.Box box) {
                halfWidth = box.halfWidth();
                halfHeight = box.halfHeight();
            } else {
                halfWidth = ((ColliderShape.Circle) obstacle.shape()).radius();
                halfHeight = halfWidth;
            }
            if (overlapsSweptAxis(minX, maxX, radius, obstacle.x(), halfWidth)
                    && overlapsSweptAxis(minY, maxY, radius, obstacle.y(), halfHeight)) {
                return true;
            }
        }
        return false;
    }

    private static boolean overlapsSweptAxis(double min, double max, double radius, double center, double halfExtent) {
        double nearest = Math.max(min, Math.min(max, center));
        return !(CollisionGeometry.axisOverlap(radius, nearest, halfExtent, center) < 0);
    }

    private boolean needsObstacleVelocityClip(Particle particle) {
        if (particle.nextVelocityX != 0 || particle.nextVelocityY != 0) {
            return true;
        }
        // Even at rest, the endpoint probe must still report depth overflow.
        double radius = particle.shape.radius();
        double maximumProbeRadius = radius + radius * RELATIVE_CONTACT_PADDING;
        return maximumObstacleExtent + maximumProbeRadius >= Double.MAX_VALUE;
    }

    private void clipObstacleVelocities(Particle particle, List<Contact> endpointContacts) {
        endpointContacts.clear();
        // A projection onto a curved surface can round the center slightly outside it.
        double radius = particle.shape.radius();
        double magnitude = Math.max(radius, Math.max(Math.abs(particle.nextX), Math.abs(particle.nextY)));
        double padding = Math.min(radius * RELATIVE_CONTACT_PADDING, 4 * Math.ulp(magnitude));
        double paddedRadius = Math.min(Double.MAX_VALUE, radius + padding);
        for (Obstacle obstacle : obstacles) {
            Contact contact = contactBetween(obstacle, particle, paddedRadius);
            if (contact != null) {
                endpointContacts.add(contact);
            }
        }
        List<Touch> sweepTouches = particle.sweepTouches;
        if (endpointContacts.isEmpty() && sweepTouches.isEmpty()) {
            return;
        }
        for (int iteration = 0; iteration < ITERATIONS; iteration++) {
            boolean clipped = false;
            // A verified sweep may have backed off farther than the endpoint probe can reach.
            for (int i = 0; i < sweepTouches.size(); i++) {
                Touch touch = sweepTouches.get(i);
                clipped |= clipObstacleVelocity(particle, touch.normalX(), touch.normalY());
            }
            for (int i = 0; i < endpointContacts.size(); i++) {
                Contact contact = endpointContacts.get(i);
                clipped |= clipObstacleVelocity(particle, contact.normalX(), contact.normalY());
            }
            if (!clipped) {
                return;
            }
        }
    }

    private static boolean clipObstacleVelocity(Particle particle, double normalX, double normalY) {
        double speed = Math.fma(particle.nextVelocityX, normalX, particle.nextVelocityY * normalY);
        if (speed >= 0) {
            return false;
        }
        if (Double.isFinite(speed)) {
            particle.nextVelocityX = Math.fma(-speed, normalX, particle.nextVelocityX);
            particle.nextVelocityY = Math.fma(-speed, normalY, particle.nextVelocityY);
        } else {
            // Project along the tangent to avoid subtracting two huge normal components.
            double tangentSpeed = ColliderCastMath.differenceOfProducts(
                    particle.nextVelocityY * 0.5, normalX, particle.nextVelocityX * 0.5, normalY);
            particle.nextVelocityX = -2 * (tangentSpeed * normalY);
            particle.nextVelocityY = 2 * (tangentSpeed * normalX);
        }
        checkFinite(particle.nextVelocityX, particle.nextVelocityY, "Particle contact velocity");
        return true;
    }

    private static Contact contactBetween(Obstacle obstacle, Particle particle, double radius) {
        return CollisionGeometry.againstCircle(obstacle.shape(), obstacle.x(), obstacle.y(),
                particle.nextX, particle.nextY, radius);
    }

    private static void requireFinite(double x, double y, String quantity) {
        if (!Double.isFinite(x) || !Double.isFinite(y)) {
            throw new IllegalArgumentException(quantity + " must be finite");
        }
    }

    private static void checkFinite(double x, double y, String quantity) {
        if (!Double.isFinite(x) || !Double.isFinite(y)) {
            throw new ArithmeticException(quantity + " exceeds the finite range");
        }
    }

    private static final class Particle {
        // A displacement below 2^1025 can differ from a rounding midpoint times the step
        // by as little as 2^-1074. Use enough digits to keep those cases distinct.
        private static final MathContext VELOCITY_RECOVERY_PRECISION = new MathContext(640);

        private final ParticleHandle handle;
        private final ColliderShape.Circle shape;
        private final double mass;
        private final double inverseMass;
        private double x;
        private double y;
        private double velocityX;
        private double velocityY;
        private double forceX;
        private double forceY;
        private double nextX;
        private double nextY;
        private double nextVelocityX;
        private double nextVelocityY;
        private double lastProjectionX;
        private double lastProjectionY;
        private boolean obstacleProjectionComplete;
        private List<Touch> sweepTouches = List.of();
        private DistanceConstraint firstConstraint;

        private Particle(ParticleHandle handle, ParticleDefinition definition) {
            this.handle = handle;
            shape = new ColliderShape.Circle(definition.radius());
            mass = definition.mass();
            inverseMass = mass == 0 ? 0 : 1.0 / mass;
            x = definition.x();
            y = definition.y();
            velocityX = definition.velocityX();
            velocityY = definition.velocityY();
        }

        private void predict(double h, double gravityX, double gravityY) {
            sweepTouches = List.of();
            if (inverseMass == 0) {
                nextX = x;
                nextY = y;
                nextVelocityX = velocityX;
                nextVelocityY = velocityY;
                return;
            }
            obstacleProjectionComplete = false;
            double vx = Math.fma(Math.fma(forceX, inverseMass, gravityX), h, velocityX);
            double vy = Math.fma(Math.fma(forceY, inverseMass, gravityY), h, velocityY);
            nextX = Math.fma(vx, h, x);
            nextY = Math.fma(vy, h, y);
            if (!Double.isFinite(nextX) || !Double.isFinite(nextY)) {
                recoverPrediction(h, gravityX, gravityY);
            }
        }

        private void recoverPrediction(double h, double gravityX, double gravityY) {
            if (!Double.isFinite(nextX) && !Double.isFinite(Math.fma(forceX, inverseMass, gravityX))) {
                nextX = positionWithRecoveredVelocity(forceX, gravityX, h, velocityX, x);
            }
            if (!Double.isFinite(nextY) && !Double.isFinite(Math.fma(forceY, inverseMass, gravityY))) {
                nextY = positionWithRecoveredVelocity(forceY, gravityY, h, velocityY, y);
            }
            checkFinite(nextX, nextY, "Predicted particle position");
        }

        private double positionWithRecoveredVelocity(double force, double gravity, double h, double velocity,
                                                     double position) {
            double recovered = new BigDecimal(force).multiply(new BigDecimal(inverseMass))
                    .add(new BigDecimal(gravity)).multiply(new BigDecimal(h)).add(new BigDecimal(velocity)).doubleValue();
            return Math.fma(recovered, h, position);
        }

        private void move(double dx, double dy) {
            nextX += dx;
            nextY += dy;
            checkFinite(nextX, nextY, "Projected particle position");
        }

        private void rebuildVelocity(double h) {
            nextVelocityX = (nextX - x) / h;
            nextVelocityY = (nextY - y) / h;
            if (!Double.isFinite(nextVelocityX) || !Double.isFinite(nextVelocityY)) {
                recoverVelocity(h);
            }
        }

        private void recoverVelocity(double h) {
            // Dividing a finite displacement by a long step cannot overflow.
            if (h > 1) {
                BigDecimal step = new BigDecimal(h);
                if (!Double.isFinite(nextVelocityX)) {
                    nextVelocityX = exactVelocity(x, nextX, step);
                }
                if (!Double.isFinite(nextVelocityY)) {
                    nextVelocityY = exactVelocity(y, nextY, step);
                }
            }
            checkFinite(nextVelocityX, nextVelocityY, "Reconstructed particle velocity");
        }

        private static double exactVelocity(double start, double end, BigDecimal step) {
            return new BigDecimal(end).subtract(new BigDecimal(start))
                    .divide(step, VELOCITY_RECOVERY_PRECISION).doubleValue();
        }

        private void commit() {
            x = nextX;
            y = nextY;
            velocityX = nextVelocityX;
            velocityY = nextVelocityY;
            forceX = 0;
            forceY = 0;
        }

        private ParticleState snapshot() {
            return new ParticleState(handle, x, y, velocityX, velocityY, mass, shape.radius());
        }
    }

    private static final class DistanceConstraint {
        private static final BigDecimal OVERFLOW_BOUND = new BigDecimal(Double.MAX_VALUE)
                .add(new BigDecimal(0x1p970));

        private final DistanceConstraintHandle handle;
        private final Particle a;
        private final Particle b;
        private final double restLength;
        private final double scaledA;
        private final double scaledB;
        private final double scaledAlpha;
        private final double denominator;
        private double multiplier;

        // Each endpoint has its own chain; the world map still defines projection order.
        private DistanceConstraint previousA;
        private DistanceConstraint nextA;
        private DistanceConstraint previousB;
        private DistanceConstraint nextB;

        private DistanceConstraint(DistanceConstraintHandle handle, Particle a, Particle b,
                                   double restLength, double compliance, double h) {
            this.handle = handle;
            this.a = a;
            this.b = b;
            this.restLength = restLength;
            double alpha = compliance / h / h;
            if (alpha < Double.MIN_NORMAL && compliance > 0) {
                // Normalize the equivalent weights before alpha can lose precision near zero.
                BigDecimal step = new BigDecimal(h);
                BigDecimal stepSquared = step.multiply(step);
                BigDecimal weightA = new BigDecimal(a.inverseMass).multiply(stepSquared);
                BigDecimal weightB = new BigDecimal(b.inverseMass).multiply(stepSquared);
                BigDecimal softness = new BigDecimal(compliance);
                BigDecimal scale = weightA.max(weightB).max(softness);
                scaledA = weightA.divide(scale, MathContext.DECIMAL128).doubleValue();
                scaledB = weightB.divide(scale, MathContext.DECIMAL128).doubleValue();
                scaledAlpha = softness.divide(scale, MathContext.DECIMAL128).doubleValue();
            } else if (Double.isFinite(alpha)) {
                // Scaling the denominator and multiplier together keeps the position update equivalent.
                double scale = Math.max(alpha, Math.max(a.inverseMass, b.inverseMass));
                scaledA = a.inverseMass / scale;
                scaledB = b.inverseMass / scale;
                scaledAlpha = alpha / scale;
            } else {
                // Normalize by alpha without requiring alpha itself to fit in a double.
                BigDecimal step = new BigDecimal(h);
                BigDecimal ratio = step.multiply(step).divide(new BigDecimal(compliance), MathContext.DECIMAL128);
                scaledA = ratio.multiply(new BigDecimal(a.inverseMass)).doubleValue();
                scaledB = ratio.multiply(new BigDecimal(b.inverseMass)).doubleValue();
                scaledAlpha = 1;
            }
            denominator = scaledA + scaledB + scaledAlpha;
        }

        private void linkAt(Particle endpoint) {
            DistanceConstraint next = endpoint.firstConstraint;
            setNextAt(endpoint, next);
            if (next != null) {
                next.setPreviousAt(endpoint, this);
            }
            endpoint.firstConstraint = this;
        }

        private void unlinkAt(Particle endpoint) {
            DistanceConstraint previous = endpoint == a ? previousA : previousB;
            DistanceConstraint next = endpoint == a ? nextA : nextB;
            if (previous == null) {
                endpoint.firstConstraint = next;
            } else {
                previous.setNextAt(endpoint, next);
            }
            if (next != null) {
                next.setPreviousAt(endpoint, previous);
            }
        }

        private void setPreviousAt(Particle endpoint, DistanceConstraint previous) {
            if (endpoint == a) {
                previousA = previous;
            } else {
                previousB = previous;
            }
        }

        private void setNextAt(Particle endpoint, DistanceConstraint next) {
            if (endpoint == a) {
                nextA = next;
            } else {
                nextB = next;
            }
        }

        private void project() {
            double dx = b.nextX - a.nextX;
            double dy = b.nextY - a.nextY;
            double scale = Math.max(Math.abs(dx), Math.abs(dy));
            double nx;
            double ny;
            double error;
            if (scale == 0) {
                nx = a.handle.id() < b.handle.id() ? 1 : -1;
                ny = 0;
                error = -restLength;
            } else if (dy == 0) {
                nx = Math.copySign(1, dx);
                ny = dy;
                error = axialError(scale, a.nextX, b.nextX);
            } else if (dx == 0) {
                nx = dx;
                ny = Math.copySign(1, dy);
                error = axialError(scale, a.nextY, b.nextY);
            } else {
                double x = dx / scale;
                double y = dy / scale;
                double length = Math.hypot(x, y);
                nx = x / length;
                ny = y / length;
                error = length * scale - restLength;
                if (!Double.isFinite(error)) {
                    WideProjection projection = wideObliqueProjection();
                    nx = projection.nx();
                    ny = projection.ny();
                    error = projection.error();
                }
            }
            double delta = -Math.fma(scaledAlpha, multiplier, error) / denominator;
            double accumulated = multiplier + delta;
            // A hard constraint can keep the last finite multiplier because its weight is zero.
            if (Double.isFinite(accumulated)) {
                multiplier = accumulated;
            } else if (scaledAlpha != 0 || !Double.isFinite(delta)) {
                throw new ArithmeticException("Particle distance constraint exceeds the finite range");
            }
            if (scaledA > 0) {
                a.move(-scaledA * delta * nx, -scaledA * delta * ny);
            }
            if (scaledB > 0) {
                b.move(scaledB * delta * nx, scaledB * delta * ny);
            }
        }

        private WideProjection wideObliqueProjection() {
            // Halving before subtraction makes each center difference representable.
            double dx = b.nextX * 0.5 - a.nextX * 0.5;
            double dy = b.nextY * 0.5 - a.nextY * 0.5;
            double scale = Math.max(Math.abs(dx), Math.abs(dy));
            double x = dx / scale;
            double y = dy / scale;
            double length = Math.hypot(x, y);
            return new WideProjection(x / length, y / length, wideObliqueError());
        }

        private double wideObliqueError() {
            BigDecimal dx = new BigDecimal(b.nextX).subtract(new BigDecimal(a.nextX));
            BigDecimal dy = new BigDecimal(b.nextY).subtract(new BigDecimal(a.nextY));
            BigDecimal squared = dx.multiply(dx).add(dy.multiply(dy));
            BigDecimal rest = new BigDecimal(restLength);
            BigDecimal length = squared.sqrt(MathContext.DECIMAL128);
            // Rationalize the difference so subtracting a large rest length retains the small error.
            double error = squared.subtract(rest.multiply(rest))
                    .divide(length.add(rest), MathContext.DECIMAL128).doubleValue();
            if (error >= Double.MAX_VALUE) {
                // At the midpoint above MAX_VALUE, ties round to positive infinity.
                BigDecimal limit = rest.add(OVERFLOW_BOUND);
                return squared.compareTo(limit.multiply(limit)) < 0 ? Double.MAX_VALUE : Double.POSITIVE_INFINITY;
            }
            return error;
        }

        private double axialError(double distance, double start, double end) {
            if (Double.isFinite(distance)) {
                return distance - restLength;
            }
            // The rest length can bring an overflowing center distance back into range.
            return new BigDecimal(end).subtract(new BigDecimal(start)).abs()
                    .subtract(new BigDecimal(restLength)).doubleValue();
        }

        private record WideProjection(double nx, double ny, double error) {
        }
    }
}
