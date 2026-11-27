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
        Vector start = new Vector(x, y);
        Vector position = start;
        Vector remaining = new Vector(dx, dy);
        Map<Long, Touch> touches = null;
        List<Impact> initial = casts(shape, start, ZERO, ordered);
        if (!initial.isEmpty()) {
            return motion(start, position, Status.INITIAL_OVERLAP, recordTouches(touches, initial));
        }

        for (int i = 0; i < MAX_IMPACTS && !remaining.isZero(); i++) {
            List<Impact> impacts = casts(shape, position, remaining, ordered);
            double fraction = earliestFraction(impacts);
            Advance advance = advanceSafely(shape, position, remaining, fraction, ordered);
            if (advance == null) {
                return motion(start, position, Status.ITERATION_LIMIT, touches);
            }
            position = advance.position();
            if (impacts.isEmpty()) {
                Status status = advance.fraction() == 1 ? Status.RESOLVED : Status.ITERATION_LIMIT;
                return motion(start, position, status, touches);
            }
            impacts.removeIf(impact -> !tied(fraction, impact.hit().fraction()));
            touches = recordTouches(touches, impacts);
            remaining = remaining.times(1 - fraction);
            if (!remaining.isZero()) {
                remaining = slide(shape, position, remaining, impacts);
            }
        }
        Status status = remaining.isZero() ? Status.RESOLVED : Status.ITERATION_LIMIT;
        return motion(start, position, status, touches);
    }

    private static List<Impact> casts(ColliderShape shape, Vector start, Vector movement,
                                      List<Obstacle> obstacles) {
        List<Impact> impacts = new ArrayList<>();
        for (Obstacle obstacle : obstacles) {
            ColliderCast2D.Hit hit = cast(shape, start, movement, obstacle);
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

    private static ColliderCast2D.Hit cast(ColliderShape shape, Vector start, Vector movement,
                                           Obstacle obstacle) {
        return ColliderCast2D.cast(shape, start.x(), start.y(), movement.x(), movement.y(),
                obstacle.shape(), obstacle.x(), obstacle.y(), 0, 0).orElse(null);
    }

    private static Advance advanceSafely(ColliderShape shape, Vector start, Vector movement,
                                         double fraction, List<Obstacle> obstacles) {
        double retreat = Math.ulp(fraction);
        for (int attempt = 0; attempt < MAX_ROUNDING_ATTEMPTS; attempt++) {
            Vector end = new Vector(
                    Math.fma(movement.x(), fraction, start.x()),
                    Math.fma(movement.y(), fraction, start.y()));
            if (!Double.isFinite(end.x()) || !Double.isFinite(end.y())) {
                throw new ArithmeticException("Motion endpoint exceeds the available numeric range");
            }
            if (clearSegment(shape, start, end, obstacles)) {
                return new Advance(end, fraction);
            }
            // Near fraction zero, a parameter ULP may be too small to move the rounded endpoint.
            double xRetreat = retreatForAxis(start.x(), end.x(), movement.x());
            double yRetreat = retreatForAxis(start.y(), end.y(), movement.y());
            retreat = Math.max(retreat, Math.max(xRetreat, yRetreat));
            fraction = Math.max(0, fraction - retreat);
            retreat *= 2;
        }
        return null;
    }

    private static double retreatForAxis(double start, double end, double movement) {
        if (start == end) {
            return 0;
        }
        double coordinateStep = Math.abs(end - Math.nextAfter(end, start));
        return coordinateStep / Math.abs(movement);
    }

    private static boolean clearSegment(ColliderShape shape, Vector start, Vector end,
                                        List<Obstacle> obstacles) {
        Vector actual = new Vector(end.x() - start.x(), end.y() - start.y());
        if (!Double.isFinite(actual.x()) || !Double.isFinite(actual.y())) {
            return false;
        }
        if (actual.isZero()) {
            return true;
        }
        for (Obstacle obstacle : obstacles) {
            CollisionGeometry.Contact endpoint = CollisionGeometry.between(shape, end.x(), end.y(),
                    obstacle.shape(), obstacle.x(), obstacle.y());
            if (endpoint != null && endpoint.depth() > 0) {
                return false;
            }
            ColliderCast2D.Hit hit = cast(shape, start, actual, obstacle);
            // Entry and exit can round to the same fraction near a thin obstacle.
            // Confirm that a hit at a rounded endpoint is still on the entry side.
            if (hit != null && (hit.fraction() != 1 || endpoint == null
                    || endpoint.normalX() * hit.normalX() + endpoint.normalY() * hit.normalY() >= 0)) {
                return false;
            }
        }
        return true;
    }

    private static Vector slide(ColliderShape shape, Vector position, Vector remaining, List<Impact> impacts) {
        if (clearsImpacts(shape, position, remaining, impacts)) {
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
            if (distance < bestDistance && clearsImpacts(shape, position, candidate, impacts)) {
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

    private static boolean clearsImpacts(ColliderShape shape, Vector position, Vector movement, List<Impact> impacts) {
        for (Impact impact : impacts) {
            ColliderCast2D.Hit hit = cast(shape, position, movement, impact.obstacle());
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

    private static Motion motion(Vector start, Vector end, Status status, Map<Long, Touch> touches) {
        double dx = end.x() - start.x();
        double dy = end.y() - start.y();
        if (!Double.isFinite(dx) || !Double.isFinite(dy)) {
            throw new ArithmeticException("Applied displacement exceeds the available numeric range");
        }
        List<Touch> recorded = touches == null ? List.of() : List.copyOf(touches.values());
        return new Motion(end.x(), end.y(), dx, dy, status, recorded);
    }

    private static void requireFinite(double x, double y, String name) {
        if (!Double.isFinite(x) || !Double.isFinite(y)) {
            throw new IllegalArgumentException(name + " must be finite");
        }
    }

    private record Vector(double x, double y) {
        Vector times(double factor) {
            return new Vector(x * factor, y * factor);
        }

        boolean isZero() {
            return x == 0 && y == 0;
        }
    }

    private record Impact(Obstacle obstacle, ColliderCast2D.Hit hit) {
    }

    private record Advance(Vector position, double fraction) {
    }
}
