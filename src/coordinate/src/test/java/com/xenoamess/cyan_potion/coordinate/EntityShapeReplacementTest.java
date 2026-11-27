package com.xenoamess.cyan_potion.coordinate;

import com.xenoamess.cyan_potion.base.GameManager;
import com.xenoamess.cyan_potion.base.GameWindow;
import com.xenoamess.cyan_potion.coordinate.entity.AbstractDynamicEntity;
import com.xenoamess.cyan_potion.coordinate.entity.StaticEntity;
import com.xenoamess.cyan_potion.coordinate.physic.shapes.HorizontalRectangle;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class EntityShapeReplacementTest {
    @Test
    void shapeInstalledLaterUsesTheEntitySceneForMovement() {
        try (GameManager manager = new GameManager()) {
            AbstractEntityScene scene = scene(manager);
            var mover = dynamic(scene, null);
            var shape = rectangle(10, 24);
            mover.setShape(shape);
            assertTrue(scene.getBoxToShapeMap().isEmpty());
            assertTrue(mover.tryMove(128, 0));
            assertSame(mover, shape.getEntity());
            assertEquals(138f, mover.getCenterPosX());
            assertEquals(138f, shape.getCenterPosX());
            assertTrue(scene.getBoxToShapeMap().isEmpty());

            mover.registerShape();
            registerObstacle(scene, 300);
            assertFalse(mover.tryMove(162, 0));
            assertEquals(138f, mover.getCenterPosX());
            assertEquals(138f, shape.getCenterPosX());

            var copy = shape.copy();
            var anotherMover = dynamic(scene, null);
            anotherMover.setShape(copy);
            assertSame(anotherMover, copy.getEntity());
            assertSame(mover, shape.getEntity());
        }
    }

    @Test
    void replacingAndClearingARegisteredShapeUpdatesBothCollisionDirections() {
        try (GameManager manager = new GameManager()) {
            AbstractEntityScene scene = scene(manager);
            var previous = rectangle(10, 280);
            var mover = dynamic(scene, previous);
            mover.registerShape();
            var oldObstacle = registerObstacle(scene, -100);
            var newObstacle = registerObstacle(scene, 165);
            assertEquals(Set.of(oldObstacle), scene.getShapeCollisionSet().get(previous));

            var replacement = rectangle(145, 24);
            mover.setShape(replacement);
            assertSame(mover, replacement.getEntity());
            assertNull(previous.getEntity());
            assertFalse(scene.getBoxToShapeMap().values().stream().anyMatch(shapes -> shapes.contains(previous)));
            assertNull(scene.getShapeCollisionSet().get(previous));
            assertNull(scene.getShapeCollisionSet().get(oldObstacle));
            assertEquals(Set.of(newObstacle), scene.getShapeCollisionSet().get(replacement));
            assertEquals(Set.of(replacement), scene.getShapeCollisionSet().get(newObstacle));
            assertTrue(replacement.getBoxes().stream()
                    .allMatch(box -> scene.getBoxToShapeMap().get(box).contains(replacement)));

            mover.setShape(null);
            assertNull(replacement.getEntity());
            assertTrue(scene.getShapeCollisionSet().isEmpty());
            assertFalse(scene.getBoxToShapeMap().values().stream().anyMatch(shapes -> shapes.contains(replacement)));
        }
    }

    @Test
    void failedReplacementLeavesTheRegisteredShapeAndItsLinksIntact() {
        try (GameManager manager = new GameManager()) {
            AbstractEntityScene scene = scene(manager);
            var previous = rectangle(10, 24);
            var mover = dynamic(scene, previous);
            mover.registerShape();
            var obstacle = registerObstacle(scene, 20);
            var boxes = Set.copyOf(scene.getBoxToShapeMap().keySet());

            var outOfRange = rectangle(Float.MAX_VALUE, 24);
            assertThrows(IllegalArgumentException.class, () -> mover.setShape(outOfRange));
            assertNull(outOfRange.getEntity());
            assertThrows(IllegalArgumentException.class, () -> mover.setShape(obstacle));

            assertSame(previous, mover.getShape());
            assertSame(mover, previous.getEntity());
            assertEquals(boxes, scene.getBoxToShapeMap().keySet());
            assertEquals(Set.of(obstacle), scene.getShapeCollisionSet().get(previous));
            assertEquals(Set.of(previous), scene.getShapeCollisionSet().get(obstacle));
            assertTrue(mover.tryMove(-200, 0));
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

    private static AbstractDynamicEntity dynamic(AbstractEntityScene scene, HorizontalRectangle shape) {
        return new AbstractDynamicEntity(scene, 10, 0, 24, 24, 0, null, shape) {
            @Override
            public void update() {
            }
        };
    }

    private static HorizontalRectangle registerObstacle(AbstractEntityScene scene, float x) {
        var shape = rectangle(x, 24);
        var obstacle = new StaticEntity(scene, x, 0, 24, 24, 0, null, shape);
        obstacle.registerShape();
        return shape;
    }

    private static HorizontalRectangle rectangle(float x, float width) {
        return new HorizontalRectangle(null, new Vector3f(x, 0, 0), new Vector3f(width, 24, 0));
    }
}
