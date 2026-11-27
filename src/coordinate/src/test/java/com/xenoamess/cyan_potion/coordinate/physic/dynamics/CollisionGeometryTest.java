package com.xenoamess.cyan_potion.coordinate.physic.dynamics;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CollisionGeometryTest {
    @Test
    void boxesUseTheLeastPenetratingAxisAndIncludeTouching() {
        var box = new ColliderShape.Box(2, 3);

        assertContact(1, 0, 0, CollisionGeometry.between(box, 0, 0, box, 4, 6));
        assertContact(0, -1, 1, CollisionGeometry.between(box, 0, 0, box, 1, -5));
        assertContact(1, 0, 4, CollisionGeometry.between(box, 0, 0, box, 0, 0));
        assertNull(CollisionGeometry.between(box, 0, 0, box, 4.01, 0));
    }

    @Test
    void boxIntersectionPreservesTouchingAndNarrowGapsAtDifferentScales() {
        var broad = new ColliderShape.Box(0x1p53, 0.25);
        var narrow = new ColliderShape.Box(0.25, 0.25);
        assertTrue(CollisionGeometry.intersects(broad, 0, -0.0, narrow, 0x1p53, 0.5));
        assertFalse(CollisionGeometry.intersects(broad, -1, 0, narrow, 0x1p53, 0));
        assertFalse(CollisionGeometry.intersects(broad, 0, 0, narrow, 0x1p53, Math.nextUp(0.5)));

        double tiny = Double.MIN_VALUE;
        var subnormal = new ColliderShape.Box(tiny, tiny);
        assertTrue(CollisionGeometry.intersects(subnormal, 0, 0, subnormal, 2 * tiny, -2 * tiny));
        assertFalse(CollisionGeometry.intersects(subnormal, 0, 0, subnormal, 2 * tiny, -3 * tiny));

        double max = Double.MAX_VALUE;
        var huge = new ColliderShape.Box(max, max);
        assertTrue(CollisionGeometry.intersects(huge, -max, 0, huge, max, 0));
        assertTrue(CollisionGeometry.intersects(huge, 0, 0, huge, 0, 0));
        assertThrows(ArithmeticException.class, () -> CollisionGeometry.between(huge, 0, 0, huge, 0, 0));
    }

    @Test
    void circlesHaveRadialAndStableCoincidentNormals() {
        var circle = new ColliderShape.Circle(3);

        assertContact(0.6, 0.8, 1, CollisionGeometry.between(circle, 0, 0, circle, 3, 4));
        assertContact(-0.6, -0.8, 1, CollisionGeometry.between(circle, 3, 4, circle, 0, 0));
        assertContact(1, 0, 6, CollisionGeometry.between(circle, 0, 0, circle, 0, 0));
        assertContact(1, 0, 0, CollisionGeometry.between(circle, 0, 0, circle, 6, 0));
        assertNull(CollisionGeometry.between(circle, 0, 0, circle, 6, 6));
    }

    @Test
    void mixedContactsUseTheNearestPointOrEscapeFaceInBothOrders() {
        var box = new ColliderShape.Box(2, 2);
        var circle = new ColliderShape.Circle(6);

        assertContact(0.6, 0.8, 1, CollisionGeometry.between(box, 0, 0, circle, 5, 6));
        assertContact(-0.6, -0.8, 1, CollisionGeometry.between(circle, 5, 6, box, 0, 0));
        assertContact(0.6, 0.8, 0,
                CollisionGeometry.between(box, 0, 0, new ColliderShape.Circle(5), 5, 6));
        assertNull(CollisionGeometry.between(box, 0, 0, new ColliderShape.Circle(4), 5, 6));
        assertContact(0, -1, 7, CollisionGeometry.between(box, 0, 0, circle, 0, -1));
        assertContact(1, 0, 8, CollisionGeometry.between(box, 0, 0, circle, 0, 0));
    }

    @Test
    void mixedFaceIntersectionKeepsItsBoundaryAtExtremeScales() {
        var box = new ColliderShape.Box(1, 1);
        var narrow = new ColliderShape.Circle(0x1p-56);
        assertTrue(CollisionGeometry.intersects(box, 0, 0, narrow, 0, 1));
        assertFalse(CollisionGeometry.intersects(narrow, 0, 1, box, 0, -0x1p-55));

        double tiny = Double.MIN_VALUE;
        var smallBox = new ColliderShape.Box(tiny, tiny);
        var smallCircle = new ColliderShape.Circle(tiny);
        assertTrue(CollisionGeometry.intersects(smallCircle, 2 * tiny, 0, smallBox, 0, 0));
        assertFalse(CollisionGeometry.intersects(smallBox, 0, 0, smallCircle, 3 * tiny, 0));

        double max = Double.MAX_VALUE;
        var hugeBox = new ColliderShape.Box(max, max);
        var hugeCircle = new ColliderShape.Circle(max);
        assertTrue(CollisionGeometry.intersects(hugeBox, -max, 0, hugeCircle, max, 0));
        assertTrue(CollisionGeometry.intersects(hugeCircle, 0, 0, hugeBox, 0, 0));
        assertThrows(ArithmeticException.class, () -> CollisionGeometry.between(hugeCircle, 0, 0, hugeBox, 0, 0));
    }

    @Test
    void hugeDistancesAndExtentsCanHaveFinitePenetration() {
        double max = Double.MAX_VALUE;
        var box = new ColliderShape.Box(max, 2);
        var halfMaxCircle = new ColliderShape.Circle(max / 2);
        var maxCircle = new ColliderShape.Circle(max);

        assertContact(1, 0, 0, CollisionGeometry.between(box, -max, 0, box, max, 0));
        assertContact(0, 1, 4, CollisionGeometry.between(box, -max, 0, box, max / 2, 0));
        assertContact(1, 0, 0, CollisionGeometry.between(maxCircle, -max, 0, maxCircle, max, 0));
        assertContact(1, 0, max / 2,
                CollisionGeometry.between(maxCircle, -max, 0, maxCircle, max / 2, 0));
        assertNull(CollisionGeometry.between(maxCircle, -max, 0, halfMaxCircle, max, 0));
        assertContact(1, 0, 0, CollisionGeometry.between(box, -max, 0, halfMaxCircle, max / 2, 0));
        var broadBox = new ColliderShape.Box(0x1p53, 1);
        var narrowBox = new ColliderShape.Box(0.25, 1);
        assertNull(CollisionGeometry.between(broadBox, -1, 0, narrowBox, 0x1p53, 0));
        assertContact(1, 0, 0.25, CollisionGeometry.between(broadBox, 0, 0, narrowBox, 0x1p53, 0));

        assertTrue(CollisionGeometry.intersects(maxCircle, 0, 0, maxCircle, 0, 0));
        assertThrows(ArithmeticException.class,
                () -> CollisionGeometry.between(maxCircle, 0, 0, maxCircle, 0, 0));
        var hugeBox = new ColliderShape.Box(max, max);
        assertThrows(ArithmeticException.class,
                () -> CollisionGeometry.between(hugeBox, 0, 0, hugeBox, 0, 0));
    }

    @Test
    void checksTheCircleOverlapBoundAtVerySmallAndLargeScales() {
        double tiny = Double.MIN_VALUE;
        var small = new ColliderShape.Circle(2 * tiny);
        assertTrue(CollisionGeometry.intersects(small, 0, 0, small, tiny, -tiny));

        double max = Double.MAX_VALUE;
        double half = max * 0.5;
        var large = new ColliderShape.Circle(max * 0.625);
        assertFalse(CollisionGeometry.intersects(large, -half, -half, large, half, half));
        assertTrue(CollisionGeometry.intersects(large, -half, 0, large, half, 0));
    }

    @Test
    void separatesCirclesWithADiagonalGapHiddenByRoundedDistance() {
        var circle = new ColliderShape.Circle(1);
        double offset = 0x1p-40;
        assertNull(CollisionGeometry.between(circle, 0, 0, circle, 2, offset));
        assertNull(CollisionGeometry.between(circle, 2, offset, circle, 0, 0));
        assertContact(1, 0, Math.ulp(1.0),
                CollisionGeometry.between(circle, 0, 0, new ColliderShape.Circle(Math.nextUp(1.0)), 2, 0));
    }

    @Test
    void keepsDiagonalCircleOverlapWhenAnAxisGapRoundsToTheRadiusSum() {
        var first = new ColliderShape.Circle(0.125);
        var second = new ColliderShape.Circle(Math.nextUp(0.375));
        assertEquals(0.5, first.radius() + second.radius());

        var contact = CollisionGeometry.between(first, 0, 0, second, 0.5, 0x1p-30);

        assertNotNull(contact);
        assertTrue(contact.depth() > 0);
        assertTrue(contact.normalY() > 0);
    }

    @Test
    void distinguishesRoundedBoxCornersFromActualCircleContact() {
        var box = new ColliderShape.Box(1, 1);
        var circle = new ColliderShape.Circle(1);
        double outside = Math.nextUp(1.0);
        assertContact(1, 0, 0, CollisionGeometry.between(box, 0, 0, circle, 2, 1));
        assertNull(CollisionGeometry.between(box, 0, 0, circle, 2, outside));
        assertNull(CollisionGeometry.between(circle, 2, outside, box, 0, 0));

        var broadBox = new ColliderShape.Box(0x1p53 - 2, 1);
        assertNull(CollisionGeometry.between(broadBox, -1, 0, new ColliderShape.Circle(2.5), 0x1p53, 2));
    }

    @Test
    void preservesBoxCircleContactWhenTheRoundedAxisBoundsTie() {
        var box = new ColliderShape.Box(1, 1);
        var circle = new ColliderShape.Circle(0.125);
        assertEquals(new CollisionGeometry.Contact(1, 0, 0),
                CollisionGeometry.between(box, 0, 0, circle, 1.125, 1));
        assertNull(CollisionGeometry.between(box, 0, 0, circle, 1.125, Math.nextUp(1.0)));
        assertNull(CollisionGeometry.between(box, 0, 0, circle, Math.nextUp(1.125), 1));

        double center = 0x1p1023;
        var wideBox = new ColliderShape.Box(Double.MAX_VALUE, 1);
        var touchingCircle = new ColliderShape.Circle(0x1p971);
        var separatedCircle = new ColliderShape.Circle(0x1p969);
        assertEquals(new CollisionGeometry.Contact(1, 0, 0),
                CollisionGeometry.between(wideBox, -center, 0, touchingCircle, center, 0));
        assertNull(CollisionGeometry.between(wideBox, -center, 0, separatedCircle, center, 0));
    }

    @Test
    void subnormalCircleDisplacementKeepsUnitNormals() {
        double tiny = Double.MIN_VALUE;
        var circle = new ColliderShape.Circle(tiny);
        double diagonal = Math.sqrt(0.5);

        assertContact(diagonal, diagonal, tiny,
                CollisionGeometry.between(circle, 0, 0, circle, tiny, tiny));
    }

    private static void assertContact(double nx, double ny, double depth, CollisionGeometry.Contact contact) {
        assertNotNull(contact);
        assertEquals(nx, contact.normalX(), 1e-14);
        assertEquals(ny, contact.normalY(), 1e-14);
        assertEquals(depth, contact.depth());
    }
}
