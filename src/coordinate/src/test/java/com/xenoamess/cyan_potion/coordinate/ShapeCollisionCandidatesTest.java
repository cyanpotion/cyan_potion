package com.xenoamess.cyan_potion.coordinate;

import com.xenoamess.cyan_potion.base.GameManager;
import com.xenoamess.cyan_potion.base.GameWindow;
import com.xenoamess.cyan_potion.coordinate.entity.StaticEntity;
import com.xenoamess.cyan_potion.coordinate.physic.ShapeRelation;
import com.xenoamess.cyan_potion.coordinate.physic.shapes.AbstractShape;
import com.xenoamess.cyan_potion.coordinate.physic.shapes.HorizontalRectangle;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ShapeCollisionCandidatesTest {
    @Test
    void singleCellVisitsEachNeighborAndSkipsTheRegisteredShapeItself() {
        verifyCandidateVisits(24, 1);
    }

    @Test
    void nineCellsVisitEachRepeatedNeighborOnlyOnce() {
        verifyCandidateVisits(280, 9);
    }

    private static void verifyCandidateVisits(int width, int expectedCells) {
        try (var manager = new GameManager()) {
            var scene = new AbstractEntityScene(new GameWindow(manager)) {
                @Override
                protected void initProcessors() {
                }
            };
            var mover = new TrackingRectangle(width);
            attach(scene, mover, width);
            assertTrue(mover.register());
            assertEquals(expectedCells, mover.getBoxes().size());
            assertTrue(mover.examined.isEmpty());

            var first = rectangle(width);
            var second = rectangle(width);
            attach(scene, first, width);
            attach(scene, second, width);
            assertFalse(first.register());
            assertFalse(second.register());
            mover.examined.clear();

            assertFalse(mover.register());
            assertEquals(2, mover.examined.size());
            assertTrue(mover.examined.stream().anyMatch(shape -> shape == first));
            assertTrue(mover.examined.stream().anyMatch(shape -> shape == second));
            assertEquals(Set.of(first, second), scene.getShapeCollisionSet().get(mover));
            assertEquals(Set.of(mover, second), scene.getShapeCollisionSet().get(first));
            assertEquals(Set.of(mover, first), scene.getShapeCollisionSet().get(second));

            mover.unregister();
            assertFalse(scene.getShapeCollisionSet().containsKey(mover));
            assertEquals(Set.of(second), scene.getShapeCollisionSet().get(first));
            assertEquals(Set.of(first), scene.getShapeCollisionSet().get(second));
        }
    }

    private static void attach(AbstractEntityScene scene, AbstractShape shape, int width) {
        new StaticEntity(scene, 64, 64, width, width, 0, null, shape);
    }

    private static HorizontalRectangle rectangle(int width) {
        return new HorizontalRectangle(null, new Vector3f(64, 64, 0), new Vector3f(width, width, 0));
    }

    private static final class TrackingRectangle extends HorizontalRectangle {
        private final List<AbstractShape> examined = new ArrayList<>();

        private TrackingRectangle(int width) {
            super(rectangle(width));
        }

        @Override
        public ShapeRelation relation(AbstractShape other, boolean rough) {
            examined.add(other);
            return super.relation(other, rough);
        }
    }
}
