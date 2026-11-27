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

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/** Computes a collision-limited translation around stationary obstacles. */
public final class ColliderSlide2D {
    private static final int MAX_IMPACTS = 8;
    private static final int MAX_ROUNDING_ATTEMPTS = 8;
    private static final Vector ZERO = new Vector(0, 0);

    private ColliderSlide2D() {
    }

    /** A fixed obstacle with an ID unique within the supplied list. */
    public record Obstacle(long id, ColliderShape shape, double x, double y) {
        public Obstacle {
            Objects.requireNonNull(shape, "shape");
            requireFinite(x, y, "Obstacle position");
        }
    }

    public enum Status {
        /** The request was fully evaluated, including displacement blocked by a contact. */
        RESOLVED,
        /** The starting shape penetrates at least one obstacle and remains at its starting position. */
        INITIAL_OVERLAP,
        /** The solver stopped at the last verified position. */
        ITERATION_LIMIT
    }

    /** A contacted obstacle and the unit normal pointing toward the moving shape. */
    public record Touch(long obstacleId, double normalX, double normalY) {
    }

    /**
     * Final position, displacement from the starting position, and applicable contacts.
     * Each obstacle appears once, in contact order and ascending ID within simultaneous contacts.
     */
    public record Motion(double x, double y, double appliedX, double appliedY, Status status,
                         List<Touch> touches) {
        public Motion {
            touches = List.copyOf(touches);
        }
    }

    /**
     * Moves a box or circle by a requested displacement, clipping remaining movement at first impact
     * and continuing along a valid tangent. Touching and moving parallel to or away from an obstacle
     * allows movement. The candidates are re-evaluated after each change in direction.
     *
     * @throws NullPointerException if a shape, the obstacle list, or an obstacle is null
     * @throws IllegalArgumentException if an input number is non-finite or obstacle IDs are repeated
     * @throws ArithmeticException if the geometry or position exceeds the available numeric range
     */
    public static Motion moveAndSlide(ColliderShape shape, double x, double y, double dx, double dy,
                                      List<Obstacle> obstacles) {
        Objects.requireNonNull(shape, "shape");
        requireFinite(x, y, "Position");
        requireFinite(dx, dy, "Displacement");
        List<Obstacle> ordered = new ArrayList<>(List.copyOf(obstacles));
        ordered.sort(Comparator.comparingLong(Obstacle::id));
        for (int i = 1; i < ordered.size(); i++) {
            if (ordered.get(i - 1).id() == ordered.get(i).id()) {
                throw new IllegalArgumentException("Duplicate obstacle ID: " + ordered.get(i).id());
            }
        }

        return moveAndSlideOrdered(shape, x, y, dx, dy, ordered);
    }

    // Internal callers validate and order the stationary obstacle snapshot when it changes.
    static Motion moveAndSlideOrdered(ColliderShape shape, double x, double y, double dx, double dy,
                                      List<Obstacle> ordered) {
        List<Impact> initial = casts(shape, x, y, 0, 0, ordered);
        if (!initial.isEmpty()) {
            return motion(x, y, x, y, Status.INITIAL_OVERLAP, recordTouches(null, initial));
        }
        if (isZero(dx, dy)) {
            return motion(x, y, x, y, Status.RESOLVED, null);
        }

        List<Impact> impacts = casts(shape, x, y, dx, dy, ordered);
        if (!impacts.isEmpty()) {
            return slideWithImpacts(shape, x, y, dx, dy, ordered, impacts);
        }

        // Verify the rounded endpoint even when the requested movement reports no impact.
        double advance = advanceSafely(shape, x, y, dx, dy, 1, ordered);
        if (Double.isNaN(advance)) {
            return motion(x, y, x, y, Status.ITERATION_LIMIT, null);
        }
        Status status = advance == 1 ? Status.RESOLVED : Status.ITERATION_LIMIT;
        return motion(x, y, Math.fma(dx, advance, x), Math.fma(dy, advance, y), status, null);
    }

    private static Motion slideWithImpacts(ColliderShape shape, double x, double y, double dx, double dy,
                                           List<Obstacle> ordered, List<Impact> impacts) {
        double positionX = x;
        double positionY = y;
        double movementX = dx;
        double movementY = dy;
        Map<Long, Touch> touches = null;
        for (int i = 0; i < MAX_IMPACTS && !isZero(movementX, movementY); i++) {
            if (i > 0) {
                impacts = casts(shape, positionX, positionY, movementX, movementY, ordered);
            }
            double fraction = earliestFraction(impacts);
            double advance = advanceSafely(shape, positionX, positionY, movementX, movementY, fraction, ordered);
            if (Double.isNaN(advance)) {
                return motion(x, y, positionX, positionY, Status.ITERATION_LIMIT, touches);
            }
            // Rebuild the verified endpoint with the same operands.
            positionX = Math.fma(movementX, advance, positionX);
            positionY = Math.fma(movementY, advance, positionY);
            if (impacts.isEmpty()) {
                Status status = advance == 1 ? Status.RESOLVED : Status.ITERATION_LIMIT;
                return motion(x, y, positionX, positionY, status, touches);
            }
            impacts.removeIf(impact -> !tied(fraction, impact.hit().fraction()));
            touches = recordTouches(touches, impacts);
            double remaining = 1 - fraction;
            movementX *= remaining;
            movementY *= remaining;
            if (!isZero(movementX, movementY)) {
                Vector sliding = slide(shape, positionX, positionY, new Vector(movementX, movementY), impacts);
                movementX = sliding.x();
                movementY = sliding.y();
            }
        }
        Status status = isZero(movementX, movementY) ? Status.RESOLVED : Status.ITERATION_LIMIT;
        return motion(x, y, positionX, positionY, status, touches);
    }

    private static List<Impact> casts(ColliderShape shape, double x, double y, double dx, double dy,
                                      List<Obstacle> obstacles) {
        List<Impact> impacts = new ArrayList<>();
        for (Obstacle obstacle : obstacles) {
            ColliderCast2D.Hit hit = cast(shape, x, y, dx, dy, obstacle);
            if (hit != null) {
                impacts.add(new Impact(obstacle, hit));
            }
        }
        return impacts;
    }

    private static double earliestFraction(List<Impact> impacts) {
        double fraction = 1;
        for (int i = 0; i < impacts.size(); i++) {
            fraction = Math.min(fraction, impacts.get(i).hit().fraction());
        }
        return fraction;
    }

    private static ColliderCast2D.Hit cast(ColliderShape shape, double x, double y, double dx, double dy,
                                           Obstacle obstacle) {
        return ColliderCast2D.cast(shape, x, y, dx, dy,
                obstacle.shape(), obstacle.x(), obstacle.y(), 0, 0).orElse(null);
    }

    private static double advanceSafely(ColliderShape shape, double x, double y, double dx, double dy,
                                        double fraction, List<Obstacle> obstacles) {
        double retreat = Math.ulp(fraction);
        for (int attempt = 0; attempt < MAX_ROUNDING_ATTEMPTS; attempt++) {
            double endX = Math.fma(dx, fraction, x);
            double endY = Math.fma(dy, fraction, y);
            if (!Double.isFinite(endX) || !Double.isFinite(endY)) {
                throw new ArithmeticException("Motion endpoint exceeds the available numeric range");
            }
            if (clearSegment(shape, x, y, endX, endY, obstacles)) {
                return fraction;
            }
            // Near fraction zero, a parameter ULP may be too small to move the rounded endpoint.
            double xRetreat = retreatForAxis(x, endX, dx);
            double yRetreat = retreatForAxis(y, endY, dy);
            retreat = Math.max(retreat, Math.max(xRetreat, yRetreat));
            fraction = Math.max(0, fraction - retreat);
            retreat *= 2;
        }
        return Double.NaN;
    }

    private static double retreatForAxis(double start, double end, double movement) {
        if (start == end) {
            return 0;
        }
        double coordinateStep = Math.abs(end - Math.nextAfter(end, start));
        return coordinateStep / Math.abs(movement);
    }

    private static boolean clearSegment(ColliderShape shape, double x, double y, double endX, double endY,
                                        List<Obstacle> obstacles) {
        double dx = endX - x;
        double dy = endY - y;
        if (!Double.isFinite(dx) || !Double.isFinite(dy)) {
            return false;
        }
        if (isZero(dx, dy)) {
            return true;
        }
        for (Obstacle obstacle : obstacles) {
            CollisionGeometry.Contact endpoint = CollisionGeometry.between(shape, endX, endY,
                    obstacle.shape(), obstacle.x(), obstacle.y());
            if (endpoint != null && endpoint.depth() > 0) {
                return false;
            }
            ColliderCast2D.Hit hit = cast(shape, x, y, dx, dy, obstacle);
            // Entry and exit can round to the same fraction near a thin obstacle.
            // Confirm that a hit at a rounded endpoint is still on the entry side.
            if (hit != null && (hit.fraction() != 1 || endpoint == null
                    || endpoint.normalX() * hit.normalX() + endpoint.normalY() * hit.normalY() >= 0)) {
                return false;
            }
        }
        return true;
    }

    private static boolean isZero(double x, double y) {
        return x == 0 && y == 0;
    }

    private static Vector slide(ColliderShape shape, double x, double y, Vector remaining, List<Impact> impacts) {
        if (clearsImpacts(shape, x, y, remaining, impacts)) {
            return remaining;
        }
        double scale = Math.max(Math.abs(remaining.x()), Math.abs(remaining.y()));
        Vector scaled = new Vector(remaining.x() / scale, remaining.y() / scale);
        List<Vector> candidates = new ArrayList<>();
        boolean hasBoxPair = false;
        for (Impact impact : impacts) {
            candidates.add(tangent(impact.hit(), scaled, scale));
            hasBoxPair |= shape instanceof ColliderShape.Box && impact.obstacle().shape() instanceof ColliderShape.Box;
        }
        if (hasBoxPair) {
            // An isolated box corner can admit either axis. Recast to tell it apart from two walls.
            candidates.add(new Vector(remaining.x(), 0));
            candidates.add(new Vector(0, remaining.y()));
        }
        Vector best = ZERO;
        double bestDistance = Math.hypot(scaled.x(), scaled.y());
        for (Vector candidate : candidates) {
            if (!Double.isFinite(candidate.x()) || !Double.isFinite(candidate.y())) {
                continue;
            }
            double distance = Math.hypot(candidate.x() / scale - scaled.x(), candidate.y() / scale - scaled.y());
            if (distance < bestDistance && clearsImpacts(shape, x, y, candidate, impacts)) {
                best = candidate;
                bestDistance = distance;
            }
        }
        return best;
    }

    private static Vector tangent(ColliderCast2D.Hit hit, Vector scaled, double scale) {
        double nx = hit.normalX();
        double ny = hit.normalY();
        double along = Math.fma(-ny, scaled.x(), nx * scaled.y());
        double x = -ny * along * scale;
        double y = nx * along * scale;
        // Correct the direction by one representable step if rounding points it into the surface.
        if (Math.fma(nx, x / scale, ny * (y / scale)) < 0) {
            if (Math.abs(nx) >= Math.abs(ny)) {
                x = Math.nextAfter(x, Math.copySign(Double.POSITIVE_INFINITY, nx));
            } else {
                y = Math.nextAfter(y, Math.copySign(Double.POSITIVE_INFINITY, ny));
            }
        }
        return new Vector(x, y);
    }

    private static boolean clearsImpacts(ColliderShape shape, double x, double y, Vector movement, List<Impact> impacts) {
        for (Impact impact : impacts) {
            ColliderCast2D.Hit hit = cast(shape, x, y, movement.x(), movement.y(), impact.obstacle());
            if (hit != null && hit.fraction() < 1) {
                return false;
            }
        }
        return true;
    }

    private static boolean tied(double first, double second) {
        return Math.abs(second - first) <= 4 * Math.max(Math.ulp(first), Math.ulp(second));
    }

    private static Map<Long, Touch> recordTouches(Map<Long, Touch> touches, List<Impact> impacts) {
        if (touches == null) {
            touches = new LinkedHashMap<>();
        }
        for (Impact impact : impacts) {
            long id = impact.obstacle().id();
            ColliderCast2D.Hit hit = impact.hit();
            touches.putIfAbsent(id, new Touch(id, hit.normalX() + 0.0, hit.normalY() + 0.0));
        }
        return touches;
    }

    private static Motion motion(double x, double y, double endX, double endY,
                                 Status status, Map<Long, Touch> touches) {
        double dx = endX - x;
        double dy = endY - y;
        if (!Double.isFinite(dx) || !Double.isFinite(dy)) {
            throw new ArithmeticException("Applied displacement exceeds the available numeric range");
        }
        List<Touch> recorded = touches == null ? List.of() : List.copyOf(touches.values());
        return new Motion(endX, endY, dx, dy, status, recorded);
    }

    private static void requireFinite(double x, double y, String name) {
        if (!Double.isFinite(x) || !Double.isFinite(y)) {
            throw new IllegalArgumentException(name + " must be finite");
        }
    }

    private record Vector(double x, double y) {
    }

    private record Impact(Obstacle obstacle, ColliderCast2D.Hit hit) {
    }
}
