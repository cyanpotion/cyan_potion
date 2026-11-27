package com.xenoamess.cyan_potion.coordinate.physic.dynamics;

import com.xenoamess.cyan_potion.coordinate.physic.dynamics.PhysicsWorld2D.Body;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.BiPredicate;

/** Builds conservative candidates for one snapshot of the bodies' staged positions. */
final class BodyBroadPhase {
    private static final int MAX_SORTED_CANDIDATES = 65_536;
    private static final int SWEEP_AXIS_SAMPLES = 32;
    private static final Comparator<Bounds> SWEEP_ORDER = Comparator.comparingDouble(Bounds::minX)
            .thenComparingLong(bounds -> bounds.body().handle.id());
    private static final Comparator<Pair> SOLVER_ORDER = Comparator.comparingLong((Pair pair) -> pair.first().handle.id())
            .thenComparingLong(pair -> pair.second().handle.id());

    private BodyBroadPhase() {
    }

    /** Visits pairs in ascending handle ID order, with the input bodies also in ID order. */
    static void visitCandidates(List<Body> bodies, BiPredicate<Body, Body> eligible, BiConsumer<Body, Body> visitor) {
        if (bodies.size() < 2) {
            return;
        }
        long totalPairs = bodies.size() * (bodies.size() - 1L) / 2;
        long limit = Math.min(MAX_SORTED_CANDIDATES, Math.max(bodies.size() * 8L, totalPairs / 8));
        boolean sweepY = prefersSweepY(bodies);
        List<Bounds> bounds = new ArrayList<>(bodies.size());
        for (Body body : bodies) {
            bounds.add(Bounds.of(body, sweepY));
        }
        bounds.sort(SWEEP_ORDER);
        List<Pair> candidates = new ArrayList<>();
        for (int i = 0; i < bounds.size(); i++) {
            Bounds a = bounds.get(i);
            for (int j = i + 1; j < bounds.size(); j++) {
                Bounds b = bounds.get(j);
                if (b.minX() > a.maxX()) {
                    break;
                }
                if (a.maxY() >= b.minY() && b.maxY() >= a.minY() && eligible.test(a.body(), b.body())) {
                    if (candidates.size() == limit) {
                        visitAllPairs(bodies, eligible, visitor);
                        return;
                    }
                    candidates.add(Pair.inIdOrder(a.body(), b.body()));
                }
            }
        }
        candidates.sort(SOLVER_ORDER);
        for (Pair candidate : candidates) {
            visitor.accept(candidate.first(), candidate.second());
        }
    }

    private static boolean prefersSweepY(List<Body> bodies) {
        // Sample the insertion order evenly, including both ends, to bound the extra work in sparse scenes.
        int sampleCount = Math.min(bodies.size(), SWEEP_AXIS_SAMPLES);
        long lastIndex = bodies.size() - 1L;
        double minX = Double.POSITIVE_INFINITY;
        double maxX = Double.NEGATIVE_INFINITY;
        double minY = Double.POSITIVE_INFINITY;
        double maxY = Double.NEGATIVE_INFINITY;
        double occupiedX = 0;
        double occupiedY = 0;
        for (int i = 0; i < sampleCount; i++) {
            Body body = bodies.get((int) (i * lastIndex / (sampleCount - 1)));
            Bounds box = Bounds.of(body, false);
            minX = Math.min(minX, box.minX());
            maxX = Math.max(maxX, box.maxX());
            minY = Math.min(minY, box.minY());
            maxY = Math.max(maxY, box.maxY());
            occupiedX += halfSpan(box.minX(), box.maxX());
            occupiedY += halfSpan(box.minY(), box.maxY());
        }
        return projectionSpread(minY, maxY, occupiedY) > projectionSpread(minX, maxX, occupiedX);
    }

    private static double halfSpan(double min, double max) {
        return max * 0.5 - min * 0.5;
    }

    private static double projectionSpread(double min, double max, double occupied) {
        double spread = halfSpan(min, max) / occupied;
        // Outward rounding may yield infinite projections. Only the heuristic uses this score.
        return Double.isNaN(spread) ? 0 : spread;
    }

    private static void visitAllPairs(List<Body> bodies, BiPredicate<Body, Body> eligible, BiConsumer<Body, Body> visitor) {
        for (int i = 0; i < bodies.size(); i++) {
            Body first = bodies.get(i);
            for (int j = i + 1; j < bodies.size(); j++) {
                Body second = bodies.get(j);
                if (eligible.test(first, second)) {
                    visitor.accept(first, second);
                }
            }
        }
    }

    private record Pair(Body first, Body second) {
        private static Pair inIdOrder(Body a, Body b) {
            return a.handle.id() < b.handle.id() ? new Pair(a, b) : new Pair(b, a);
        }
    }

    private record Bounds(Body body, double minX, double maxX, double minY, double maxY) {
        private static Bounds of(Body body, boolean transpose) {
            ColliderShape shape = body.definition.shape();
            double halfWidth;
            double halfHeight;
            if (shape instanceof ColliderShape.Box box) {
                halfWidth = box.halfWidth();
                halfHeight = box.halfHeight();
            } else {
                halfWidth = ((ColliderShape.Circle) shape).radius();
                halfHeight = halfWidth;
            }
            double minX = Math.nextDown(body.nextX - halfWidth);
            double maxX = Math.nextUp(body.nextX + halfWidth);
            double minY = Math.nextDown(body.nextY - halfHeight);
            double maxY = Math.nextUp(body.nextY + halfHeight);
            // Put the chosen sweep axis first so the pair scan uses a single set of comparisons.
            return transpose ? new Bounds(body, minY, maxY, minX, maxX) : new Bounds(body, minX, maxX, minY, maxY);
        }
    }
}
