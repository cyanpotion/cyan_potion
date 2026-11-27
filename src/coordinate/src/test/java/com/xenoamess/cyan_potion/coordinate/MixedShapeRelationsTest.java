package com.xenoamess.cyan_potion.coordinate;

import com.xenoamess.cyan_potion.base.GameManager;
import com.xenoamess.cyan_potion.base.GameWindow;
import com.xenoamess.cyan_potion.coordinate.entity.StaticEntity;
import com.xenoamess.cyan_potion.coordinate.physic.ShapeRelation;
import com.xenoamess.cyan_potion.coordinate.physic.shapes.AbstractShape;
import com.xenoamess.cyan_potion.coordinate.physic.shapes.Circle;
import com.xenoamess.cyan_potion.coordinate.physic.shapes.HorizontalRectangle;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

import static com.xenoamess.cyan_potion.coordinate.physic.ShapeRelation.RELATION_COLLIDE;
import static com.xenoamess.cyan_potion.coordinate.physic.ShapeRelation.RELATION_EQUAL;
import static com.xenoamess.cyan_potion.coordinate.physic.ShapeRelation.RELATION_INNER;
import static com.xenoamess.cyan_potion.coordinate.physic.ShapeRelation.RELATION_NO_COLLIDE;
import static com.xenoamess.cyan_potion.coordinate.physic.ShapeRelation.RELATION_OUTER;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MixedShapeRelationsTest {
    @Test
    void separatesMissesFromOverlapsAndInclusiveContactsInBothDirections() {
        HorizontalRectangle square = rectangle(0, 0, 0, 10, 10, 0);
        assertRelations(square, circle(8, 0, 0, 4), RELATION_NO_COLLIDE, RELATION_NO_COLLIDE);
        assertRelations(square, circle(6, 0, 0, 4), RELATION_COLLIDE, RELATION_COLLIDE);
        assertRelations(square, circle(7, 0, 0, 4), RELATION_COLLIDE, RELATION_COLLIDE);
        assertRelations(square, circle(8, 9, 0, 10), RELATION_COLLIDE, RELATION_COLLIDE);
        assertRelations(square, circle(8, 9.25f, 0, 10), RELATION_NO_COLLIDE, RELATION_NO_COLLIDE);
        assertRelations(square, circle(0, 0, 1, 10), RELATION_NO_COLLIDE, RELATION_NO_COLLIDE);
    }

    @Test
    void computesContainmentFromGeometryAndTreatsCoincidentPointsAsEqual() {
        HorizontalRectangle square = rectangle(0, 0, 0, 10, 10, 0);
        assertRelations(square, circle(0, 0, 0, 10), RELATION_OUTER, RELATION_INNER);
        assertRelations(square, circle(-1, 0, 0, 16), RELATION_INNER, RELATION_OUTER);
        assertRelations(square, circle(0, 0, 0, 12), RELATION_COLLIDE, RELATION_COLLIDE);
        assertRelations(rectangle(3, 4, 0, 0, 0, 0), circle(3, 4, 0, 0), RELATION_EQUAL, RELATION_EQUAL);
        assertRelations(rectangle(3, 4, 0, 0, 0, 0), circle(4, 4, 0, 0), RELATION_NO_COLLIDE, RELATION_NO_COLLIDE);
        assertRelations(rectangle(3, 4, 0, 0, 10, 0), circle(3, 4, 0, 0), RELATION_OUTER, RELATION_INNER);
    }

    @Test
    void rectangleUsesLocalExtentsAndItsPlaneForRelationsAndPoints() {
        HorizontalRectangle wide = rectangle(1e20f, 1e20f, 3, 10, 10, 0);
        HorizontalRectangle small = rectangle(1e20f, 1e20f, 3, 2, 2, 0);
        assertRelations(wide, small, RELATION_OUTER, RELATION_INNER);
        assertRelations(wide, circle(1e20f, 1e20f, 3, 2), RELATION_OUTER, RELATION_INNER);
        assertRelations(wide, rectangle(1e20f, 1e20f, 3, 10, 10, 4), RELATION_EQUAL, RELATION_EQUAL);
        assertRelations(wide, rectangle(1e20f, 1e20f, 4, 10, 10, 0), RELATION_NO_COLLIDE, RELATION_NO_COLLIDE);

        HorizontalRectangle rectangle = rectangle(0, 0, 3, 4, 6, 0);
        assertRelations(rectangle, rectangle(4, 6, 3, 4, 6, 0), RELATION_COLLIDE, RELATION_COLLIDE);
        assertRelations(rectangle, rectangle(4.25f, 6, 3, 4, 6, 0), RELATION_NO_COLLIDE, RELATION_NO_COLLIDE);
        assertTrue(rectangle.ifIn(new Vector3f(2, -3, 3)));
        assertFalse(rectangle.ifIn(new Vector3f(2, -3, 4)));
        assertFalse(rectangle.ifIn(new Vector3f(2.5f, -3, 3)));
        assertFalse(rectangle.ifIn(new Vector3f(Float.NaN, -3, 3)));
    }

    @Test
    void rejectsInvalidActiveGeometry() {
        HorizontalRectangle square = rectangle(0, 0, 0, 10, 10, 0);
        Circle disk = circle(0, 0, 0, 10);
        assertRelations(square, circle(0, 0, 0, -10), RELATION_NO_COLLIDE, RELATION_NO_COLLIDE);
        assertRelations(square, circle(0, Float.NaN, 0, 10), RELATION_NO_COLLIDE, RELATION_NO_COLLIDE);
        assertRelations(square, rectangle(0, 0, 0, Float.POSITIVE_INFINITY, 10, 0),
                RELATION_NO_COLLIDE, RELATION_NO_COLLIDE);
        HorizontalRectangle invalid = rectangle(0, 0, 0, 10, -10, 0);
        assertRelations(invalid, disk, RELATION_NO_COLLIDE, RELATION_NO_COLLIDE);
        assertFalse(invalid.ifIn(new Vector3f()));
    }

    @Test
    void registersRoundBoundsAcrossBothNeighboringRows() {
        AbstractEntityScene scene = new AbstractEntityScene(new GameWindow(new GameManager())) {
            @Override
            protected void initProcessors() {
            }
        };
        Circle disk = circle(0, 0, 0, 250);
        new StaticEntity(scene, 0, 0, 250, 250, 0, null, disk);
        assertTrue(disk.register());

        HorizontalRectangle north = rectangle(0, -100, 0, 4, 4, 0);
        new StaticEntity(scene, 0, -100, 4, 4, 0, null, north);
        HorizontalRectangle south = rectangle(0, 100, 0, 4, 4, 0);
        new StaticEntity(scene, 0, 100, 4, 4, 0, null, south);
        assertFalse(north.register());
        assertFalse(south.register());
        assertEquals(2, scene.getShapeCollisionSet().get(disk).size());
        assertTrue(scene.getShapeCollisionSet().get(disk).contains(north));
        assertTrue(scene.getShapeCollisionSet().get(disk).contains(south));
        assertTrue(scene.getShapeCollisionSet().get(north).contains(disk));
        assertTrue(scene.getShapeCollisionSet().get(south).contains(disk));
    }

    @Test
    void movingRoundShapeAgainstRectanglePreservesContactAndRetreat() {
        try (var manager = new GameManager()) {
            var scene = new AbstractEntityScene(new GameWindow(manager)) {
                @Override
                protected void initProcessors() {
                }
            };
            var mover = circle(40, 64, 0, 20);
            var wall = rectangle(90, 64, 0, 20, 20, 0);
            new StaticEntity(scene, 40, 64, 20, 20, 0, null, mover).registerShape();
            new StaticEntity(scene, 90, 64, 20, 20, 0, null, wall).registerShape();

            assertTrue(mover.tryMove(29, 0));
            assertFalse(mover.tryMove(1, 0));
            assertEquals(69f, mover.getCenterPosX());
            assertTrue(scene.getShapeCollisionSet().isEmpty());

            mover.forceMove(1, 0);
            assertEquals(70f, mover.getCenterPosX());
            assertTrue(scene.getShapeCollisionSet().get(mover).contains(wall));
            assertTrue(scene.getShapeCollisionSet().get(wall).contains(mover));

            assertTrue(mover.tryMove(-1, 0));
            assertEquals(69f, mover.getCenterPosX());
            assertTrue(scene.getShapeCollisionSet().isEmpty());
        }
    }

    private static void assertRelations(AbstractShape first, AbstractShape second,
                                        ShapeRelation forward, ShapeRelation reverse) {
        assertEquals(forward, first.relation(second, false));
        assertEquals(reverse, second.relation(first, false));
        ShapeRelation roughRelation = forward == RELATION_NO_COLLIDE ? RELATION_NO_COLLIDE : RELATION_COLLIDE;
        assertEquals(roughRelation, first.relation(second, true));
        assertEquals(roughRelation, second.relation(first, true));
    }

    private static HorizontalRectangle rectangle(float x, float y, float z, float width, float height, float sizeZ) {
        return new HorizontalRectangle(null, new Vector3f(x, y, z), new Vector3f(width, height, sizeZ));
    }

    private static Circle circle(float x, float y, float z, float diameter) {
        return new Circle(null, new Vector3f(x, y, z), new Vector3f(diameter, 0, 0));
    }
}
