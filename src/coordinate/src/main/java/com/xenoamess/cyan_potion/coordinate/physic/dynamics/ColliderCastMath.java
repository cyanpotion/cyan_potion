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

import com.xenoamess.cyan_potion.coordinate.physic.dynamics.ColliderCast2D.Hit;

import java.math.BigDecimal;
import java.math.MathContext;

/** Intersects a ray with the boundary of a convex volume in relative coordinates. */
final class ColliderCastMath {
    static final double BOX_END_TOLERANCE = 4 * Math.ulp(1.0);

    private ColliderCastMath() {
    }

    // A candidate just past the step is checked against the original geometry by ColliderCast2D.
    static Hit boxCandidate(ColliderShape.Box moving, double movingX, double movingY,
                            double movingDeltaX, double movingDeltaY,
                            ColliderShape.Box target, double targetX, double targetY,
                            double targetDeltaX, double targetDeltaY) {
        double px = movingX - targetX;
        double py = movingY - targetY;
        double dx = movingDeltaX - targetDeltaX;
        double dy = movingDeltaY - targetDeltaY;
        double hx = moving.halfWidth() + target.halfWidth();
        double hy = moving.halfHeight() + target.halfHeight();
        double nx = dx > 0 ? -1 : 1;
        double ny = dy > 0 ? -1 : 1;
        double enterX = dx == 0 ? Double.NEGATIVE_INFINITY : fractionTo(nx * hx, px, dx);
        double enterY = dy == 0 ? Double.NEGATIVE_INFINITY : fractionTo(ny * hy, py, dy);
        double enter = Math.max(enterX, enterY);
        if (!withinStep(enter)) {
            if (enter > 1) {
                if (enter <= 1 + BOX_END_TOLERANCE) {
                    return enterX >= enterY ? hit(enter, nx, 0) : hit(enter, 0, ny);
                }
                // A short displacement can magnify a rounded center or extent into a large time error.
                if ((axisInputsRounded(movingX, movingDeltaX, moving.halfWidth(),
                        targetX, targetDeltaX, target.halfWidth())
                        || axisInputsRounded(movingY, movingDeltaY, moving.halfHeight(),
                        targetY, targetDeltaY, target.halfHeight()))
                        && compareBoxEndpoint(movingX, movingDeltaX, moving.halfWidth(),
                        targetX, targetDeltaX, target.halfWidth(), false) <= 0
                        && compareBoxEndpoint(movingY, movingDeltaY, moving.halfHeight(),
                        targetY, targetDeltaY, target.halfHeight(), false) <= 0) {
                    return exactBoxImpact(moving, movingX, movingY, movingDeltaX, movingDeltaY,
                            target, targetX, targetY, targetDeltaX, targetDeltaY);
                }
            }
            return null;
        }

        double exitX = dx == 0 ? Double.POSITIVE_INFINITY : fractionTo(-nx * hx, px, dx);
        double exitY = dy == 0 ? Double.POSITIVE_INFINITY : fractionTo(-ny * hy, py, dy);
        double exit = Math.min(exitX, exitY);
        boolean uncertainOverlap = closeFractions(enter, exit);
        if (enter > exit && !uncertainOverlap) {
            return null;
        }
        boolean nearEntries = closeFractions(enterX, enterY);
        if ((nearEntries || uncertainOverlap) && dx != 0 && dy != 0) {
            boolean xEntryNearYExit = uncertainOverlap && closeFractions(enterX, exitY);
            boolean yEntryNearXExit = uncertainOverlap && closeFractions(enterY, exitX);
            if ((nearEntries || xEntryNearYExit || yEntryNearXExit)
                    && (axisInputsRounded(movingX, movingDeltaX, moving.halfWidth(),
                    targetX, targetDeltaX, target.halfWidth())
                    || axisInputsRounded(movingY, movingDeltaY, moving.halfHeight(),
                    targetY, targetDeltaY, target.halfHeight()))) {
                if (nearEntries) {
                    BoxEndpoint endpoint = checkBoxAtFraction(moving, movingX, movingY, movingDeltaX, movingDeltaY,
                            target, targetX, targetY, targetDeltaX, targetDeltaY, enter);
                    if (endpoint != BoxEndpoint.UNCERTAIN) {
                        return endpoint.toHit(enter, dx, dy);
                    }
                }
                return exactBoxImpact(moving, movingX, movingY, movingDeltaX, movingDeltaY,
                        target, targetX, targetY, targetDeltaX, targetDeltaY);
            }
            if ((xEntryNearYExit && compareFractions(nx * hx, px, dx, -ny * hy, py, dy) >= 0)
                    || (yEntryNearXExit && compareFractions(ny * hy, py, dy, -nx * hx, px, dx) >= 0)) {
                return null;
            }
        }
        double initialGapX = enterX == 0 && px == nx * hx
                ? -CollisionGeometry.axisOverlap(moving.halfWidth(), movingX, target.halfWidth(), targetX) : 0;
        double initialGapY = enterY == 0 && py == ny * hy
                ? -CollisionGeometry.axisOverlap(moving.halfHeight(), movingY, target.halfHeight(), targetY) : 0;
        if (initialGapX > 0 || initialGapY > 0) {
            double gapEntryX = initialGapX > 0 ? initialGapX / Math.abs(dx) : enterX;
            double gapEntryY = initialGapY > 0 ? initialGapY / Math.abs(dy) : enterY;
            return recoverInitialGapImpact(moving, movingX, movingY, movingDeltaX, movingDeltaY,
                    target, targetX, targetY, targetDeltaX, targetDeltaY, Math.max(gapEntryX, gapEntryY));
        }
        boolean xEntersLast = nearEntries
                ? compareFractions(nx * hx, px, dx, ny * hy, py, dy) >= 0 : enterX >= enterY;
        return xEntersLast ? hit(enterX, nx, 0) : hit(enterY, 0, ny);
    }

    private static Hit recoverInitialGapImpact(ColliderShape.Box moving, double movingX, double movingY,
                                               double movingDeltaX, double movingDeltaY,
                                               ColliderShape.Box target, double targetX, double targetY,
                                               double targetDeltaX, double targetDeltaY, double candidate) {
        if (candidate <= 1) {
            BoxEndpoint endpoint = checkBoxAtFraction(moving, movingX, movingY, movingDeltaX, movingDeltaY,
                    target, targetX, targetY, targetDeltaX, targetDeltaY, candidate);
            if (endpoint != BoxEndpoint.UNCERTAIN) {
                return endpoint.toHit(candidate, movingDeltaX - targetDeltaX, movingDeltaY - targetDeltaY);
            }
        } else if (compareBoxEndpoint(movingX, movingDeltaX, moving.halfWidth(),
                targetX, targetDeltaX, target.halfWidth(), false) > 0
                || compareBoxEndpoint(movingY, movingDeltaY, moving.halfHeight(),
                targetY, targetDeltaY, target.halfHeight(), false) > 0) {
            return null;
        }
        return exactBoxImpact(moving, movingX, movingY, movingDeltaX, movingDeltaY,
                target, targetX, targetY, targetDeltaX, targetDeltaY);
    }

    // When the relative inputs are exact, the rounded-fraction predicate already has all the data.
    private static boolean axisInputsRounded(double movingCenter, double movingDelta, double movingHalf,
                                             double targetCenter, double targetDelta, double targetHalf) {
        return CollisionGeometry.additionError(movingCenter, -targetCenter, movingCenter - targetCenter) != 0
                || CollisionGeometry.additionError(movingDelta, -targetDelta, movingDelta - targetDelta) != 0
                || CollisionGeometry.additionError(movingHalf, targetHalf, movingHalf + targetHalf) != 0;
    }

    private static BoxEndpoint checkBoxAtFraction(ColliderShape.Box moving, double movingX, double movingY,
                                                   double movingDeltaX, double movingDeltaY,
                                                   ColliderShape.Box target, double targetX, double targetY,
                                                   double targetDeltaX, double targetDeltaY, double fraction) {
        double movingStepX = movingDeltaX * fraction;
        double movingStepY = movingDeltaY * fraction;
        double targetStepX = targetDeltaX * fraction;
        double targetStepY = targetDeltaY * fraction;
        if (fraction == 0 || !productIsExact(movingDeltaX, fraction, movingStepX)
                || !productIsExact(movingDeltaY, fraction, movingStepY)
                || !productIsExact(targetDeltaX, fraction, targetStepX)
                || !productIsExact(targetDeltaY, fraction, targetStepY)) {
            return BoxEndpoint.UNCERTAIN;
        }
        int xEndOrder = compareBoxEndpoint(movingX, movingStepX, moving.halfWidth(),
                targetX, targetStepX, target.halfWidth(), false);
        int yEndOrder = compareBoxEndpoint(movingY, movingStepY, moving.halfHeight(),
                targetY, targetStepY, target.halfHeight(), false);
        return checkBoxEndpoint(moving, movingX, movingY, movingStepX, movingStepY,
                target, targetX, targetY, targetStepX, targetStepY, xEndOrder, yEndOrder);
    }

    private static boolean productIsExact(double displacement, double fraction, double product) {
        // Allow room for all 106 significand bits before a nonzero residual can underflow.
        return displacement == 0 || fraction == 1
                || (Math.abs(product) >= 0x1p-968 && Math.fma(displacement, fraction, -product) == 0);
    }

    static Hit boxImpactAtEndpoint(ColliderShape.Box moving, double movingX, double movingY,
                                   double movingDeltaX, double movingDeltaY,
                                   ColliderShape.Box target, double targetX, double targetY,
                                   double targetDeltaX, double targetDeltaY,
                                   double fraction, int xEndOrder, int yEndOrder) {
        return checkBoxEndpoint(moving, movingX, movingY, movingDeltaX, movingDeltaY,
                target, targetX, targetY, targetDeltaX, targetDeltaY, xEndOrder, yEndOrder)
                .toHit(fraction, movingDeltaX - targetDeltaX, movingDeltaY - targetDeltaY);
    }

    private static BoxEndpoint checkBoxEndpoint(ColliderShape.Box moving, double movingX, double movingY,
                                                 double movingDeltaX, double movingDeltaY,
                                                 ColliderShape.Box target, double targetX, double targetY,
                                                 double targetDeltaX, double targetDeltaY,
                                                 int xEndOrder, int yEndOrder) {
        if (xEndOrder > 0 || yEndOrder > 0) {
            return BoxEndpoint.UNCERTAIN;
        }
        if (xEndOrder == 0) {
            // If the other axis has already exited, it cannot overlap after this entry.
            boolean insideY = yEndOrder == 0
                    || compareBoxEndpoint(movingY, movingDeltaY, moving.halfHeight(),
                    targetY, targetDeltaY, target.halfHeight(), true) < 0;
            return insideY ? BoxEndpoint.ENTER_X : BoxEndpoint.DISJOINT;
        }
        if (yEndOrder == 0) {
            boolean insideX = compareBoxEndpoint(movingX, movingDeltaX, moving.halfWidth(),
                    targetX, targetDeltaX, target.halfWidth(), true) < 0;
            return insideX ? BoxEndpoint.ENTER_Y : BoxEndpoint.DISJOINT;
        }
        return BoxEndpoint.UNCERTAIN;
    }

    private enum BoxEndpoint {
        UNCERTAIN, DISJOINT, ENTER_X, ENTER_Y;

        Hit toHit(double fraction, double dx, double dy) {
            return switch (this) {
                case ENTER_X -> hit(fraction, dx > 0 ? -1 : 1, 0);
                case ENTER_Y -> hit(fraction, 0, dy > 0 ? -1 : 1);
                case UNCERTAIN, DISJOINT -> null;
            };
        }
    }

    static Hit exactBoxImpact(ColliderShape.Box moving, double movingX, double movingY,
                              double movingDeltaX, double movingDeltaY,
                              ColliderShape.Box target, double targetX, double targetY,
                              double targetDeltaX, double targetDeltaY) {
        ExactSlab x = exactSlab(movingX, movingDeltaX, moving.halfWidth(), targetX, targetDeltaX, target.halfWidth());
        ExactSlab y = exactSlab(movingY, movingDeltaY, moving.halfHeight(), targetY, targetDeltaY, target.halfHeight());
        boolean xEntersLast = y == null || (x != null && x.compareEntryTo(y.entryDistance(), y.speed()) >= 0);
        ExactSlab entry = xEntersLast ? x : y;
        ExactSlab other = xEntersLast ? y : x;
        if (entry.entryDistance().signum() < 0 || entry.entryDistance().compareTo(entry.speed()) > 0
                || (other != null && entry.compareEntryTo(other.exitDistance(), other.speed()) >= 0)) {
            return null;
        }

        double fraction = entry.entryDistance().divide(entry.speed(), MathContext.DECIMAL128).doubleValue();
        return xEntersLast ? hit(fraction, entry.normal(), 0) : hit(fraction, 0, entry.normal());
    }

    private static ExactSlab exactSlab(double movingCenter, double movingDelta, double movingHalf,
                                       double targetCenter, double targetDelta, double targetHalf) {
        if (movingDelta == targetDelta) {
            return null; // The parallel slab has already been checked.
        }
        BigDecimal motion = exactSum(movingDelta, -targetDelta);
        BigDecimal offset = exactSum(movingCenter, -targetCenter);
        double normal = motion.signum() > 0 ? -1 : 1;
        BigDecimal distance = normal < 0 ? offset.negate() : offset;
        BigDecimal extent = exactSum(movingHalf, targetHalf);
        return new ExactSlab(distance.subtract(extent), distance.add(extent), motion.abs(), normal);
    }

    private static BigDecimal exactSum(double a, double b) {
        double sum = a + b;
        return CollisionGeometry.additionError(a, b, sum) == 0
                ? new BigDecimal(sum) : new BigDecimal(a).add(new BigDecimal(b));
    }

    private record ExactSlab(BigDecimal entryDistance, BigDecimal exitDistance, BigDecimal speed, double normal) {
        int compareEntryTo(BigDecimal distance, BigDecimal otherSpeed) {
            return entryDistance.multiply(otherSpeed).compareTo(distance.multiply(speed));
        }
    }

    // Positive means outside the chosen face, and zero means exact contact.
    static int compareBoxEndpoint(double movingCenter, double movingDelta, double movingHalf,
                                  double targetCenter, double targetDelta, double targetHalf, boolean exitFace) {
        double movement = movingDelta - targetDelta;
        if (movement == 0) {
            return -1; // The parallel slab has already been checked.
        }
        double position = movingCenter - targetCenter;
        double outward = movement > 0 ? -1 : 1;
        double normal = exitFace ? -outward : outward;
        double positionError = CollisionGeometry.additionError(movingCenter, -targetCenter, position);
        double movementError = CollisionGeometry.additionError(movingDelta, -targetDelta, movement);
        if (positionError == 0 && movementError == 0) {
            return compareEndpointFromSums(normal, position, movement, movingHalf, targetHalf);
        }

        // Combine the residuals when they still fit exactly in one double.
        double endPosition = position + movement;
        double sumError = CollisionGeometry.additionError(position, movement, endPosition);
        double relativeError = positionError + movementError;
        double endpointError = relativeError + sumError;
        if (CollisionGeometry.additionError(positionError, movementError, relativeError) == 0
                && CollisionGeometry.additionError(relativeError, sumError, endpointError) == 0) {
            return compareEndpointFromSums(normal, endPosition, endpointError, movingHalf, targetHalf);
        }

        BigDecimal end = new BigDecimal(movingCenter).add(new BigDecimal(movingDelta))
                .subtract(new BigDecimal(targetCenter)).subtract(new BigDecimal(targetDelta));
        BigDecimal extent = new BigDecimal(movingHalf).add(new BigDecimal(targetHalf));
        return (normal < 0 ? end.negate() : end).compareTo(extent);
    }

    private static int compareEndpointFromSums(double normal, double first, double second,
                                               double movingHalf, double targetHalf) {
        double end = first + second;
        double distance = normal * end;
        double extent = movingHalf + targetHalf;
        if (distance != extent) {
            return distance < extent ? -1 : 1;
        }
        double endError = normal * CollisionGeometry.additionError(first, second, end);
        double extentError = CollisionGeometry.additionError(movingHalf, targetHalf, extent);
        return endError == extentError ? 0 : Double.compare(endError, extentError);
    }

    static Hit circle(double px, double py, double dx, double dy, double radius) {
        if (dx == 0) {
            return axialCircle(py, px, dy, radius, false);
        }
        if (dy == 0) {
            return axialCircle(px, py, dx, radius, true);
        }
        CircleRay ray = CircleRay.scaled(px, py, dx, dy, radius);
        return relativeObliqueHit(px, py, dx, dy, radius, ray);
    }

    static Hit circlePair(double movingX, double movingY, double movingDeltaX, double movingDeltaY,
                          double movingRadius, double targetX, double targetY,
                          double targetDeltaX, double targetDeltaY, double targetRadius) {
        if (movingDeltaX == targetDeltaX) {
            return axialCirclePair(movingY, movingX, movingDeltaY, movingRadius,
                    targetY, targetX, targetDeltaY, targetRadius, false);
        }
        if (movingDeltaY == targetDeltaY) {
            return axialCirclePair(movingX, movingY, movingDeltaX, movingRadius,
                    targetX, targetY, targetDeltaX, targetRadius, true);
        }
        double px = movingX - targetX;
        double py = movingY - targetY;
        double dx = movingDeltaX - targetDeltaX;
        double dy = movingDeltaY - targetDeltaY;
        double radius = movingRadius + targetRadius;
        CircleRay ray = CircleRay.scaled(px, py, dx, dy, radius);
        if (ray != null && ray.nearTangency()
                && (axisInputsRounded(movingX, movingDeltaX, movingRadius, targetX, targetDeltaX, targetRadius)
                || axisInputsRounded(movingY, movingDeltaY, movingRadius, targetY, targetDeltaY, targetRadius))) {
            return exactObliqueCirclePair(movingX, movingY, movingDeltaX, movingDeltaY, movingRadius,
                    targetX, targetY, targetDeltaX, targetDeltaY, targetRadius);
        }
        return relativeObliqueHit(px, py, dx, dy, radius, ray);
    }

    private static Hit axialCirclePair(double movingAlong, double movingAcross, double movingTravel,
                                        double movingRadius, double targetAlong, double targetAcross,
                                        double targetTravel, double targetRadius, boolean xAxis) {
        double along = movingAlong - targetAlong;
        double across = movingAcross - targetAcross;
        double motion = movingTravel - targetTravel;
        double radius = movingRadius + targetRadius;
        double absoluteAcross = Math.abs(across);
        if (motion == 0 || absoluteAcross >= radius) {
            return null;
        }
        double sine = across / radius;
        double cosine = axialChordCosine(absoluteAcross, radius, sine);
        double direction = motion > 0 ? -1 : 1;
        double fraction = fractionTo(direction * radius * cosine, along, motion);
        if ((fraction > 1 && across == 0) || nearCircleStepEnd(fraction)) {
            if (across == 0 || axisInputsRounded(movingAlong, movingTravel, movingRadius,
                    targetAlong, targetTravel, targetRadius)
                    || CollisionGeometry.additionError(movingAcross, -targetAcross, across) != 0) {
                return axialCirclePairAtStepEnd(movingAlong, movingAcross, movingTravel, movingRadius,
                        targetAlong, targetAcross, targetTravel, targetRadius, xAxis);
            }
            fraction = verifyCircleEndpoint(fraction, along, across, motion, 0, radius);
        }
        return axialHit(fraction, direction * cosine, sine, xAxis);
    }

    private static Hit relativeObliqueHit(double px, double py, double dx, double dy, double radius,
                                          CircleRay ray) {
        if (ray == null) {
            return null;
        }
        double sine;
        double cosine;
        if (ray.nearTangency()) {
            Chord chord = exactChord(px, py, dx, dy, radius);
            if (chord == null) {
                return null;
            }
            sine = chord.sine();
            cosine = chord.cosine();
        } else {
            if (Math.abs(ray.perpendicular()) >= ray.radius()) {
                return null;
            }
            sine = ray.perpendicular() / ray.radius();
            cosine = chordCosine(sine);
        }

        double distance = Math.max(0, Math.fma(-ray.radius() * cosine, ray.speed(), ray.projection()));
        double fraction = Math.scalb(distance / ray.speedSquared(), ray.exponentDifference());
        fraction = verifyCircleEndpoint(fraction, px, py, dx, dy, radius);
        if (!withinStep(fraction)) {
            return null;
        }
        double vx = ray.vx();
        double vy = ray.vy();
        return hit(fraction, -(vx * cosine + vy * sine) / ray.speed(), (vx * sine - vy * cosine) / ray.speed());
    }

    private record CircleRay(double vx, double vy, double radius, double speedSquared, double speed,
                             double projection, double perpendicular, int exponentDifference) {
        static CircleRay scaled(double px, double py, double dx, double dy, double radius) {
            // Scale position and motion independently so both retain their direction.
            int positionExponent = Math.getExponent(Math.max(radius, Math.max(Math.abs(px), Math.abs(py))));
            int motionExponent = Math.getExponent(Math.max(Math.abs(dx), Math.abs(dy)));
            double x = Math.scalb(px, -positionExponent);
            double y = Math.scalb(py, -positionExponent);
            double vx = Math.scalb(dx, -motionExponent);
            double vy = Math.scalb(dy, -motionExponent);
            double projection = differenceOfProducts(-x, vx, y, vy);
            if (projection <= 0) {
                return null;
            }
            double speedSquared = differenceOfProducts(vx, vx, -vy, vy);
            double speed = Math.sqrt(speedSquared);
            double perpendicular = differenceOfProducts(vx, y, vy, x) / speed;
            double r = Math.scalb(radius, -positionExponent);
            return new CircleRay(vx, vy, r, speedSquared, speed, projection, perpendicular,
                    positionExponent - motionExponent);
        }

        boolean nearTangency() {
            return radius < Double.MIN_NORMAL || Math.abs(Math.abs(perpendicular) - radius) <= 4 * Math.ulp(radius);
        }
    }

    private static Hit exactObliqueCirclePair(double movingX, double movingY, double movingDeltaX,
                                               double movingDeltaY, double movingRadius, double targetX,
                                               double targetY, double targetDeltaX, double targetDeltaY,
                                               double targetRadius) {
        BigDecimal px = exactSum(movingX, -targetX);
        BigDecimal py = exactSum(movingY, -targetY);
        BigDecimal dx = exactSum(movingDeltaX, -targetDeltaX);
        BigDecimal dy = exactSum(movingDeltaY, -targetDeltaY);
        BigDecimal radius = exactSum(movingRadius, targetRadius);
        ObliqueCircleEntry entry = obliqueCircleEntry(px, py, dx, dy, radius);
        return entry == null ? null : entry.toHit(dx, dy, radius);
    }

    private static ObliqueCircleEntry obliqueCircleEntry(BigDecimal px, BigDecimal py, BigDecimal dx, BigDecimal dy,
                                                        BigDecimal radius) {
        BigDecimal radiusSquared = radius.multiply(radius);
        BigDecimal speedSquared = squaredLength(dx, dy);
        BigDecimal cross = dx.multiply(py).subtract(dy.multiply(px));
        BigDecimal discriminant = radiusSquared.multiply(speedSquared).subtract(cross.multiply(cross));
        if (discriminant.signum() <= 0) {
            return null;
        }

        BigDecimal projection = px.multiply(dx).add(py.multiply(dy)).negate();
        BigDecimal startExcess = squaredLength(px, py).subtract(radiusSquared);
        if (projection.signum() <= 0 || startExcess.signum() < 0
                || (projection.compareTo(speedSquared) > 0
                && startExcess.add(speedSquared).compareTo(projection.add(projection)) > 0)) {
            return null;
        }

        return new ObliqueCircleEntry(speedSquared, cross, discriminant, projection, startExcess);
    }

    private record ObliqueCircleEntry(BigDecimal speedSquared, BigDecimal cross, BigDecimal discriminant,
                                      BigDecimal projection, BigDecimal startExcess) {
        boolean inQuadrant(BigDecimal dx, BigDecimal dy, int sx, int sy) {
            // The normal at the smaller root has the sign of the exact boundary coordinate.
            return -sx * signWithRoot(dy.multiply(cross), dx, discriminant) >= 0
                    && sy * signWithRoot(dx.multiply(cross), dy.negate(), discriminant) >= 0;
        }

        Hit toHit(BigDecimal dx, BigDecimal dy, BigDecimal radius) {
            MathContext precision = MathContext.DECIMAL128;
            BigDecimal root = discriminant.sqrt(precision);
            // Rationalize the smaller quadratic root to preserve an entry close to the start.
            double fraction = Math.min(1, startExcess.divide(projection.add(root, precision), precision).doubleValue());
            BigDecimal denominator = speedSquared.multiply(radius);
            double normalX = sumWithRoot(dy.multiply(cross), dx, root, discriminant)
                    .negate().divide(denominator, precision).doubleValue();
            double normalY = sumWithRoot(dx.multiply(cross), dy.negate(), root, discriminant)
                    .divide(denominator, precision).doubleValue();
            return hit(fraction, normalX, normalY);
        }
    }

    private static int signWithRoot(BigDecimal a, BigDecimal b, BigDecimal discriminant) {
        int signA = a.signum();
        int signB = b.signum();
        if (signA == 0) {
            return signB;
        }
        if (signB == 0 || signA == signB) {
            return signA;
        }
        return signA * a.multiply(a).compareTo(b.multiply(b).multiply(discriminant));
    }

    private static BigDecimal sumWithRoot(BigDecimal a, BigDecimal b, BigDecimal root, BigDecimal discriminant) {
        BigDecimal product = b.multiply(root);
        if (a.signum() * b.signum() < 0) {
            // Keep small normal components when the terms from the projection nearly cancel.
            return a.multiply(a).subtract(b.multiply(b).multiply(discriminant))
                    .divide(a.subtract(product), MathContext.DECIMAL128);
        }
        return a.add(product);
    }

    private record Chord(double sine, double cosine) {
    }

    private static Chord exactChord(double px, double py, double dx, double dy, double radius) {
        BigDecimal x = new BigDecimal(dx);
        BigDecimal y = new BigDecimal(dy);
        BigDecimal r = new BigDecimal(radius);
        BigDecimal cross = x.multiply(new BigDecimal(py)).subtract(y.multiply(new BigDecimal(px)));
        BigDecimal limit = squaredLength(x, y).multiply(r.multiply(r));
        BigDecimal residual = limit.subtract(cross.multiply(cross));
        if (residual.signum() <= 0) {
            return null;
        }
        MathContext precision = MathContext.DECIMAL128;
        double sine = cross.divide(limit.sqrt(precision), precision).doubleValue();
        double cosine = residual.divide(limit, precision).sqrt(precision).doubleValue();
        return new Chord(sine, cosine);
    }

    private static double verifyCircleEndpoint(double fraction, double px, double py,
                                               double dx, double dy, double radius) {
        if (nearCircleStepEnd(fraction)) {
            // A rounded entry time can lie just inside or outside the step.
            return circleEntersByEndpoint(px, py, dx, dy, radius) ? Math.min(1, fraction) : Double.NaN;
        }
        return fraction;
    }

    private static boolean nearCircleStepEnd(double fraction) {
        return Math.abs(fraction - 1) <= 4 * Math.ulp(1.0);
    }

    private static boolean circleEntersByEndpoint(double px, double py, double dx, double dy, double radius) {
        BigDecimal x = new BigDecimal(dx);
        BigDecimal y = new BigDecimal(dy);
        BigDecimal endX = new BigDecimal(px).add(x);
        BigDecimal endY = new BigDecimal(py).add(y);
        BigDecimal r = new BigDecimal(radius);
        // The ray's nearest point is already inside the time interval, or the endpoint has entered.
        return endX.multiply(x).add(endY.multiply(y)).signum() >= 0
                || squaredLength(endX, endY).compareTo(r.multiply(r)) <= 0;
    }

    private static BigDecimal squaredLength(BigDecimal x, BigDecimal y) {
        return x.multiply(x).add(y.multiply(y));
    }

    static boolean requiresPreciseAxialEntry(double offset, double movement, double extent) {
        // The gap or displacement can be small enough for input rounding to cost half the fraction's precision.
        double cancellationLimit = cancellationLimit(extent);
        return Math.abs(Math.abs(offset) - extent) <= cancellationLimit
                || Math.abs(movement) <= cancellationLimit;
    }

    static boolean requiresPreciseObliqueEntry(double px, double py, double dx, double dy,
                                                double halfWidth, double halfHeight) {
        double xLimit = cancellationLimit(halfWidth);
        double yLimit = cancellationLimit(halfHeight);
        boolean shortX = Math.abs(dx) <= xLimit;
        boolean shortY = Math.abs(dy) <= yLimit;
        // A small displacement along the entry normal can amplify the loss even when lateral travel is large.
        return (shortX && (shortY || Math.abs((dx > 0 ? -px : px) - halfWidth) <= xLimit))
                || (shortY && Math.abs((dy > 0 ? -py : py) - halfHeight) <= yLimit);
    }

    private static double cancellationLimit(double extent) {
        return Math.max(extent * 0x1p-26, Double.MIN_VALUE * 0x1p26);
    }

    static boolean nearExpandedCorner(double px, double py, double halfWidth, double halfHeight) {
        return Math.abs(Math.abs(px) - halfWidth) <= cancellationLimit(halfWidth)
                && Math.abs(Math.abs(py) - halfHeight) <= cancellationLimit(halfHeight);
    }

    static boolean requiresPreciseStartCorner(ColliderShape moving, double movingX, double movingY,
                                               double movingDeltaX, double movingDeltaY, ColliderShape target,
                                               double targetX, double targetY, double targetDeltaX, double targetDeltaY) {
        if (moving instanceof ColliderShape.Box first && target instanceof ColliderShape.Box second) {
            // The slab solver already compares close fractions exactly when its inputs retain their precision.
            return axisInputsRounded(movingX, movingDeltaX, first.halfWidth(), targetX, targetDeltaX, second.halfWidth())
                    || axisInputsRounded(movingY, movingDeltaY, first.halfHeight(), targetY, targetDeltaY, second.halfHeight());
        }
        boolean movingBox = moving instanceof ColliderShape.Box;
        if (!movingBox && !(target instanceof ColliderShape.Box)) {
            return false;
        }
        ColliderShape.Box box = (ColliderShape.Box) (movingBox ? moving : target);
        double radius = ((ColliderShape.Circle) (movingBox ? target : moving)).radius();
        double cornerTolerance = cancellationLimit(Math.max(box.halfWidth(), box.halfHeight()) + radius);
        double xTravel = Math.abs(movingDeltaX - targetDeltaX);
        double yTravel = Math.abs(movingDeltaY - targetDeltaY);
        // Around the expanded corner, rays tangent to the rounded cap are almost axis-aligned.
        // The margin includes rounding before the relative corner coordinates are formed.
        return Math.min(xTravel, yTravel) / Math.max(xTravel, yTravel) <= 8 * cornerTolerance / radius;
    }

    static Hit preciseObliqueImpact(ColliderShape moving, double movingX, double movingY,
                                    double movingDeltaX, double movingDeltaY, ColliderShape target,
                                    double targetX, double targetY, double targetDeltaX, double targetDeltaY) {
        if (moving instanceof ColliderShape.Box first && target instanceof ColliderShape.Box second) {
            return exactBoxImpact(first, movingX, movingY, movingDeltaX, movingDeltaY,
                    second, targetX, targetY, targetDeltaX, targetDeltaY);
        }
        if (moving instanceof ColliderShape.Circle first && target instanceof ColliderShape.Circle second) {
            return exactObliqueCirclePair(movingX, movingY, movingDeltaX, movingDeltaY, first.radius(),
                    targetX, targetY, targetDeltaX, targetDeltaY, second.radius());
        }
        boolean movingBox = moving instanceof ColliderShape.Box;
        ColliderShape.Box box = (ColliderShape.Box) (movingBox ? moving : target);
        double radius = ((ColliderShape.Circle) (movingBox ? target : moving)).radius();
        return exactRoundedBoxImpact(exactSum(movingX, -targetX), exactSum(movingY, -targetY),
                exactSum(movingDeltaX, -targetDeltaX), exactSum(movingDeltaY, -targetDeltaY), box, radius);
    }

    private static Hit exactRoundedBoxImpact(BigDecimal px, BigDecimal py, BigDecimal dx, BigDecimal dy,
                                              ColliderShape.Box box, double circleRadius) {
        BigDecimal hx = new BigDecimal(box.halfWidth());
        BigDecimal hy = new BigDecimal(box.halfHeight());
        BigDecimal radius = new BigDecimal(circleRadius);
        Hit face = exactOffsetFace(px, py, dx, dy, hx.add(radius), hy, true);
        if (face == null) {
            face = exactOffsetFace(py, px, dy, dx, hy.add(radius), hx, false);
        }
        // Every accepted candidate lies on the convex boundary and heads inward.
        if (face != null) {
            return face;
        }
        for (int sx = -1; sx <= 1; sx += 2) {
            BigDecimal x = sx > 0 ? px.subtract(hx) : px.add(hx);
            for (int sy = -1; sy <= 1; sy += 2) {
                BigDecimal y = sy > 0 ? py.subtract(hy) : py.add(hy);
                ObliqueCircleEntry corner = obliqueCircleEntry(x, y, dx, dy, radius);
                if (corner != null && corner.inQuadrant(dx, dy, sx, sy)) {
                    return corner.toHit(dx, dy, radius);
                }
            }
        }
        return null;
    }

    private static Hit exactOffsetFace(BigDecimal along, BigDecimal across, BigDecimal movement, BigDecimal drift,
                                       BigDecimal extent, BigDecimal halfSpan, boolean xAxis) {
        int normal = -movement.signum();
        BigDecimal gap = (normal < 0 ? along.negate() : along).subtract(extent);
        BigDecimal speed = movement.abs();
        if (gap.signum() < 0 || gap.compareTo(speed) > 0
                || across.multiply(speed).add(drift.multiply(gap)).abs().compareTo(halfSpan.multiply(speed)) > 0) {
            return null;
        }
        double fraction = gap.divide(speed, MathContext.DECIMAL128).doubleValue();
        return axialHit(fraction, normal, 0, xAxis);
    }

    static Hit preciseAxialImpact(ColliderShape moving, double movingAlong, double movingAcross,
                                  double movingTravel, ColliderShape target, double targetAlong, double targetAcross,
                                  double targetTravel, boolean xAxis) {
        if (moving instanceof ColliderShape.Box movingBox && target instanceof ColliderShape.Box targetBox) {
            if (CollisionGeometry.axisOverlap(boxHalf(movingBox, !xAxis), movingAcross,
                    boxHalf(targetBox, !xAxis), targetAcross) <= 0) {
                return null;
            }
            return axialFaceImpact(movingAlong, movingTravel, boxHalf(movingBox, xAxis),
                    targetAlong, targetTravel, boxHalf(targetBox, xAxis), xAxis);
        }
        if (moving instanceof ColliderShape.Circle first && target instanceof ColliderShape.Circle second) {
            if (movingAcross == targetAcross) {
                return axialFaceImpact(movingAlong, movingTravel, first.radius(),
                        targetAlong, targetTravel, second.radius(), xAxis);
            }
            return exactAxialCirclePair(movingAlong, movingAcross, movingTravel, first.radius(),
                    targetAlong, targetAcross, targetTravel, second.radius(), xAxis, false);
        }

        boolean movingBox = moving instanceof ColliderShape.Box;
        ColliderShape.Box box = (ColliderShape.Box) (movingBox ? moving : target);
        double radius = ((ColliderShape.Circle) (movingBox ? target : moving)).radius();
        double acrossHalf = boxHalf(box, !xAxis);
        double alongHalf = boxHalf(box, xAxis);
        double boxAcross = movingBox ? movingAcross : targetAcross;
        double circleAcross = movingBox ? targetAcross : movingAcross;
        if (CollisionGeometry.axisOverlap(acrossHalf, boxAcross, 0, circleAcross) >= 0) {
            return axialFaceImpact(movingAlong, movingTravel, movingBox ? alongHalf : radius,
                    targetAlong, targetTravel, movingBox ? radius : alongHalf, xAxis);
        }

        // Outside the flat face, solve against the leading corner in the relative frame.
        double normal = movingTravel > targetTravel ? -1 : 1;
        BigDecimal start = exactSum(movingAlong, -targetAlong);
        start = (normal < 0 ? start.negate() : start).subtract(new BigDecimal(alongHalf));
        BigDecimal across = exactSum(movingAcross, -targetAcross);
        BigDecimal offset = across.abs().subtract(new BigDecimal(acrossHalf));
        return exactAxialCircleEntry(start, across.signum() < 0 ? offset.negate() : offset, new BigDecimal(radius),
                exactSum(movingTravel, -targetTravel).abs(), normal, xAxis, false);
    }

    private static double boxHalf(ColliderShape.Box box, boolean xAxis) {
        return xAxis ? box.halfWidth() : box.halfHeight();
    }

    private static Hit axialFaceImpact(double movingAlong, double movingTravel, double movingHalf,
                                       double targetAlong, double targetTravel, double targetHalf, boolean xAxis) {
        double normal = movingTravel > targetTravel ? -1 : 1;
        double position = movingAlong - targetAlong;
        double offset = normal * position;
        double extent = movingHalf + targetHalf;
        if (offset < extent) {
            return null;
        }
        double nominalGap = offset - extent;
        double positionError = normal * CollisionGeometry.additionError(movingAlong, -targetAlong, position);
        double extentError = CollisionGeometry.additionError(movingHalf, targetHalf, extent);
        double correction = positionError - extentError;
        double gap = nominalGap + correction;
        double travel = movingTravel - targetTravel;
        double speed = Math.abs(travel);
        // Use the corrected gap directly when each intermediate difference is exact.
        if (CollisionGeometry.additionError(offset, -extent, nominalGap) == 0
                && CollisionGeometry.additionError(positionError, -extentError, correction) == 0
                && CollisionGeometry.additionError(nominalGap, correction, gap) == 0
                && CollisionGeometry.additionError(movingTravel, -targetTravel, travel) == 0) {
            return gap < 0 || gap > speed ? null : axialHit(gap / speed, normal, 0, xAxis);
        }

        BigDecimal start = exactSum(movingAlong, -targetAlong);
        BigDecimal exactGap = (normal < 0 ? start.negate() : start).subtract(exactSum(movingHalf, targetHalf));
        BigDecimal exactSpeed = exactSum(movingTravel, -targetTravel).abs();
        return exactGap.signum() < 0 || exactGap.compareTo(exactSpeed) > 0 ? null
                : axialHit(exactGap.divide(exactSpeed, MathContext.DECIMAL128).doubleValue(), normal, 0, xAxis);
    }

    static Hit axialCirclesAtRoundedTangent(double movingAlong, double movingAcross, double movingTravel,
                                            double movingRadius, double targetAlong, double targetAcross,
                                            double targetTravel, double targetRadius, boolean xAxis) {
        if (CollisionGeometry.axisOverlap(movingRadius, movingAcross, targetRadius, targetAcross) <= 0) {
            return null;
        }
        return exactAxialCirclePair(movingAlong, movingAcross, movingTravel, movingRadius,
                targetAlong, targetAcross, targetTravel, targetRadius, xAxis, true);
    }

    private static Hit axialCirclePairAtStepEnd(double movingAlong, double movingAcross, double movingTravel,
                                                double movingRadius, double targetAlong, double targetAcross,
                                                double targetTravel, double targetRadius, boolean xAxis) {
        if (movingAcross == targetAcross) {
            // The centerline entry is exactly the same plane as the corresponding slab face.
            int endOrder = compareBoxEndpoint(movingAlong, movingTravel, movingRadius,
                    targetAlong, targetTravel, targetRadius, false);
            if (endOrder > 0) {
                return null;
            }
            if (endOrder == 0) {
                double normal = movingTravel > targetTravel ? -1 : 1;
                return xAxis ? hit(1, normal, 0) : hit(1, 0, normal);
            }
        }
        return exactAxialCirclePair(movingAlong, movingAcross, movingTravel, movingRadius,
                targetAlong, targetAcross, targetTravel, targetRadius, xAxis, false);
    }

    private static Hit exactAxialCirclePair(double movingAlong, double movingAcross, double movingTravel,
                                            double movingRadius, double targetAlong, double targetAcross,
                                            double targetTravel, double targetRadius, boolean xAxis,
                                            boolean roundedTangency) {
        BigDecimal travel = exactSum(movingTravel, -targetTravel);
        double normal = travel.signum() > 0 ? -1 : 1;
        BigDecimal start = exactSum(movingAlong, -targetAlong);
        if (normal < 0) {
            start = start.negate();
        }
        BigDecimal radius = exactSum(movingRadius, targetRadius);
        BigDecimal across = exactSum(movingAcross, -targetAcross);
        return exactAxialCircleEntry(start, across, radius, travel.abs(), normal, xAxis, roundedTangency);
    }

    private static Hit exactAxialCircleEntry(BigDecimal start, BigDecimal across, BigDecimal radius,
                                             BigDecimal speed, double normal, boolean xAxis, boolean roundedTangency) {
        if (start.signum() <= 0) {
            return null;
        }
        if (across.signum() == 0) {
            BigDecimal distance = start.subtract(radius);
            return distance.signum() >= 0 && distance.compareTo(speed) <= 0
                    ? exactAxialCircleHit(distance, speed, normal, across, radius, xAxis) : null;
        }
        BigDecimal absoluteAcross = across.abs();
        BigDecimal chordSquared = radius.subtract(absoluteAcross).multiply(radius.add(absoluteAcross));
        if (chordSquared.signum() <= 0) {
            return null;
        }
        BigDecimal end = start.subtract(speed);
        if (end.signum() > 0 && (end.compareTo(radius) >= 0 || end.multiply(end).compareTo(chordSquared) > 0)) {
            return null;
        }

        MathContext precision = MathContext.DECIMAL128;
        if (roundedTangency && start.compareTo(radius) >= 0) {
            double cosineSquared = chordSquared.divide(radius.multiply(radius), precision).doubleValue();
            // The entry distance cannot suffer cancellation here because the rounded-tangent chord is short.
            if (cosineSquared >= Double.MIN_NORMAL) {
                double cosine = Math.sqrt(cosineSquared);
                double chord = cosine * radius.doubleValue();
                if (chord >= Double.MIN_NORMAL) {
                    BigDecimal distance = start.subtract(new BigDecimal(chord), precision);
                    return exactAxialCircleHit(distance, speed, normal * cosine, across, radius, xAxis);
                }
            }
        }

        BigDecimal startExcess = start.multiply(start).subtract(chordSquared);
        if (startExcess.signum() < 0) {
            return null;
        }
        BigDecimal chord = chordSquared.sqrt(precision);
        // Rationalize the entry distance before taking the rounded square root of the chord.
        BigDecimal distance = startExcess.divide(start.add(chord, precision), precision);
        return exactAxialCircleHit(distance, speed, normal * chord.divide(radius, precision).doubleValue(),
                across, radius, xAxis);
    }

    private static Hit exactAxialCircleHit(BigDecimal distance, BigDecimal speed, double normalAlong,
                                         BigDecimal across, BigDecimal radius, boolean xAxis) {
        MathContext precision = MathContext.DECIMAL128;
        double fraction = Math.min(1, distance.divide(speed, precision).doubleValue());
        double normalAcross = across.divide(radius, precision).doubleValue();
        return xAxis ? hit(fraction, normalAlong, normalAcross) : hit(fraction, normalAcross, normalAlong);
    }

    private static Hit axialCircle(double along, double across, double movement, double radius, boolean xAxis) {
        double absoluteAcross = Math.abs(across);
        if (movement == 0 || absoluteAcross >= radius) {
            return null;
        }
        double sine = across / radius;
        double cosine = axialChordCosine(absoluteAcross, radius, sine);
        double direction = movement > 0 ? -1 : 1;
        double fraction = fractionTo(direction * radius * cosine, along, movement);
        fraction = verifyCircleEndpoint(fraction, along, across, movement, 0, radius);
        return axialHit(fraction, direction * cosine, sine, xAxis);
    }

    private static double axialChordCosine(double absoluteAcross, double radius, double sine) {
        // Preserve the gap between the offset and the radius before division near tangency.
        return absoluteAcross < radius * 0.5 ? chordCosine(sine)
                : Math.sqrt(((radius - absoluteAcross) / radius) * (1 + Math.abs(sine)));
    }

    private static Hit axialHit(double fraction, double normalAlong, double normalAcross, boolean xAxis) {
        if (!withinStep(fraction)) {
            return null;
        }
        return xAxis ? hit(fraction, normalAlong, normalAcross) : hit(fraction, normalAcross, normalAlong);
    }

    private static double chordCosine(double sine) {
        double magnitude = Math.abs(sine);
        return Math.sqrt((1 - magnitude) * (1 + magnitude));
    }

    static Hit roundedBox(double px, double py, double dx, double dy, double hx, double hy, double radius) {
        double width = hx + radius;
        double height = hy + radius;
        Hit xFace = offsetFace(px, py, dx, dy, width, hy, true);
        Hit yFace = offsetFace(py, px, dy, dx, height, hx, false);
        Hit earliest = earlier(xFace, yFace);
        for (int sx = -1; sx <= 1; sx += 2) {
            for (int sy = -1; sy <= 1; sy += 2) {
                // An overflowing offset cannot reach this corner's outer quarter in one step.
                double cornerX = px - sx * hx;
                double cornerY = py - sy * hy;
                if (!Double.isFinite(cornerX) || !Double.isFinite(cornerY)) {
                    continue;
                }
                Hit corner = circle(cornerX, cornerY, dx, dy, radius);
                if (corner != null && sx * corner.normalX() >= 0 && sy * corner.normalY() >= 0) {
                    earliest = earlier(earliest, corner);
                }
            }
        }
        return earliest;
    }

    private static Hit offsetFace(double along, double across, double movement, double drift,
                                  double extent, double halfSpan, boolean xAxis) {
        if (movement == 0) {
            return null;
        }
        double normal = movement > 0 ? -1 : 1;
        double boundary = normal * extent;
        double fraction = fractionTo(boundary, along, movement);
        if (!withinStep(fraction) || (fraction == 1 && !reachesBoundary(boundary, along, movement))
                || Math.abs(Math.fma(fraction, drift, across)) > halfSpan) {
            return null;
        }
        return xAxis ? hit(fraction, normal, 0) : hit(fraction, 0, normal);
    }

    private static Hit earlier(Hit first, Hit second) {
        return first == null || (second != null && second.fraction() < first.fraction()) ? second : first;
    }

    private static double fractionTo(double boundary, double position, double movement) {
        double distance = boundary - position;
        // A delta can overflow even when the quotient is in range.
        double fraction = Double.isFinite(distance) ? distance / movement
                : (boundary * 0.5 - position * 0.5) / (movement * 0.5);
        // A boundary reached before the step must remain outside [0, 1] after underflow.
        if (fraction == 0 && distance != 0 && Math.copySign(1.0, fraction) < 0) {
            return -Double.MIN_VALUE;
        }
        return fraction;
    }

    private static boolean reachesBoundary(double boundary, double position, double movement) {
        // The boundary subtraction can round to the full displacement.
        // Compare the endpoint directly and preserve its rounding error on equality.
        double end = position + movement;
        double gap = end == boundary ? CollisionGeometry.additionError(position, movement, end) : end - boundary;
        return movement > 0 ? gap >= 0 : gap <= 0;
    }

    private static int compareFractions(double edgeA, double positionA, double movementA,
                                        double edgeB, double positionB, double movementB) {
        BigDecimal distanceA = new BigDecimal(edgeA).subtract(new BigDecimal(positionA));
        BigDecimal distanceB = new BigDecimal(edgeB).subtract(new BigDecimal(positionB));
        int order = distanceA.multiply(new BigDecimal(movementB))
                .compareTo(distanceB.multiply(new BigDecimal(movementA)));
        return (movementA < 0) == (movementB < 0) ? order : -order;
    }

    private static boolean closeFractions(double a, double b) {
        return Double.isFinite(a) && Double.isFinite(b)
                && Math.abs(a - b) <= 4 * Math.max(Math.ulp(a), Math.ulp(b));
    }

    static double differenceOfProducts(double a, double b, double c, double d) {
        double product = c * d;
        return Math.fma(a, b, -product) + Math.fma(-c, d, product);
    }

    private static boolean withinStep(double fraction) {
        return fraction >= 0 && fraction <= 1;
    }

    private static Hit hit(double fraction, double nx, double ny) {
        return new Hit(fraction + 0.0, nx + 0.0, ny + 0.0, false);
    }
}
