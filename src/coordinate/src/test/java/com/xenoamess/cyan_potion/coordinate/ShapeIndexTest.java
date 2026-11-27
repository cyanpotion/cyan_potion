package com.xenoamess.cyan_potion.coordinate;

import com.xenoamess.cyan_potion.base.GameManager;
import com.xenoamess.cyan_potion.base.GameWindow;
import com.xenoamess.cyan_potion.coordinate.entity.StaticEntity;
import com.xenoamess.cyan_potion.coordinate.physic.shapes.HorizontalRectangle;
import org.apache.commons.lang3.NotImplementedException;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ShapeIndexTest {
    @Test
    void probeAndRejectedMoveLeaveTheRegisteredBoxesUntouched() {
        AbstractEntityScene scene = scene();
        HorizontalRectangle mover = rectangle(scene, 10, 24);
        HorizontalRectangle barrier = rectangle(scene, 300, 24);
        assertTrue(mover.register());
        assertTrue(barrier.register());
        var originalBoxes = Set.copyOf(scene.getBoxToShapeMap().keySet());

        assertTrue(mover.canMove(130, 0));
        assertFalse(mover.tryMove(290, 0));
        assertEquals(10f, mover.getCenterPosX());
        assertEquals(originalBoxes, scene.getBoxToShapeMap().keySet());

        assertTrue(mover.tryMove(130, 0));
        assertEquals(140f, mover.getCenterPosX());
        assertTrue(mover.getBoxes().stream().allMatch(box -> scene.getBoxToShapeMap().get(box).contains(mover)));
        mover.unregister();
        assertEquals(barrier.getBoxes(), scene.getBoxToShapeMap().keySet());
    }

    @Test
    void identicalShapesRemainSeparateAndExistingOverlapsSpanMultipleBoxes() {
        AbstractEntityScene scene = scene();
        HorizontalRectangle first = rectangle(scene, 0, 280);
        HorizontalRectangle second = rectangle(scene, 0, 280);
        assertEquals(first.getCenterPos(), second.getCenterPos());
        assertEquals(first.getSize(), second.getSize());
        assertTrue(first.register());
        assertFalse(second.register());
        assertTrue(scene.getBoxToShapeMap().values().stream().allMatch(shapes -> shapes.size() == 2));
        assertTrue(scene.getShapeCollisionSet().get(first).contains(second));
        assertTrue(scene.getShapeCollisionSet().get(second).contains(first));

        assertTrue(first.tryMove(1, 0));
        first.forceMove(600, 0);
        assertTrue(scene.getShapeCollisionSet().isEmpty());
        second.unregister();
        assertEquals(first.getBoxes(), scene.getBoxToShapeMap().keySet());
    }

    @Test
    void rejectsUnrepresentableCellCoordinatesAndUnboundedEnumeration() {
        AbstractEntityScene scene = scene();
        HorizontalRectangle distant = rectangle(scene, Float.MAX_VALUE, 24);
        assertThrows(IllegalArgumentException.class, distant::getBoxes);

        HorizontalRectangle large = rectangle(scene, 0, 4_000_000);
        large.getSize().y = 4_000_000;
        assertThrows(IllegalArgumentException.class, large::register);
        assertTrue(scene.getBoxToShapeMap().isEmpty());
    }

    @Test
    void failedForcedMoveKeepsTheCurrentGeometryAndBothCollisionLinks() {
        AbstractEntityScene scene = scene();
        HorizontalRectangle mover = rectangle(scene, 10, 24);
        HorizontalRectangle obstacle = rectangle(scene, 15, 24);
        assertTrue(mover.register());
        assertFalse(obstacle.register());
        var boxes = Set.copyOf(scene.getBoxToShapeMap().keySet());

        assertThrows(IllegalArgumentException.class, () -> mover.forceMove(Float.MAX_VALUE, 0));

        assertEquals(10, mover.getCenterPosX());
        assertEquals(boxes, scene.getBoxToShapeMap().keySet());
        assertEquals(Set.of(obstacle), scene.getShapeCollisionSet().get(mover));
        assertEquals(Set.of(mover), scene.getShapeCollisionSet().get(obstacle));
    }

    @Test
    void movementPredictionStillUsesACustomRectangleCopy() {
        AbstractEntityScene scene = scene();
        var mover = new CopyTrackingRectangle();
        var owner = new StaticEntity(scene, 10, 0, 24, 24, 0, null, mover);
        owner.registerShape();

        assertTrue(mover.canMove(140, 0));
        assertEquals(10f, mover.getCenterPosX());
        assertTrue(mover.tryMove(140, 0));
        mover.forceMove(160, 0);

        assertEquals(3, mover.copies);
        assertEquals(310f, mover.getCenterPosX());
        assertEquals(mover.getBoxes(), scene.getBoxToShapeMap().keySet());
    }

    @Test
    void failedRectangleProjectionKeepsTheRegisteredBoxes() {
        AbstractEntityScene scene = scene();
        var mover = rectangle(scene, 10, 24);
        assertTrue(mover.register());
        var boxes = mover.getBoxes();
        mover.setCenterPos(null);

        assertThrows(NotImplementedException.class, () -> mover.forceMove(1, 0));
        assertEquals(boxes, scene.getBoxToShapeMap().keySet());
    }

    private static AbstractEntityScene scene() {
        return new AbstractEntityScene(new GameWindow(new GameManager())) {
            @Override
            protected void initProcessors() {
            }
        };
    }

    private static HorizontalRectangle rectangle(AbstractEntityScene scene, float x, float width) {
        HorizontalRectangle shape = new HorizontalRectangle(null, new Vector3f(x, 0, 0), new Vector3f(width, 24, 0));
        new StaticEntity(scene, x, 0, width, 24, 0, null, shape);
        return shape;
    }

    private static final class CopyTrackingRectangle extends HorizontalRectangle {
        private int copies;

        private CopyTrackingRectangle() {
            super(null, new Vector3f(10, 0, 0), new Vector3f(24, 24, 0));
        }

        private CopyTrackingRectangle(CopyTrackingRectangle source) {
            super(source);
        }

        @Override
        public CopyTrackingRectangle copy() {
            copies++;
            return new CopyTrackingRectangle(this);
        }
    }
}
