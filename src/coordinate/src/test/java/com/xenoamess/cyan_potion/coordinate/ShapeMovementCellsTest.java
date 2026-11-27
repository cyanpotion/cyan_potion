package com.xenoamess.cyan_potion.coordinate;

import com.xenoamess.cyan_potion.base.GameManager;
import com.xenoamess.cyan_potion.base.GameWindow;
import com.xenoamess.cyan_potion.coordinate.entity.StaticEntity;
import com.xenoamess.cyan_potion.coordinate.physic.shapes.AbstractShape;
import com.xenoamess.cyan_potion.coordinate.physic.shapes.Circle;
import com.xenoamess.cyan_potion.coordinate.physic.shapes.HorizontalRectangle;
import org.apache.commons.lang3.NotImplementedException;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ShapeMovementCellsTest {
    @Test
    void sameCellMovementStillChecksNewGeometricContacts() {
        try (var manager = new GameManager()) {
            var scene = scene(manager);
            var mover = new Circle(null, new Vector3f(40, 64, 0), new Vector3f(24, 0, 0));
            var obstacle = rectangle(80);
            register(scene, mover);
            register(scene, obstacle);
            var initialCells = Set.copyOf(scene.getBoxToShapeMap().keySet());
            assertEquals(1, initialCells.size());
            mover.getBoxes().clear();
            assertEquals(initialCells, mover.getBoxes());

            assertTrue(mover.tryMove(10, 0));
            assertFalse(mover.canMove(10, 0));
            assertFalse(mover.tryMove(10, 0));
            assertEquals(50f, mover.getCenterPosX());

            mover.forceMove(10, 0);
            assertEquals(initialCells, scene.getBoxToShapeMap().keySet());
            assertEquals(Set.of(obstacle), scene.getShapeCollisionSet().get(mover));
            assertEquals(Set.of(mover), scene.getShapeCollisionSet().get(obstacle));
            assertTrue(mover.tryMove(-10, 0));
            assertTrue(scene.getShapeCollisionSet().isEmpty());
        }
    }

    @Test
    void equalCellCountsAtDifferentCoordinatesStillUpdateTheIndex() {
        try (var manager = new GameManager()) {
            var scene = scene(manager);
            var mover = rectangle(64);
            var obstacle = rectangle(192);
            register(scene, mover);
            register(scene, obstacle);
            var origin = mover.getBoxes();
            var destination = obstacle.getBoxes();
            assertEquals(1, origin.size());
            assertEquals(origin.size(), destination.size());

            assertFalse(mover.tryMove(128, 0));
            mover.forceMove(128, 0);

            assertEquals(192f, mover.getCenterPosX());
            assertEquals(destination, scene.getBoxToShapeMap().keySet());
            assertEquals(Set.of(obstacle), scene.getShapeCollisionSet().get(mover));
            assertEquals(Set.of(mover), scene.getShapeCollisionSet().get(obstacle));
            assertTrue(mover.tryMove(-128, 0));
            assertEquals(origin, mover.getBoxes());
            assertTrue(scene.getShapeCollisionSet().isEmpty());
        }
    }

    @Test
    void movementProjectionUsesTheCopyOverrideOfACircleSubclass() {
        try (var manager = new GameManager()) {
            var scene = scene(manager);
            var mover = new CopyTrackingCircle();
            register(scene, mover);

            assertTrue(mover.canMove(128, 0));
            assertEquals(64f, mover.getCenterPosX());
            assertTrue(mover.tryMove(128, 0));
            mover.forceMove(128, 0);

            assertEquals(3, mover.copies);
            assertEquals(320f, mover.getCenterPosX());
            assertEquals(mover.getBoxes(), scene.getBoxToShapeMap().keySet());
        }
    }

    @Test
    void failedCircleProjectionRetainsTheRegisteredCells() {
        try (var manager = new GameManager()) {
            var scene = scene(manager);
            var mover = new Circle(null, new Vector3f(64, 64, 0), new Vector3f(24, 0, 0));
            register(scene, mover);
            var cells = mover.getBoxes();
            var center = mover.getCenterPos();
            mover.setCenterPos(null);
            try {
                assertThrows(NotImplementedException.class, () -> mover.forceMove(128, 0));
                assertTrue(mover.isRegistered());
                assertEquals(cells, scene.getBoxToShapeMap().keySet());
            } finally {
                mover.setCenterPos(center);
            }
        }
    }

    private static AbstractEntityScene scene(GameManager manager) {
        return new AbstractEntityScene(new GameWindow(manager)) {
            @Override
            protected void initProcessors() {
            }
        };
    }

    private static void register(AbstractEntityScene scene, AbstractShape shape) {
        var entity = new StaticEntity(scene, shape.getCenterPosX(), shape.getCenterPosY(), 24, 24, 0, null, shape);
        entity.registerShape();
    }

    private static HorizontalRectangle rectangle(float x) {
        return new HorizontalRectangle(null, new Vector3f(x, 64, 0), new Vector3f(24, 24, 0));
    }

    private static final class CopyTrackingCircle extends Circle {
        private int copies;

        private CopyTrackingCircle() {
            super(null, new Vector3f(64, 64, 0), new Vector3f(24, 0, 0));
        }

        private CopyTrackingCircle(CopyTrackingCircle source) {
            super(source);
        }

        @Override
        public CopyTrackingCircle copy() {
            copies++;
            return new CopyTrackingCircle(this);
        }
    }
}
