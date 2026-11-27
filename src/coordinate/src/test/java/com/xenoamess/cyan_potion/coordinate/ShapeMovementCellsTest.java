package com.xenoamess.cyan_potion.coordinate;

import com.xenoamess.cyan_potion.base.GameManager;
import com.xenoamess.cyan_potion.base.GameWindow;
import com.xenoamess.cyan_potion.coordinate.entity.StaticEntity;
import com.xenoamess.cyan_potion.coordinate.physic.shapes.AbstractShape;
import com.xenoamess.cyan_potion.coordinate.physic.shapes.Circle;
import com.xenoamess.cyan_potion.coordinate.physic.shapes.HorizontalRectangle;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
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
}
