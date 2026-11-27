package com.xenoamess.cyan_potion.coordinate;

import com.xenoamess.cyan_potion.base.GameManager;
import com.xenoamess.cyan_potion.base.GameWindow;
import com.xenoamess.cyan_potion.coordinate.entity.StaticEntity;
import com.xenoamess.cyan_potion.coordinate.physic.ShapeRelation;
import com.xenoamess.cyan_potion.coordinate.physic.shapes.AbstractShape;
import com.xenoamess.cyan_potion.coordinate.physic.shapes.Circle;
import com.xenoamess.cyan_potion.coordinate.physic.shapes.HorizontalRectangle;
import org.apache.commons.lang3.tuple.ImmutablePair;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

import java.util.Set;

import static com.xenoamess.cyan_potion.coordinate.physic.ShapeRelation.RELATION_COLLIDE;
import static com.xenoamess.cyan_potion.coordinate.physic.ShapeRelation.RELATION_INNER;
import static com.xenoamess.cyan_potion.coordinate.physic.ShapeRelation.RELATION_NO_COLLIDE;
import static com.xenoamess.cyan_potion.coordinate.physic.ShapeRelation.RELATION_OUTER;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class InheritedShapeRelationTest {
    @Test
    void inheritedGeometryKeepsContainmentAndRoughContactsInBothDirections() {
        var rectangle = new TaggedRectangle(64, 24);
        assertContainment(rectangle, new TaggedRectangle(64, 4));
        assertContainment(rectangle, new WallRectangle(64, 4));
        assertContainment(rectangle, new TaggedCircle(4));
        assertContainment(new Circle(null, new Vector3f(64, 64, 3), new Vector3f(24, 0, 0)),
                new TaggedCircle(4));
        assertContainment(new HorizontalRectangle(rectangle), new TaggedCircle(4));
    }

    @Test
    void registeredSubclassesBlockMovementAndKeepBothCollisionLinks() {
        try (var manager = new GameManager()) {
            var scene = new AbstractEntityScene(new GameWindow(manager)) {
                @Override
                protected void initProcessors() {
                }
            };
            var mover = new TaggedRectangle(64, 24);
            var wall = new WallRectangle(320, 24);
            new StaticEntity(scene, 64, 64, 24, 24, 3, null, mover);
            new StaticEntity(scene, 320, 64, 24, 24, 3, null, wall);
            assertTrue(mover.register());
            assertTrue(wall.register());

            assertFalse(mover.tryMove(256, 0));
            assertEquals(64f, mover.getCenterPosX());

            mover.forceMove(256, 0);
            assertEquals(Set.of(wall), scene.getShapeCollisionSet().get(mover));
            assertEquals(Set.of(mover), scene.getShapeCollisionSet().get(wall));
            assertFalse(wall.register());
            mover.unregister();
            assertTrue(scene.getShapeCollisionSet().isEmpty());
        }
    }

    @Test
    @SuppressWarnings("rawtypes")
    void exactAndRegisteredRulesKeepPriorityOverInheritedRules() {
        var rectangle = new RuleRectangle();
        var circle = new TaggedCircle(4);
        var wall = new WallRectangle(64, 24);
        var judgments = AbstractShape.getSHAPE_RELATION_JUDGES();
        var rectangleKey = ImmutablePair.<Class, Class>of(RuleRectangle.class, WallRectangle.class);
        var circleKey = ImmutablePair.<Class, Class>of(TaggedCircle.class, RuleRectangle.class);
        judgments.put(rectangleKey, (left, right, rough) -> RELATION_COLLIDE);
        judgments.put(circleKey, (left, right, rough) -> RELATION_INNER);
        try {
            assertEquals(RELATION_NO_COLLIDE, AbstractShape.relation(rectangle, wall, true));
            assertEquals(RELATION_OUTER, AbstractShape.relation(rectangle, circle, false));
        } finally {
            judgments.remove(rectangleKey);
            judgments.remove(circleKey);
        }
    }

    @Test
    void nearerParentOverloadWinsOverGeneralInheritedGeometry() {
        var circle = new DecoratedCircle(4) { };
        assertEquals(RELATION_NO_COLLIDE, AbstractShape.relation(new RuleRectangle(), circle, true));
    }

    private static void assertContainment(AbstractShape outer, AbstractShape inner) {
        assertEquals(RELATION_OUTER, outer.relation(inner, false));
        assertEquals(RELATION_INNER, inner.relation(outer, false));
        assertEquals(RELATION_COLLIDE, outer.relation(inner, true));
        assertEquals(RELATION_COLLIDE, inner.relation(outer, true));
    }

    public static final class TaggedRectangle extends HorizontalRectangle {
        private TaggedRectangle(float x, float width) {
            super(null, new Vector3f(x, 64, 3), new Vector3f(width, width, 0));
        }

        public TaggedRectangle(TaggedRectangle source) {
            super(source);
        }
    }

    public static final class WallRectangle extends HorizontalRectangle {
        private WallRectangle(float x, float width) {
            super(null, new Vector3f(x, 64, 3), new Vector3f(width, width, 0));
        }
    }

    public static class DecoratedCircle extends Circle {
        private DecoratedCircle(float diameter) {
            super(null, new Vector3f(64, 64, 3), new Vector3f(diameter, 0, 0));
        }
    }

    public static final class TaggedCircle extends DecoratedCircle {
        private TaggedCircle(float diameter) {
            super(diameter);
        }
    }

    public static final class RuleRectangle extends HorizontalRectangle {
        private RuleRectangle() {
            super(null, new Vector3f(64, 64, 3), new Vector3f(24, 24, 0));
        }

        public ShapeRelation relation(WallRectangle wall, boolean rough) {
            return RELATION_NO_COLLIDE;
        }

        public ShapeRelation relation(DecoratedCircle circle, boolean rough) {
            return RELATION_NO_COLLIDE;
        }
    }
}
