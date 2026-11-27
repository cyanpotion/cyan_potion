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
    private static final Comparator<Bounds> SWEEP_ORDER = Comparator.comparingDouble(Bounds::minX)
            .thenComparingLong(bounds -> bounds.body().handle.id());
    private static final Comparator<Pair> SOLVER_ORDER = Comparator.comparingLong((Pair pair) -> pair.first().handle.id())
            .thenComparingLong(pair -> pair.second().handle.id());

    private BodyBroadPhase() {
    }

    static void visitCandidates(List<Body> bodies, BiPredicate<Body, Body> eligible, BiConsumer<Body, Body> visitor) {
        if (bodies.size() < 2) {
            return;
        }
        long totalPairs = bodies.size() * (bodies.size() - 1L) / 2;
        long limit = Math.min(MAX_SORTED_CANDIDATES, Math.max(bodies.size() * 8L, totalPairs / 8));
        List<Bounds> bounds = new ArrayList<>(bodies.size());
        for (Body body : bodies) {
            bounds.add(Bounds.of(body));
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
        private static Bounds of(Body body) {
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
            return new Bounds(body, Math.nextDown(body.nextX - halfWidth), Math.nextUp(body.nextX + halfWidth),
                    Math.nextDown(body.nextY - halfHeight), Math.nextUp(body.nextY + halfHeight));
        }
    }
}
