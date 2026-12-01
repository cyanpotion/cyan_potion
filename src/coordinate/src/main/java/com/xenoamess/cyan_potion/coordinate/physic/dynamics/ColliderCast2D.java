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

import java.util.Objects;
import java.util.Optional;

/** Continuous collision queries for translating boxes and circles. */
public final class ColliderCast2D {
    private ColliderCast2D() {
    }

    /**
     * The first contact along a cast.
     *
     * @param fraction the fraction of the requested displacement completed, from 0 to 1
     * @param normalX x component of the unit normal pointing from the target toward the moving shape
     * @param normalY y component of the unit normal pointing from the target toward the moving shape
     * @param initialOverlap whether the shapes already penetrated at fraction zero
     */
    public record Hit(double fraction, double normalX, double normalY, boolean initialOverlap) {
    }

    /**
     * Finds the first impact as both shapes translate by their respective displacements.
     * Initial penetration is reported at fraction zero. Touching counts when the relative
     * path heads into the other shape, including at either endpoint. Tangential paths
     * and paths moving away from initial touch are free.
     *
     * @throws NullPointerException if a shape is null
     * @throws IllegalArgumentException if an input position or displacement is non-finite
     * @throws ArithmeticException if relative geometry exceeds the available numeric range
     */
    public static Optional<Hit> cast(ColliderShape moving, double movingX, double movingY,
                                     double movingDeltaX, double movingDeltaY,
                                     ColliderShape target, double targetX, double targetY,
                                     double targetDeltaX, double targetDeltaY) {
        Objects.requireNonNull(moving, "moving");
        Objects.requireNonNull(target, "target");
        requireFinite(movingX, movingY, "Moving position");
        requireFinite(movingDeltaX, movingDeltaY, "Moving displacement");
        requireFinite(targetX, targetY, "Target position");
        requireFinite(targetDeltaX, targetDeltaY, "Target displacement");

        double px = requireRepresentable(movingX - targetX);
        double py = requireRepresentable(movingY - targetY);
        double dx = requireRepresentable(movingDeltaX - targetDeltaX);
        double dy = requireRepresentable(movingDeltaY - targetDeltaY);
        double combinedHalfWidth = requireRepresentable(halfWidth(moving) + halfWidth(target));
        double combinedHalfHeight = requireRepresentable(halfHeight(moving) + halfHeight(target));

        if (cannotReachAxis(px, dx, combinedHalfWidth) || cannotReachAxis(py, dy, combinedHalfHeight)) {
            return Optional.empty();
        }

        CollisionGeometry.Contact initial = CollisionGeometry.between(moving, movingX, movingY,
                target, targetX, targetY);
        if (initial != null && initial.depth() > 0) {
            return Optional.of(new Hit(0, -initial.normalX(), -initial.normalY(), true));
        }
        if (dx == 0) {
            if (dy == 0) {
                return Optional.empty();
            }
            if (ColliderCastMath.requiresPreciseAxialEntry(py, dy, combinedHalfHeight)) {
                return Optional.ofNullable(ColliderCastMath.preciseAxialImpact(moving, movingY, movingX, movingDeltaY,
                        target, targetY, targetX, targetDeltaY, false));
            }
        } else if (dy == 0) {
            if (ColliderCastMath.requiresPreciseAxialEntry(px, dx, combinedHalfWidth)) {
                return Optional.ofNullable(ColliderCastMath.preciseAxialImpact(moving, movingX, movingY, movingDeltaX,
                        target, targetX, targetY, targetDeltaX, true));
            }
        } else if (ColliderCastMath.requiresPreciseObliqueEntry(px, py, dx, dy, combinedHalfWidth, combinedHalfHeight)
                || (ColliderCastMath.nearExpandedCorner(px, py, combinedHalfWidth, combinedHalfHeight)
                && ColliderCastMath.requiresPreciseStartCorner(moving, movingX, movingY, movingDeltaX, movingDeltaY,
                        target, targetX, targetY, targetDeltaX, targetDeltaY))) {
            return Optional.ofNullable(ColliderCastMath.preciseObliqueImpact(moving, movingX, movingY,
                    movingDeltaX, movingDeltaY, target, targetX, targetY, targetDeltaX, targetDeltaY));
        }

        if (moving instanceof ColliderShape.Box movingBox) {
            if (target instanceof ColliderShape.Box targetBox) {
                // A parallel ray must lie strictly inside the corresponding slab.
                if ((dx == 0 && outsideParallelSlab(px, combinedHalfWidth,
                        movingBox.halfWidth(), movingX, targetBox.halfWidth(), targetX))
                        || (dy == 0 && outsideParallelSlab(py, combinedHalfHeight,
                        movingBox.halfHeight(), movingY, targetBox.halfHeight(), targetY))) {
                    return Optional.empty();
                }
                Hit candidate = ColliderCastMath.boxCandidate(movingBox, movingX, movingY, movingDeltaX, movingDeltaY,
                        targetBox, targetX, targetY, targetDeltaX, targetDeltaY);
                if (candidate == null || candidate.fraction() < 1 - ColliderCastMath.BOX_END_TOLERANCE) {
                    return Optional.ofNullable(candidate);
                }
                // Slab fractions round independently near the end of the step.
                int xEndOrder = ColliderCastMath.compareBoxEndpoint(movingX, movingDeltaX, movingBox.halfWidth(),
                        targetX, targetDeltaX, targetBox.halfWidth(), false);
                if (xEndOrder > 0) {
                    return Optional.empty();
                }
                int yEndOrder = ColliderCastMath.compareBoxEndpoint(movingY, movingDeltaY, movingBox.halfHeight(),
                        targetY, targetDeltaY, targetBox.halfHeight(), false);
                if (yEndOrder > 0) {
                    return Optional.empty();
                }
                if (candidate.fraction() <= 1) {
                    return Optional.of(candidate);
                }
                if (xEndOrder == 0 || yEndOrder == 0) {
                    return Optional.ofNullable(ColliderCastMath.boxImpactAtEndpoint(movingBox, movingX, movingY,
                            movingDeltaX, movingDeltaY, targetBox, targetX, targetY,
                            targetDeltaX, targetDeltaY, 1, xEndOrder, yEndOrder));
                }
                return Optional.ofNullable(ColliderCastMath.exactBoxImpact(movingBox, movingX, movingY,
                        movingDeltaX, movingDeltaY, targetBox, targetX, targetY, targetDeltaX, targetDeltaY));
            }
            // Cast the target circle against the starting box in the opposite relative frame.
            double radius = ((ColliderShape.Circle) target).radius();
            Hit reversed = ColliderCastMath.roundedBox(-px, -py, -dx, -dy,
                    movingBox.halfWidth(), movingBox.halfHeight(), radius);
            return reversed == null ? Optional.empty()
                    : Optional.of(new Hit(reversed.fraction(), -reversed.normalX(), -reversed.normalY(), false));
        }
        if (target instanceof ColliderShape.Box targetBox) {
            double radius = ((ColliderShape.Circle) moving).radius();
            return Optional.ofNullable(ColliderCastMath.roundedBox(px, py, dx, dy,
                    targetBox.halfWidth(), targetBox.halfHeight(), radius));
        }
        ColliderShape.Circle movingCircle = (ColliderShape.Circle) moving;
        ColliderShape.Circle targetCircle = (ColliderShape.Circle) target;
        if (dy == 0 && Math.abs(py) == combinedHalfWidth) {
            return Optional.ofNullable(ColliderCastMath.axialCirclesAtRoundedTangent(
                    movingX, movingY, movingDeltaX, movingCircle.radius(),
                    targetX, targetY, targetDeltaX, targetCircle.radius(), true));
        }
        if (dx == 0 && Math.abs(px) == combinedHalfWidth) {
            return Optional.ofNullable(ColliderCastMath.axialCirclesAtRoundedTangent(
                    movingY, movingX, movingDeltaY, movingCircle.radius(),
                    targetY, targetX, targetDeltaY, targetCircle.radius(), false));
        }
        return Optional.ofNullable(ColliderCastMath.circlePair(
                movingX, movingY, movingDeltaX, movingDeltaY, movingCircle.radius(),
                targetX, targetY, targetDeltaX, targetDeltaY, targetCircle.radius()));
    }

    private static boolean cannotReachAxis(double offset, double movement, double extent) {
        double distance = Math.abs(offset);
        if (distance <= extent) {
            return false;
        }
        if (offset > 0 ? movement >= 0 : movement <= 0) {
            return true;
        }
        // Bound the original start, extents and travel outward to preserve contacts lost to rounding.
        double reach = Math.nextUp(Math.nextUp(extent) + Math.nextUp(Math.abs(movement)));
        return Math.nextDown(distance) > reach;
    }

    private static boolean outsideParallelSlab(double offset, double extent, double movingHalf,
                                               double movingCenter, double targetHalf, double targetCenter) {
        double distance = Math.abs(offset);
        if (distance != extent) {
            return distance > extent;
        }
        return CollisionGeometry.axisOverlap(movingHalf, movingCenter, targetHalf, targetCenter) <= 0;
    }

    private static double halfWidth(ColliderShape shape) {
        return shape instanceof ColliderShape.Box box ? box.halfWidth() : ((ColliderShape.Circle) shape).radius();
    }

    private static double halfHeight(ColliderShape shape) {
        return shape instanceof ColliderShape.Box box ? box.halfHeight() : ((ColliderShape.Circle) shape).radius();
    }

    private static void requireFinite(double x, double y, String name) {
        if (!Double.isFinite(x) || !Double.isFinite(y)) {
            throw new IllegalArgumentException(name + " must be finite");
        }
    }

    private static double requireRepresentable(double value) {
        if (!Double.isFinite(value)) {
            throw new ArithmeticException("Relative cast geometry exceeds the available numeric range");
        }
        return value;
    }
}
