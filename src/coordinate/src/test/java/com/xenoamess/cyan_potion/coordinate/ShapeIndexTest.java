package com.xenoamess.cyan_potion.coordinate;

import com.xenoamess.cyan_potion.base.GameManager;
import com.xenoamess.cyan_potion.base.GameWindow;
import com.xenoamess.cyan_potion.coordinate.entity.StaticEntity;
import com.xenoamess.cyan_potion.coordinate.physic.shapes.AbstractShape;
import com.xenoamess.cyan_potion.coordinate.physic.shapes.HorizontalRectangle;
import org.apache.commons.lang3.NotImplementedException;
import org.apache.commons.lang3.tuple.ImmutablePair;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ShapeIndexTest {
    @Test
    void movementAddsToTheCenterWithoutRoundingThroughTheBounds() {
        float smallStep = 0x1p-13f;
        var start = new Vector3f(smallStep, -smallStep, 4);
        var shape = new HorizontalRectangle(null, start, new Vector3f(8192, 8192, 0));

        shape.move(0, 0);
        assertEquals(start, shape.getCenterPos());

        shape.moveX(smallStep);
        shape.moveY(-smallStep);
        assertEquals(new Vector3f(2 * smallStep, -2 * smallStep, 4), shape.getCenterPos());
    }

    @Test
    void registeredMovementPreservesSmallOffsetsAndUpdatesCrossedCells() {
        AbstractEntityScene scene = scene();
        float smallStep = 0x1p-13f;
        var shape = new HorizontalRectangle(null, new Vector3f(smallStep, 64, 0), new Vector3f(8192, 2, 0));
        var owner = new StaticEntity(scene, smallStep, 64, 8192, 2, 0, null, shape);
        owner.registerShape();
        var cells = Set.copyOf(scene.getBoxToShapeMap().keySet());

        assertTrue(shape.tryMove(0, 0));
        assertEquals(smallStep, shape.getCenterPosX());
        assertEquals(cells, scene.getBoxToShapeMap().keySet());
        assertTrue(shape.tryMove(smallStep, 0));
        assertEquals(2 * smallStep, shape.getCenterPosX());

        shape.forceMove(128, 0);
        assertEquals(128 + 2 * smallStep, shape.getCenterPosX());
        assertEquals(shape.getBoxes(), scene.getBoxToShapeMap().keySet());
        assertFalse(cells.equals(scene.getBoxToShapeMap().keySet()));
    }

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
    void keepsBothCollisionSetsWhenAnOverlapContinues() {
        AbstractEntityScene scene = scene();
        HorizontalRectangle mover = rectangle(scene, 64, 24);
        HorizontalRectangle neighbor = rectangle(scene, 64, 24);
        assertTrue(mover.register());
        assertFalse(neighbor.register());
        var collisions = scene.getShapeCollisionSet();
        var moverLinks = collisions.get(mover);
        var neighborLinks = collisions.get(neighbor);

        assertTrue(mover.tryMove(1, 0));

        assertSame(moverLinks, collisions.get(mover));
        assertSame(neighborLinks, collisions.get(neighbor));
        assertEquals(Set.of(neighbor), moverLinks);
        assertEquals(Set.of(mover), neighborLinks);
    }

    @Test
    void updatesOnlyChangedNeighborsWhenForcingAnOverlappingMove() {
        AbstractEntityScene scene = scene();
        HorizontalRectangle mover = rectangle(scene, 64, 24);
        HorizontalRectangle leaving = rectangle(scene, 44, 24);
        HorizontalRectangle staying = rectangle(scene, 74, 24);
        HorizontalRectangle entering = rectangle(scene, 104, 24);
        assertTrue(leaving.register());
        assertTrue(staying.register());
        assertTrue(entering.register());
        assertFalse(mover.register());
        var collisions = scene.getShapeCollisionSet();
        var retainedLinks = collisions.get(staying);
        assertEquals(Set.of(leaving, staying), collisions.get(mover));

        mover.forceMove(20, 0);

        assertEquals(Set.of(staying, entering), collisions.get(mover));
        assertFalse(collisions.containsKey(leaving));
        assertSame(retainedLinks, collisions.get(staying));
        assertEquals(Set.of(mover), retainedLinks);
        assertEquals(Set.of(mover), collisions.get(entering));
        mover.unregister();
        assertTrue(collisions.isEmpty());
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

    @Test
    void reregistrationReplacesTheOldCellsWhenACustomShapeReusesItsSet() {
        try (var manager = new GameManager()) {
            var scene = scene(manager);
            var mover = new ReusableCellsRectangle();
            registerAtCurrentPosition(scene, mover);
            var obstacle = new HorizontalRectangle(null, new Vector3f(320, 64, 0), new Vector3f(24, 24, 0));
            registerAtCurrentPosition(scene, obstacle);
            var original = ImmutablePair.of(1, 1);
            var destination = ImmutablePair.of(3, 1);

            mover.move(256, 0);
            assertFalse(mover.register());
            assertFalse(scene.getBoxToShapeMap().containsKey(original));
            assertEquals(Set.of(mover, obstacle), scene.getBoxToShapeMap().get(destination));
            assertEquals(Set.of(obstacle), scene.getShapeCollisionSet().get(mover));
            assertEquals(Set.of(mover), scene.getShapeCollisionSet().get(obstacle));

            mover.unregister();
            assertEquals(Set.of(destination), scene.getBoxToShapeMap().keySet());
            assertEquals(Set.of(obstacle), scene.getBoxToShapeMap().get(destination));
            assertTrue(scene.getShapeCollisionSet().isEmpty());
        }
    }

    @Test
    void previewCannotChangeWhichCellsAreRemovedOnUnregistration() {
        try (var manager = new GameManager()) {
            var scene = scene(manager);
            var mover = new ReusableCellsRectangle();
            registerAtCurrentPosition(scene, mover);
            var initialCells = Set.copyOf(mover.getBoxes());

            assertTrue(mover.canMove(256, 0));
            assertEquals(64f, mover.getCenterPosX());
            assertEquals(initialCells, scene.getBoxToShapeMap().keySet());

            mover.unregister();
            assertTrue(scene.getBoxToShapeMap().isEmpty());
        }
    }

    @Test
    void committedMovesKeepTheirCellsWhenTheCustomShapeClearsItsSet() {
        try (var manager = new GameManager()) {
            var scene = scene(manager);
            var mover = new ReusableCellsRectangle();
            registerAtCurrentPosition(scene, mover);

            assertTrue(mover.tryMove(128, 0));
            assertEquals(Set.of(ImmutablePair.of(2, 1)), scene.getBoxToShapeMap().keySet());
            mover.forceMove(128, 0);
            assertEquals(320f, mover.getCenterPosX());
            assertEquals(Set.of(ImmutablePair.of(3, 1)), scene.getBoxToShapeMap().keySet());

            mover.getBoxes().clear();
            mover.unregister();
            assertTrue(scene.getBoxToShapeMap().isEmpty());
        }
    }

    private static void registerAtCurrentPosition(AbstractEntityScene scene, AbstractShape shape) {
        new StaticEntity(scene, shape.getCenterPosX(), shape.getCenterPosY(), 24, 24, 0, null, shape).registerShape();
    }

    private static AbstractEntityScene scene() {
        return scene(new GameManager());
    }

    private static AbstractEntityScene scene(GameManager manager) {
        return new AbstractEntityScene(new GameWindow(manager)) {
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

    private static final class ReusableCellsRectangle extends HorizontalRectangle {
        private final Set<ImmutablePair<Integer, Integer>> scratchCells;

        private ReusableCellsRectangle() {
            super(null, new Vector3f(64, 64, 0), new Vector3f(24, 24, 0));
            scratchCells = new LinkedHashSet<>();
        }

        private ReusableCellsRectangle(ReusableCellsRectangle source) {
            super(source);
            scratchCells = source.scratchCells;
        }

        @Override
        public Set<ImmutablePair<Integer, Integer>> getBoxes() {
            scratchCells.clear();
            scratchCells.addAll(super.getBoxes());
            return scratchCells;
        }

        @Override
        public ReusableCellsRectangle copy() {
            return new ReusableCellsRectangle(this);
        }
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
