package com.xenoamess.cyan_potion.coordinate.physic.dynamics;

import com.xenoamess.cyan_potion.coordinate.physic.dynamics.PhysicsWorld2D.Body;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.BiPredicate;

/** Builds conservative candidates for one snapshot of the bodies' staged positions. */
final class BodyBroadPhase {
    private static final int MAX_SORTED_CANDIDATES = 65_536;
    private static final int SWEEP_AXIS_SAMPLES = 32;
    private static final Comparator<Bounds> SWEEP_ORDER = Comparator.comparingDouble(Bounds::minX)
            .thenComparingInt(Bounds::index);
    private static final long[] NO_CANDIDATES = new long[0];

    private BodyBroadPhase() {
    }

    /** Visits pairs in ascending handle ID order, with the input bodies also in ID order. */
    static void visitCandidates(List<Body> bodies, BiPredicate<Body, Body> eligible, BiConsumer<Body, Body> visitor) {
        if (bodies.size() < 2) {
            return;
        }
        long totalPairs = bodies.size() * (bodies.size() - 1L) / 2;
        int limit = (int) Math.min(MAX_SORTED_CANDIDATES, Math.max(bodies.size() * 8L, totalPairs / 8));
        boolean sweepY = prefersSweepY(bodies);
        List<Bounds> bounds = new ArrayList<>(bodies.size());
        for (int index = 0; index < bodies.size(); index++) {
            bounds.add(Bounds.of(bodies.get(index), index, sweepY));
        }
        bounds.sort(SWEEP_ORDER);
        long[] candidates = NO_CANDIDATES;
        int candidateCount = 0;
        for (int i = 0; i < bounds.size(); i++) {
            Bounds a = bounds.get(i);
            for (int j = i + 1; j < bounds.size(); j++) {
                Bounds b = bounds.get(j);
                if (b.minX() > a.maxX()) {
                    break;
                }
                if (a.maxY() >= b.minY() && b.maxY() >= a.minY()
                        && eligible.test(bodies.get(a.index()), bodies.get(b.index()))) {
                    if (candidateCount == limit) {
                        visitAllPairs(bodies, eligible, visitor);
                        return;
                    }
                    if (candidateCount == candidates.length) {
                        candidates = Arrays.copyOf(candidates, Math.min(limit, Math.max(8, candidates.length * 2)));
                    }
                    // The nonnegative indexes sort in body ID order.
                    int first = Math.min(a.index(), b.index());
                    int second = Math.max(a.index(), b.index());
                    candidates[candidateCount++] = ((long) first << 32) | second;
                }
            }
        }
        Arrays.sort(candidates, 0, candidateCount);
        for (int i = 0; i < candidateCount; i++) {
            long candidate = candidates[i];
            visitor.accept(bodies.get((int) (candidate >>> 32)), bodies.get((int) candidate));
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
            int index = (int) (i * lastIndex / (sampleCount - 1));
            Bounds box = Bounds.of(bodies.get(index), index, false);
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

    private record Bounds(int index, double minX, double maxX, double minY, double maxY) {
        private static Bounds of(Body body, int index, boolean transpose) {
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
            return transpose ? new Bounds(index, minY, maxY, minX, maxX) : new Bounds(index, minX, maxX, minY, maxY);
        }
    }
}
