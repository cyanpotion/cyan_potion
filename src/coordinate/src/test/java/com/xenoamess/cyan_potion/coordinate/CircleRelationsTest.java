package com.xenoamess.cyan_potion.coordinate;

import com.xenoamess.cyan_potion.base.GameManager;
import com.xenoamess.cyan_potion.base.GameWindow;
import com.xenoamess.cyan_potion.base.areas.AbstractMutableArea;
import com.xenoamess.cyan_potion.base.areas.Areas;
import com.xenoamess.cyan_potion.coordinate.entity.StaticEntity;
import com.xenoamess.cyan_potion.coordinate.physic.shapes.Circle;
import com.xenoamess.cyan_potion.coordinate.physic.shapes.HorizontalRectangle;
import org.apache.commons.lang3.tuple.ImmutablePair;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

import java.util.Set;

import static com.xenoamess.cyan_potion.coordinate.physic.ShapeRelation.RELATION_COLLIDE;
import static com.xenoamess.cyan_potion.coordinate.physic.ShapeRelation.RELATION_EQUAL;
import static com.xenoamess.cyan_potion.coordinate.physic.ShapeRelation.RELATION_INNER;
import static com.xenoamess.cyan_potion.coordinate.physic.ShapeRelation.RELATION_NO_COLLIDE;
import static com.xenoamess.cyan_potion.coordinate.physic.ShapeRelation.RELATION_OUTER;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CircleRelationsTest {
    @Test
    void pointContainmentAndVerticalBoundsUseTheSameRadius() {
        Circle circle = new Circle(null, new Vector3f(2, 3, 4), new Vector3f(4, 0, 10));

        assertEquals(1f, circle.minY());
        assertEquals(5f, circle.maxY());
        assertTrue(circle.ifIn(new Vector3f(2, 5, 4)));
        assertFalse(circle.ifIn(new Vector3f(2, Math.nextUp(5f), 4)));
        assertFalse(circle.ifIn(new Vector3f(2, 3, 5)));
    }

    @Test
    void genericAreaCopiesTheCircleBoundsAndMovesItsGeometryByTheTopEdge() {
        var circle = new Circle(null, new Vector3f(64, 120, 0), new Vector3f(20, 0, 7));
        var area = Areas.generateImmutableAreaFromArea(circle);
        assertTrue(circle.ifIn(new Vector3f(64, 130, 0)));
        assertEquals(20f, circle.getHeight());
        assertEquals(circle.minY(), area.getTopPosY());
        assertEquals(circle.maxY(), area.getBottomPosY());
        assertTrue(circle.ifPosInArea(64, 130));
        assertTrue(area.ifPosInArea(64, 130));
        assertEquals(new Vector3f(20, 0, 7), new Circle(circle).getSize());

        circle.setLeftTopPosY(100);
        assertEquals(110f, circle.getCenterPosY());
        assertEquals(100f, circle.minY());
        assertEquals(120f, circle.maxY());
    }

    @Test
    void resizingHeightMovesTheCircleAcrossCellsAndAreaResizeUsesTheWidth() {
        try (var manager = new GameManager()) {
            var scene = new AbstractEntityScene(new GameWindow(manager)) { };
            var circle = new Circle(null, new Vector3f(64, 120, 0), new Vector3f(8, 0, 0));
            var point = new HorizontalRectangle(null, new Vector3f(64, 130, 0), new Vector3f());
            new StaticEntity(scene, 64, 120, 8, 8, 0, null, circle).registerShape();
            new StaticEntity(scene, 64, 130, 0, 0, 0, null, point).registerShape();
            var upperCell = ImmutablePair.of(1, 1);
            var lowerCell = ImmutablePair.of(1, 2);
            assertEquals(Set.of(upperCell), circle.getBoxes());
            assertTrue(scene.getShapeCollisionSet().isEmpty());

            circle.setHeight(20);
            assertEquals(20f, circle.getWidth());
            assertEquals(20f, circle.getHeight());
            assertFalse(circle.register());
            assertEquals(Set.of(upperCell, lowerCell), circle.getBoxes());
            assertTrue(scene.getBoxToShapeMap().get(lowerCell).contains(circle));
            assertEquals(Set.of(point), scene.getShapeCollisionSet().get(circle));
            assertEquals(Set.of(circle), scene.getShapeCollisionSet().get(point));

            circle.setSize(Areas.generateImmutableAreaFromLeftTop(0, 0, 8, 3));
            assertEquals(8f, circle.getHeight());
            assertEquals(new Vector3f(8, 3, 0), circle.getSize());
            assertTrue(circle.register());
            assertFalse(scene.getBoxToShapeMap().get(lowerCell).contains(circle));
            assertTrue(scene.getShapeCollisionSet().isEmpty());
        }
    }

    @Test
    void bulkResizeUsesOneDiameterChangeAndUpdatesSceneTangency() {
        try (var manager = new GameManager()) {
            var scene = new AbstractEntityScene(new GameWindow(manager)) { };
            var circle = new Circle(null, new Vector3f(64, 120, 0), new Vector3f(8, 3, 9));
            var pointPosition = new Vector3f(64, 134, 0);
            var point = new HorizontalRectangle(null, pointPosition, new Vector3f());
            new StaticEntity(scene, 64, 120, 8, 8, 0, null, circle).registerShape();
            new StaticEntity(scene, 64, 134, 0, 0, 0, null, point).registerShape();
            var upperCell = ImmutablePair.of(1, 1);
            var lowerCell = ImmutablePair.of(1, 2);
            AbstractMutableArea area = circle;

            area.scaleSize(2);
            assertEquals(new Vector3f(16, 6, 9), circle.getSize());
            assertEquals(16f, area.getHeight());
            assertFalse(circle.ifIn(pointPosition));
            assertTrue(circle.register());
            assertEquals(Set.of(upperCell), circle.getBoxes());
            assertTrue(scene.getShapeCollisionSet().isEmpty());

            area.setSize(28, 6);
            assertEquals(new Vector3f(28, 6, 9), circle.getSize());
            assertEquals(28f, area.getHeight());
            assertTrue(circle.ifIn(pointPosition));
            assertFalse(circle.register());
            assertEquals(Set.of(upperCell, lowerCell), circle.getBoxes());
            assertEquals(Set.of(point), scene.getShapeCollisionSet().get(circle));
            assertEquals(Set.of(circle), scene.getShapeCollisionSet().get(point));

            area.scaleSize(0.5f);
            assertEquals(new Vector3f(14, 3, 9), circle.getSize());
            assertEquals(14f, area.getHeight());
            assertTrue(circle.register());
            assertFalse(scene.getBoxToShapeMap().get(lowerCell).contains(circle));
            assertTrue(scene.getShapeCollisionSet().isEmpty());
        }
    }

    @Test
    void pairedIncrementsUseWidthWhileTheHeightSetterStillResizesTheCircle() {
        var circle = new Circle(null, new Vector3f(), new Vector3f(8, 3, 0));
        AbstractMutableArea area = circle;

        area.enlargeSize(4, 1);
        assertEquals(new Vector3f(12, 4, 0), circle.getSize());
        assertEquals(12f, area.getHeight());

        area.enlargeSize(-2, -1);
        assertEquals(new Vector3f(10, 3, 0), circle.getSize());
        area.scaleHeight(2);
        assertEquals(new Vector3f(20, 20, 0), circle.getSize());
        assertEquals(20f, area.getHeight());
    }

    @Test
    void externalAndInternalTangencyAreInclusive() {
        Circle circle = circle(0, 0, 0, 4);
        Circle outerTangent = circle(3, 0, 0, 2);
        Circle innerTangent = circle(1, 0, 0, 2);

        assertEquals(RELATION_COLLIDE, circle.relation(outerTangent, false));
        assertEquals(RELATION_COLLIDE, outerTangent.relation(circle, true));
        assertEquals(RELATION_OUTER, circle.relation(innerTangent, false));
        assertEquals(RELATION_INNER, innerTangent.relation(circle, false));
        assertEquals(RELATION_COLLIDE, innerTangent.relation(circle, true));
        assertEquals(RELATION_NO_COLLIDE, circle.relation(circle(Math.nextUp(3f), 0, 0, 2), false));
        assertEquals(RELATION_NO_COLLIDE, circle.relation(circle(0, 0, 1, 4), true));
    }

    @Test
    void containmentUsesCenterDistanceRatherThanBoundingAxes() {
        Circle larger = circle(0, 0, 0, 4);
        Circle smaller = circle(0.9f, 0.9f, 0, 2);

        assertEquals(RELATION_COLLIDE, smaller.relation(larger, false));
        assertEquals(RELATION_COLLIDE, larger.relation(smaller, false));
    }

    @Test
    void equalityUsesCircleGeometryAndZeroDiameterRepresentsAPoint() {
        Circle first = circle(0, 0, 0, 2);
        Circle second = new Circle(null, new Vector3f(-0f, 0, 0), new Vector3f(2, 11, 27));
        Circle point = circle(1, 0, 0, 0);

        assertEquals(RELATION_EQUAL, first.relation(second, false));
        assertEquals(RELATION_COLLIDE, first.relation(second, true));
        assertEquals(RELATION_INNER, point.relation(first, false));
        assertTrue(point.ifIn(new Vector3f(1, 0, 0)));
        assertFalse(point.ifIn(new Vector3f(Math.nextUp(1f), 0, 0)));
    }

    @Test
    void finiteExtremeCoordinatesDoNotOverflowOrUnderflowSquareTests() {
        Circle large = circle(0, 0, 0, 1e20f);
        Circle tiny = circle(0, 0, 0, Float.MIN_VALUE);

        assertFalse(large.ifIn(new Vector3f(1e21f, 0, 0)));
        assertEquals(RELATION_NO_COLLIDE, large.relation(circle(1e21f, 0, 0, 1e20f), true));
        assertFalse(tiny.ifIn(new Vector3f(Float.MIN_VALUE, 0, 0)));
        assertEquals(RELATION_COLLIDE, tiny.relation(circle(Float.MIN_VALUE, 0, 0, Float.MIN_VALUE), false));
    }

    @Test
    void invalidGeometryDoesNotIntersect() {
        Circle valid = circle(0, 0, 0, 2);
        Circle[] invalidCircles = {
                circle(0, 0, 0, -2),
                circle(0, 0, 0, Float.NaN),
                circle(0, 0, 0, Float.POSITIVE_INFINITY),
                circle(Float.NaN, 0, 0, 2),
                circle(0, Float.POSITIVE_INFINITY, 0, 2),
                circle(0, 0, Float.POSITIVE_INFINITY, 2)
        };

        for (Circle invalid : invalidCircles) {
            assertFalse(invalid.ifIn(new Vector3f(0, 0, 0)));
            assertEquals(RELATION_NO_COLLIDE, invalid.relation(valid, true));
            assertEquals(RELATION_NO_COLLIDE, valid.relation(invalid, false));
        }
        assertFalse(valid.ifIn(new Vector3f(Float.NaN, 0, 0)));
    }

    private static Circle circle(float x, float y, float z, float diameter) {
        return new Circle(null, new Vector3f(x, y, z), new Vector3f(diameter, diameter, 0));
    }
}
