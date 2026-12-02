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

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * A fixed-step world for translating 2D rigid bodies. Use an instance from one simulation thread.
 * Positions are collider centers and velocities are in world units per second.
 */
public final class PhysicsWorld2D {
    private final double stepSeconds;
    private final double gravityX;
    private final double gravityY;
    private final PhysicsSolverSettings solverSettings;
    private final List<Body> bodies = new ArrayList<>();
    private List<Body> solidBodies = bodies;
    private final Map<BodyHandle, Body> bodiesByHandle = new IdentityHashMap<>();
    private final Map<DistanceJointHandle, DistanceJoint> distanceJoints = new LinkedHashMap<>();
    private final ContactTracker contacts = new ContactTracker();
    private final BodyBroadPhase broadPhase = new BodyBroadPhase();
    private ContactSolver.Cache solverCache = ContactSolver.Cache.EMPTY;
    private int contactResponseBodyCount;
    private int nonStaticBodyCount;
    private boolean contactsDirty;
    private long lastBodyId;
    private long lastDistanceJointId;
    private long tick;

    public PhysicsWorld2D(double stepSeconds, double gravityX, double gravityY) {
        this(stepSeconds, gravityX, gravityY, PhysicsSolverSettings.DEFAULT);
    }

    public PhysicsWorld2D(double stepSeconds, double gravityX, double gravityY, PhysicsSolverSettings solverSettings) {
        if (!Double.isFinite(stepSeconds) || stepSeconds <= 0) {
            throw new IllegalArgumentException("Step duration must be finite and positive");
        }
        requireFinite(gravityX, gravityY, "Gravity");
        this.stepSeconds = stepSeconds;
        this.gravityX = gravityX;
        this.gravityY = gravityY;
        this.solverSettings = Objects.requireNonNull(solverSettings, "solverSettings");
    }

    /** Creates a body and returns a handle valid for this world until the body is removed. */
    public BodyHandle createBody(BodyDefinition definition) {
        Objects.requireNonNull(definition, "definition");
        long id = Math.incrementExact(lastBodyId);
        BodyHandle handle = new BodyHandle(id);
        Body body = new Body(handle, definition);
        if (definition.sensor()) {
            // Keep the existing order and share the full list whenever there are no sensors.
            if (solidBodies == bodies) {
                solidBodies = new ArrayList<>(bodies);
            }
        } else if (solidBodies != bodies) {
            solidBodies.add(body);
        }
        bodies.add(body);
        bodiesByHandle.put(handle, body);
        if (body.respondsToContacts()) {
            contactResponseBodyCount++;
        }
        if (definition.type() != BodyType.STATIC) {
            nonStaticBodyCount++;
        }
        contactsDirty = true;
        lastBodyId = id;
        return handle;
    }

    /**
     * Connects two body centers at a fixed distance. At least one body must be dynamic.
     * The bodies continue to collide, and the solver gives contact priority when a joint conflicts with it.
     *
     * @param first first body in this world
     * @param second second body in this world
     * @param restLength finite positive distance in world units
     * @return a handle valid in this world until the joint or either body is removed
     */
    public DistanceJointHandle createDistanceJoint(BodyHandle first, BodyHandle second, double restLength) {
        Body a = getBody(first);
        Body b = getBody(second);
        if (a == b || (a.inverseMass == 0 && b.inverseMass == 0)) {
            throw new IllegalArgumentException("A distance joint requires two distinct bodies and a dynamic body");
        }
        if (!Double.isFinite(restLength) || restLength <= 0) {
            throw new IllegalArgumentException("Distance joint length must be finite and positive");
        }
        long id = Math.incrementExact(lastDistanceJointId);
        DistanceJointHandle handle = new DistanceJointHandle(id);
        distanceJoints.put(handle, new DistanceJoint(handle, a, b, restLength));
        lastDistanceJointId = id;
        solverCache = ContactSolver.Cache.EMPTY;
        return handle;
    }

    /**
     * Removes a distance joint and releases its bodies from the constraint.
     *
     * @param handle an active distance joint in this world
     */
    public void removeDistanceJoint(DistanceJointHandle handle) {
        Objects.requireNonNull(handle, "handle");
        if (distanceJoints.remove(handle) == null) {
            throw new IllegalArgumentException("Distance joint handle does not refer to an active joint in this world");
        }
        solverCache = ContactSolver.Cache.EMPTY;
    }

    /** Returns the latest committed state of a body. */
    public BodyState state(BodyHandle handle) {
        return getBody(handle).snapshot();
    }

    /** Returns immutable snapshots ordered by body ID. */
    public List<BodyState> bodies() {
        return bodies.stream().map(Body::snapshot).toList();
    }

    /** Returns the current contact filter of an active body. */
    public CollisionFilter collisionFilter(BodyHandle handle) {
        return getBody(handle).collisionFilter;
    }

    /** Changes a body's filter. Contact events reflect the change after the next successful step. */
    public void setCollisionFilter(BodyHandle handle, CollisionFilter filter) {
        Body body = getBody(handle);
        Objects.requireNonNull(filter, "filter");
        if (!filter.equals(body.collisionFilter)) {
            body.collisionFilter = filter;
            contactsDirty = true;
            invalidateWarmStartsFor(body);
        }
    }

    /** Sets the current velocity of a kinematic or dynamic body. */
    public void setVelocity(BodyHandle handle, double x, double y) {
        Body body = getBody(handle);
        if (body.definition.type() == BodyType.STATIC) {
            throw new IllegalArgumentException("Static bodies have no velocity");
        }
        requireFinite(x, y, "Velocity");
        updateVelocity(body, x, y);
    }

    /** Accumulates a force on a dynamic body for the next successful step. */
    public void applyForce(BodyHandle handle, double x, double y) {
        Body body = getDynamicBody(handle);
        requireFinite(x, y, "Force");
        double forceX = body.forceX + x;
        double forceY = body.forceY + y;
        if (!Double.isFinite(forceX) || !Double.isFinite(forceY)) {
            throw new ArithmeticException("Accumulated force overflow for body " + handle.id());
        }
        body.forceX = forceX;
        body.forceY = forceY;
    }

    /** Immediately changes the velocity of a dynamic body by impulse divided by mass. */
    public void applyImpulse(BodyHandle handle, double x, double y) {
        Body body = getDynamicBody(handle);
        requireFinite(x, y, "Impulse");
        double velocityX = Math.fma(x, body.inverseMass, body.velocityX);
        double velocityY = Math.fma(y, body.inverseMass, body.velocityY);
        if (!Double.isFinite(velocityX) || !Double.isFinite(velocityY)) {
            throw new ArithmeticException("Impulse caused velocity overflow for body " + handle.id());
        }
        updateVelocity(body, velocityX, velocityY);
    }

    /**
     * Advances by one fixed step and returns contact changes evaluated at its final pose.
     * If a calculation overflows, the last committed state and pending forces are retained.
     */
    public List<ContactEvent> step() {
        long nextTick = Math.incrementExact(tick);
        // Static geometry cannot move, and removal already ends the affected contacts.
        if (nonStaticBodyCount == 0 && !contactsDirty) {
            solverCache = ContactSolver.Cache.EMPTY;
            tick = nextTick;
            return List.of();
        }
        for (Body body : bodies) {
            body.stageState(gravityX, gravityY, stepSeconds);
        }
        ContactSolver.Step solver = null;
        boolean hasContactResponse = contactResponseBodyCount > 0;
        if ((hasContactResponse && solidBodies.size() > 1) || !distanceJoints.isEmpty()) {
            solver = ContactSolver.solveVelocitiesBeforeMove(broadPhase, solidBodies, distanceJoints.values(),
                    solverCache, solverSettings, hasContactResponse);
        }
        for (Body body : bodies) {
            body.advancePosition(stepSeconds);
            body.checkStagedState();
        }
        ContactSolver.Cache nextSolverCache = ContactSolver.Cache.EMPTY;
        if (solver != null) {
            nextSolverCache = solver.solveAfterMove(solidBodies, hasContactResponse);
            for (Body body : bodies) {
                body.checkStagedState();
            }
        }
        List<ContactEvent> events = contacts.update(nextTick, bodies, broadPhase);
        for (Body body : bodies) {
            body.commit();
        }
        solverCache = nextSolverCache;
        tick = nextTick;
        contactsDirty = false;
        return events;
    }

    /** Removes a body and its joints, and returns its contact end events at the current tick. */
    public List<ContactEvent> removeBody(BodyHandle handle) {
        Body body = getBody(handle);
        List<ContactEvent> ended = contacts.remove(tick, handle);
        bodiesByHandle.remove(handle);
        bodies.remove(body);
        if (solidBodies != bodies) {
            if (!body.definition.sensor()) {
                solidBodies.remove(body);
            } else if (solidBodies.size() == bodies.size()) {
                solidBodies = bodies;
            }
        }
        if (body.definition.type() != BodyType.STATIC) {
            nonStaticBodyCount--;
        }
        if (body.respondsToContacts()) {
            contactResponseBodyCount--;
        }
        broadPhase.trimTo(bodies.size());
        if (distanceJoints.values().removeIf(joint -> joint.references(body)) || body.hasWarmStart) {
            solverCache = ContactSolver.Cache.EMPTY;
        }
        return ended;
    }

    /** Returns the number of committed simulation steps. */
    public long tick() {
        return tick;
    }

    public double stepSeconds() {
        return stepSeconds;
    }

    private void updateVelocity(Body body, double x, double y) {
        if (Double.compare(body.velocityX, x) != 0 || Double.compare(body.velocityY, y) != 0) {
            body.velocityX = x;
            body.velocityY = y;
            invalidateWarmStartsFor(body);
        }
    }

    private void invalidateWarmStartsFor(Body body) {
        if (body.hasWarmStart) {
            solverCache = ContactSolver.Cache.EMPTY;
        }
    }

    private Body getBody(BodyHandle handle) {
        Objects.requireNonNull(handle, "handle");
        Body body = bodiesByHandle.get(handle);
        if (body == null) {
            throw new IllegalArgumentException("Body handle does not refer to an active body in this world");
        }
        return body;
    }

    private Body getDynamicBody(BodyHandle handle) {
        Body body = getBody(handle);
        if (body.definition.type() != BodyType.DYNAMIC) {
            throw new IllegalArgumentException("Forces and impulses require a dynamic body");
        }
        return body;
    }

    private static void requireFinite(double x, double y, String quantity) {
        if (!Double.isFinite(x) || !Double.isFinite(y)) {
            throw new IllegalArgumentException(quantity + " must be finite");
        }
    }

    static final class Body {
        final BodyHandle handle;
        final BodyDefinition definition;
        final double inverseMass;
        final double halfWidth;
        final double halfHeight;
        private CollisionFilter collisionFilter = CollisionFilter.DEFAULT;
        double nextX;
        double nextY;
        double nextVelocityX;
        double nextVelocityY;
        boolean nextHasWarmStart;
        private double x;
        private double y;
        private double velocityX;
        private double velocityY;
        private double forceX;
        private double forceY;
        private boolean hasWarmStart;

        private Body(BodyHandle handle, BodyDefinition definition) {
            this.handle = handle;
            this.definition = definition;
            inverseMass = definition.type() == BodyType.DYNAMIC ? 1 / definition.mass() : 0;
            if (definition.shape() instanceof ColliderShape.Box box) {
                halfWidth = box.halfWidth();
                halfHeight = box.halfHeight();
            } else {
                halfWidth = ((ColliderShape.Circle) definition.shape()).radius();
                halfHeight = halfWidth;
            }
            x = definition.x();
            y = definition.y();
            velocityX = definition.velocityX();
            velocityY = definition.velocityY();
        }

        boolean respondsToContacts() {
            return inverseMass > 0 && !definition.sensor();
        }

        boolean allowsContactWith(Body other) {
            return collisionFilter.allows(other.collisionFilter);
        }

        private void stageState(double gravityX, double gravityY, double stepSeconds) {
            nextHasWarmStart = false;
            nextX = x;
            nextY = y;
            nextVelocityX = velocityX;
            nextVelocityY = velocityY;
            if (definition.type() == BodyType.DYNAMIC) {
                double accelerationX = Math.fma(forceX, inverseMass, gravityX);
                double accelerationY = Math.fma(forceY, inverseMass, gravityY);
                nextVelocityX = Math.fma(accelerationX, stepSeconds, velocityX);
                nextVelocityY = Math.fma(accelerationY, stepSeconds, velocityY);
                if (!Double.isFinite(nextVelocityX) || !Double.isFinite(nextVelocityY)) {
                    recoverVelocity(accelerationX, accelerationY, gravityX, gravityY, stepSeconds);
                }
            }
        }

        private void recoverVelocity(double accelerationX, double accelerationY,
                                     double gravityX, double gravityY, double stepSeconds) {
            // An overflowing acceleration can still produce a finite velocity over this step.
            if (!Double.isFinite(accelerationX)) {
                nextVelocityX = exactIntegratedVelocity(forceX, gravityX, stepSeconds, velocityX);
            }
            if (!Double.isFinite(accelerationY)) {
                nextVelocityY = exactIntegratedVelocity(forceY, gravityY, stepSeconds, velocityY);
            }
            checkStagedState();
        }

        private double exactIntegratedVelocity(double force, double gravity, double stepSeconds, double velocity) {
            return new BigDecimal(force).multiply(new BigDecimal(inverseMass))
                    .add(new BigDecimal(gravity)).multiply(new BigDecimal(stepSeconds))
                    .add(new BigDecimal(velocity)).doubleValue();
        }

        private void advancePosition(double stepSeconds) {
            if (definition.type() != BodyType.STATIC) {
                nextX = Math.fma(nextVelocityX, stepSeconds, x);
                nextY = Math.fma(nextVelocityY, stepSeconds, y);
            }
        }

        private void checkStagedState() {
            if (!Double.isFinite(nextX) || !Double.isFinite(nextY)
                    || !Double.isFinite(nextVelocityX) || !Double.isFinite(nextVelocityY)) {
                throw new ArithmeticException("Non-finite state during step for body " + handle.id());
            }
        }

        private void commit() {
            x = nextX;
            y = nextY;
            velocityX = nextVelocityX;
            velocityY = nextVelocityY;
            hasWarmStart = nextHasWarmStart;
            forceX = 0;
            forceY = 0;
        }

        private BodyState snapshot() {
            return new BodyState(handle, definition.type(), definition.shape(), definition.sensor(),
                    x, y, velocityX, velocityY);
        }
    }
}
