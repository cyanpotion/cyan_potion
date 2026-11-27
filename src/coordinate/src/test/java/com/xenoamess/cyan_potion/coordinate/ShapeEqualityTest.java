package com.xenoamess.cyan_potion.coordinate;

import com.xenoamess.cyan_potion.base.GameManager;
import com.xenoamess.cyan_potion.base.GameWindow;
import com.xenoamess.cyan_potion.coordinate.entity.StaticEntity;
import com.xenoamess.cyan_potion.coordinate.physic.shapes.AbstractShape;
import com.xenoamess.cyan_potion.coordinate.physic.shapes.Circle;
import com.xenoamess.cyan_potion.coordinate.physic.shapes.HorizontalRectangle;
import com.xenoamess.cyan_potion.coordinate.physic.shapes.ShapeGroup;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ShapeEqualityTest {
    @Test
    void anEquivalentSnapshotFindsTheOriginalHashMapEntry() {
        var shape = rectangle();
        AbstractShape snapshot = shape.copy();
        assertEquals(shape, snapshot);
        var labels = new HashMap<AbstractShape, String>();
        labels.put(shape, "wall");

        assertAll(
                () -> assertEquals(shape.hashCode(), snapshot.hashCode()),
                () -> assertEquals("wall", labels.get(snapshot)),
                () -> assertEquals("wall", labels.put(snapshot, "updated wall")),
                () -> assertEquals(1, labels.size()));
    }

    @Test
    void aNestedGroupSnapshotRemovesItsEquivalentHashSetEntry() {
        var group = new ShapeGroup(null, new Vector3f(), new Vector3f(),
                List.of(new ShapeGroup(null, new Vector3f(), new Vector3f(), List.of(rectangle())),
                        new Circle(null, new Vector3f(16, 50, 0), new Vector3f(12, 12, 0))));
        AbstractShape snapshot = group.copy();
        assertEquals(group, snapshot);
        var selected = new HashSet<AbstractShape>();
        selected.add(group);

        assertAll(
                () -> assertEquals(group.hashCode(), snapshot.hashCode()),
                () -> assertTrue(selected.remove(snapshot)),
                () -> assertTrue(selected.isEmpty()));
    }

    @Test
    void theSceneKeepsEqualShapesSeparateWhenOneMovesAndUnregisters() {
        try (GameManager manager = new GameManager()) {
            var scene = new AbstractEntityScene(new GameWindow(manager)) {
                @Override
                protected void initProcessors() {
                }
            };
            var first = rectangle();
            var owner = new StaticEntity(scene, 10, 0, 24, 24, 0, null, first);
            var second = first.copy();
            assertEquals(first, second);
            owner.registerShape();
            assertFalse(second.register());
            assertTrue(scene.getBoxToShapeMap().values().stream().allMatch(shapes -> shapes.size() == 2));
            assertTrue(scene.getShapeCollisionSet().get(first).contains(second));
            assertTrue(scene.getShapeCollisionSet().get(second).contains(first));

            second.forceMove(300, 0);
            assertTrue(scene.getShapeCollisionSet().isEmpty());
            second.unregister();

            assertEquals(first.getBoxes(), scene.getBoxToShapeMap().keySet());
            assertTrue(scene.getBoxToShapeMap().values().stream()
                    .allMatch(shapes -> shapes.size() == 1 && shapes.contains(first)));
        }
    }

    private static HorizontalRectangle rectangle() {
        return new HorizontalRectangle(null, new Vector3f(10, 0, 0), new Vector3f(24, 24, 0));
    }
}
