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
import java.math.MathContext;

final class CollisionGeometry {
    private CollisionGeometry() {
    }

    /** Unit normal from A to B and a non-negative penetration depth. */
    record Contact(double normalX, double normalY, double depth) {
    }

    /** Returns the contact for two shapes at finite positions, or null if separated. */
    static Contact between(ColliderShape a, double ax, double ay, ColliderShape b, double bx, double by) {
        return requireFiniteDepth(detect(a, ax, ay, b, bx, by));
    }

    /** Returns the contact against a circle whose radius has already been validated. */
    static Contact againstCircle(ColliderShape a, double ax, double ay, double bx, double by, double radius) {
        return requireFiniteDepth(detectCircle(a, ax, ay, bx, by, radius));
    }

    private static Contact requireFiniteDepth(Contact contact) {
        if (contact != null && !Double.isFinite(contact.depth())) {
            throw new ArithmeticException("Collision penetration exceeds the available numeric range");
        }
        return contact;
    }

    /** Tests overlap without requiring the penetration depth to fit in a double. */
    static boolean intersects(ColliderShape a, double ax, double ay, ColliderShape b, double bx, double by) {
        if (a instanceof ColliderShape.Box boxA) {
            if (b instanceof ColliderShape.Box boxB) {
                return overlapsOnAxis(boxA.halfWidth(), ax, boxB.halfWidth(), bx)
                        & overlapsOnAxis(boxA.halfHeight(), ay, boxB.halfHeight(), by);
            }
            return boxIntersectsCircle(boxA, ax, ay, bx, by, ((ColliderShape.Circle) b).radius());
        }
        double radiusA = ((ColliderShape.Circle) a).radius();
        if (b instanceof ColliderShape.Box boxB) {
            return boxIntersectsCircle(boxB, bx, by, ax, ay, radiusA);
        }
        double radiusB = ((ColliderShape.Circle) b).radius();
        double halfRadiusSum = (radiusA + radiusB) * 0.5;
        // The inner square lies strictly inside the combined circle.
        if (Math.abs(bx - ax) < halfRadiusSum && Math.abs(by - ay) < halfRadiusSum
                && Double.isFinite(halfRadiusSum)) {
            return true;
        }
        return circles(radiusA, ax, ay, radiusB, bx, by) != null;
    }

    private static boolean boxIntersectsCircle(ColliderShape.Box box, double bx, double by,
                                               double cx, double cy, double radius) {
        // Strict ordering of rounded values proves that the center lies in the corresponding strip.
        if (Math.abs(cx - bx) < box.halfWidth()) {
            return overlapsOnAxis(box.halfHeight(), by, radius, cy);
        }
        if (Math.abs(cy - by) < box.halfHeight()) {
            return overlapsOnAxis(box.halfWidth(), bx, radius, cx);
        }
        return boxAndCircle(box, bx, by, cx, cy, radius) != null;
    }

    private static Contact detect(ColliderShape a, double ax, double ay, ColliderShape b, double bx, double by) {
        if (b instanceof ColliderShape.Circle circleB) {
            return detectCircle(a, ax, ay, bx, by, circleB.radius());
        }
        ColliderShape.Box boxB = (ColliderShape.Box) b;
        if (a instanceof ColliderShape.Box boxA) {
            return boxes(boxA, ax, ay, boxB, bx, by);
        }
        Contact contact = boxAndCircle(boxB, bx, by, ax, ay, ((ColliderShape.Circle) a).radius());
        return contact == null ? null : new Contact(
                0.0 - contact.normalX(), 0.0 - contact.normalY(), contact.depth());
    }

    private static Contact detectCircle(ColliderShape a, double ax, double ay, double bx, double by, double radius) {
        if (a instanceof ColliderShape.Box box) {
            return boxAndCircle(box, ax, ay, bx, by, radius);
        }
        return circles(((ColliderShape.Circle) a).radius(), ax, ay, radius, bx, by);
    }

    private static Contact boxes(ColliderShape.Box a, double ax, double ay,
                                 ColliderShape.Box b, double bx, double by) {
        double xDepth = axisOverlap(a.halfWidth(), ax, b.halfWidth(), bx);
        double yDepth = axisOverlap(a.halfHeight(), ay, b.halfHeight(), by);
        if (xDepth < 0 || yDepth < 0) {
            return null;
        }
        return axisContact(xDepth, yDepth, ax, ay, bx, by, 0);
    }

    private static Contact circles(double radiusA, double ax, double ay, double radiusB, double bx, double by) {
        double x = bx - ax;
        double y = by - ay;
        double radius = radiusA + radiusB;
        if (x == 0 && y == 0) {
            return new Contact(1, 0, radius);
        }
        if (y == 0) {
            return alongAxis(axisOverlap(radiusA, ax, radiusB, bx), x, true);
        }
        if (x == 0) {
            return alongAxis(axisOverlap(radiusA, ay, radiusB, by), y, false);
        }
        // Strict ordering of the rounded values proves separation on that axis.
        if ((Math.abs(x) > radius || Math.abs(y) > radius) && Double.isFinite(x) && Double.isFinite(y)) {
            return null;
        }
        double distance = Math.hypot(x, y);
        if (hasReliableDepth(radius, distance, distance)) {
            return radialContact(x, y, radius - distance);
        }
        return exactRadialContact(exactDelta(ax, bx), exactDelta(ay, by),
                new BigDecimal(radiusA).add(new BigDecimal(radiusB)));
    }

    private static Contact boxAndCircle(ColliderShape.Box box, double bx, double by,
                                        double cx, double cy, double radius) {
        double dx = cx - bx;
        double dy = cy - by;
        // A strict gap between rounded bounds also proves a gap before rounding.
        if (Math.abs(dx) > box.halfWidth() + radius || Math.abs(dy) > box.halfHeight() + radius) {
            return null;
        }
        double xInset = axisOverlap(box.halfWidth(), bx, 0, cx);
        double yInset = axisOverlap(box.halfHeight(), by, 0, cy);
        if (xInset >= 0 && yInset >= 0) {
            return axisContact(xInset, yInset, bx, by, cx, cy, radius);
        }
        if (yInset >= 0) {
            return alongAxis(axisOverlap(box.halfWidth(), bx, radius, cx), dx, true);
        }
        if (xInset >= 0) {
            return alongAxis(axisOverlap(box.halfHeight(), by, radius, cy), dy, false);
        }
        double x = Math.copySign(-xInset, dx);
        double y = Math.copySign(-yInset, dy);
        double distance = Math.hypot(x, y);
        double coordinateScale = Math.max(Math.abs(dx), Math.abs(dy));
        if (hasReliableDepth(radius, distance, coordinateScale)) {
            return radialContact(x, y, radius - distance);
        }
        return exactRadialContact(exactOutsideOffset(box.halfWidth(), bx, cx),
                exactOutsideOffset(box.halfHeight(), by, cy), new BigDecimal(radius));
    }

    private static boolean hasReliableDepth(double radius, double distance, double coordinateScale) {
        // Include the rounding scale of center differences before offsets from a large box corner are subtracted.
        double scale = Math.max(coordinateScale, Math.max(radius, distance));
        return distance >= Double.MIN_NORMAL && Math.abs(radius - distance) > 4 * Math.ulp(scale);
    }

    private static Contact alongAxis(double depth, double delta, boolean horizontal) {
        if (depth < 0) {
            return null;
        }
        double direction = Math.copySign(1, delta);
        return horizontal ? new Contact(direction, 0, depth) : new Contact(0, direction, depth);
    }

    private static Contact axisContact(double xDepth, double yDepth, double ax, double ay,
                                       double bx, double by, double extraDepth) {
        // Prefer X on ties. At coincident centers choose the positive direction.
        if (xDepth <= yDepth) {
            return new Contact(bx < ax ? -1 : 1, 0, xDepth + extraDepth);
        }
        return new Contact(0, by < ay ? -1 : 1, yDepth + extraDepth);
    }

    private static Contact radialContact(double x, double y, double depth) {
        if (depth < 0) {
            return null;
        }
        // Scaling before normalizing also keeps a subnormal displacement directional.
        double scale = Math.max(Math.abs(x), Math.abs(y));
        double scaledX = x / scale;
        double scaledY = y / scale;
        double length = Math.hypot(scaledX, scaledY);
        return new Contact(scaledX / length, scaledY / length, depth);
    }

    private static boolean overlapsOnAxis(double halfA, double a, double halfB, double b) {
        double extent = halfA + halfB;
        double distance = Math.abs(b - a);
        if (distance < extent) {
            return true;
        }
        if (distance > extent && Double.isFinite(distance)) {
            return false;
        }
        return !(axisOverlap(halfA, a, halfB, b) < 0);
    }

    static double axisOverlap(double halfA, double a, double halfB, double b) {
        double extent = halfA + halfB;
        double delta = b - a;
        double overlap = extent - Math.abs(delta);
        if (Double.isFinite(overlap) && overlap != 0) {
            return overlap;
        }
        if (overlap == 0) {
            // Recover the sign of a narrow gap or overlap lost when both operands rounded.
            double deltaError = additionError(b, -a, delta);
            return additionError(halfA, halfB, extent) - (delta < 0 ? -deltaError : deltaError);
        }
        // The distances or extents can overflow even when their difference is finite.
        return new BigDecimal(halfA).add(new BigDecimal(halfB)).subtract(exactDelta(a, b).abs()).doubleValue();
    }

    static double additionError(double a, double b, double sum) {
        double roundedB = sum - a;
        return (a - (sum - roundedB)) + (b - roundedB);
    }

    private static BigDecimal exactDelta(double a, double b) {
        return new BigDecimal(b).subtract(new BigDecimal(a));
    }

    private static BigDecimal exactOutsideOffset(double halfExtent, double boxCenter, double circleCenter) {
        BigDecimal delta = exactDelta(boxCenter, circleCenter);
        BigDecimal outside = delta.abs().subtract(new BigDecimal(halfExtent)).max(BigDecimal.ZERO);
        return delta.signum() < 0 ? outside.negate() : outside;
    }

    private static Contact exactRadialContact(BigDecimal x, BigDecimal y, BigDecimal radius) {
        BigDecimal distanceSquared = x.multiply(x).add(y.multiply(y));
        BigDecimal difference = radius.multiply(radius).subtract(distanceSquared);
        if (difference.signum() < 0) {
            return null;
        }
        MathContext precision = MathContext.DECIMAL128;
        BigDecimal distance = distanceSquared.sqrt(precision);
        double depth = difference.divide(radius.add(distance), precision).doubleValue();
        BigDecimal scale = x.abs().max(y.abs());
        return radialContact(x.divide(scale, precision).doubleValue(),
                y.divide(scale, precision).doubleValue(), depth);
    }
}
