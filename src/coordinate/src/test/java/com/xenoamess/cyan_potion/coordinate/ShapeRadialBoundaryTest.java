package com.xenoamess.cyan_potion.coordinate;

import com.xenoamess.cyan_potion.base.GameManager;
import com.xenoamess.cyan_potion.base.GameWindow;
import com.xenoamess.cyan_potion.coordinate.entity.StaticEntity;
import com.xenoamess.cyan_potion.coordinate.physic.shapes.Circle;
import com.xenoamess.cyan_potion.coordinate.physic.shapes.HorizontalRectangle;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

import java.util.Set;

import static com.xenoamess.cyan_potion.coordinate.physic.ShapeRelation.RELATION_COLLIDE;
import static com.xenoamess.cyan_potion.coordinate.physic.ShapeRelation.RELATION_NO_COLLIDE;
import static com.xenoamess.cyan_potion.coordinate.physic.ShapeRelation.RELATION_OUTER;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ShapeRadialBoundaryTest {
    private static final float OFF_AXIS = 0x1p-30f;

    @Test
    void axisTangencyRequiresTheOtherOffsetToBeZero() {
        var disk = circle(0, 0, 128);
        var point = circle(64, OFF_AXIS, 0);
        var tangentInner = circle(63, 0, 2);
        var overlappingInner = circle(63, OFF_AXIS, 2);

        assertAll(
                () -> assertTrue(disk.ifIn(new Vector3f(64, 0, 0))),
                () -> assertTrue(disk.ifIn(new Vector3f(0, 64, 0))),
                () -> assertFalse(disk.ifIn(new Vector3f(64, OFF_AXIS, 0))),
                () -> assertFalse(disk.ifIn(new Vector3f(-OFF_AXIS, -64, 0))),
                () -> assertEquals(RELATION_NO_COLLIDE, disk.relation(point, true)),
                () -> assertEquals(RELATION_NO_COLLIDE, point.relation(disk, false)),
                () -> assertEquals(RELATION_OUTER, disk.relation(tangentInner, false)),
                () -> assertEquals(RELATION_COLLIDE, disk.relation(overlappingInner, false)),
                () -> assertTrue(circle(Float.MIN_VALUE, 0, 128).ifIn(new Vector3f(64, Float.MIN_VALUE, 0))),
                () -> assertEquals(RELATION_COLLIDE, disk.relation(circle(64, Float.MIN_VALUE, Float.MIN_VALUE), false)),
                () -> assertTrue(circle(0, 0, 10).ifIn(new Vector3f(3, 4, 0)))
        );
    }

    @Test
    void registeredPointCanReachTheOffAxisMissAndLinksAnExactTangent() {
        try (var manager = new GameManager()) {
            var scene = new AbstractEntityScene(new GameWindow(manager)) { };
            var disk = circle(64, 0, 128);
            var point = new HorizontalRectangle(null, new Vector3f(192, 0, 0), new Vector3f());
            new StaticEntity(scene, 64, 0, 128, 128, 0, null, disk).registerShape();
            new StaticEntity(scene, 192, 0, 0, 0, 0, null, point).registerShape();

            assertFalse(point.canMove(-64, 0));
            assertTrue(point.tryMove(-64, OFF_AXIS));
            assertEquals(128f, point.getCenterPosX());
            assertEquals(OFF_AXIS, point.getCenterPosY());
            assertTrue(scene.getShapeCollisionSet().isEmpty());

            point.forceMove(0, -OFF_AXIS);

            assertEquals(Set.of(disk), scene.getShapeCollisionSet().get(point));
            assertEquals(Set.of(point), scene.getShapeCollisionSet().get(disk));
        }
    }

    private static Circle circle(float x, float y, float diameter) {
        return new Circle(null, new Vector3f(x, y, 0), new Vector3f(diameter, 0, 0));
    }
}
