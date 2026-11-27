package com.xenoamess.cyan_potion.coordinate;

import com.xenoamess.cyan_potion.base.GameManager;
import com.xenoamess.cyan_potion.base.GameWindow;
import com.xenoamess.cyan_potion.coordinate.entity.StaticEntity;
import com.xenoamess.cyan_potion.coordinate.physic.ShapeRelation;
import com.xenoamess.cyan_potion.coordinate.physic.shapes.AbstractShape;
import com.xenoamess.cyan_potion.coordinate.physic.shapes.HorizontalRectangle;
import com.xenoamess.cyan_potion.coordinate.physic.shapes.ShapeGroup;
import org.apache.commons.lang3.tuple.ImmutablePair;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static com.xenoamess.cyan_potion.coordinate.physic.ShapeRelation.RELATION_COLLIDE;
import static com.xenoamess.cyan_potion.coordinate.physic.ShapeRelation.RELATION_INNER;
import static com.xenoamess.cyan_potion.coordinate.physic.ShapeRelation.RELATION_NO_COLLIDE;
import static com.xenoamess.cyan_potion.coordinate.physic.ShapeRelation.RELATION_OUTER;
import static com.xenoamess.cyan_potion.coordinate.physic.ShapeRelation.RELATION_UNDEFINED;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class ShapeGroupTest {
    @Test
    void singleAxisMovementTranslatesTheGroupAndItsMembers() {
        var leaf = rectangle(10, 20, 3);
        var mover = group(leaf);

        mover.moveX(140);
        assertEquals(140f, mover.getCenterPosX());
        assertEquals(150f, leaf.getCenterPosX());
        assertEquals(20f, leaf.getCenterPosY());

        mover.moveY(-80);
        assertEquals(-80f, mover.getCenterPosY());
        assertEquals(-60f, leaf.getCenterPosY());
        assertTrue(mover.ifIn(new Vector3f(150, -60, 3)));
        assertFalse(mover.ifIn(new Vector3f(10, 20, 3)));
    }

    @Test
    void aSubclassCanComposeAxesWithoutReenteringItsOwnMove() {
        var leaf = rectangle(-100, 10, 3);
        var nested = group(leaf);
        var mover = new AxisComposedGroup(leaf, nested);

        mover.move(140, -20);

        assertEquals(140f, mover.getCenterPosX());
        assertEquals(-20f, mover.getCenterPosY());
        assertEquals(140f, nested.getCenterPosX());
        assertEquals(-20f, nested.getCenterPosY());
        assertEquals(40f, leaf.getCenterPosX());
        assertEquals(-10f, leaf.getCenterPosY());
    }

    @Test
    void reRegisteringAfterAxisMovementReplacesTheCellsAndCollisionLinks() {
        AbstractEntityScene scene = scene();
        var leaf = rectangle(-300, 10, 3);
        var mover = group(group(leaf));
        var target = rectangle(100, -118, 3);
        new StaticEntity(scene, 0, 0, 20, 20, 0, null, mover);
        new StaticEntity(scene, 100, -118, 20, 20, 0, null, target);
        assertTrue(mover.register());
        assertTrue(target.register());
        var originalCells = mover.getBoxes();

        mover.moveX(400);
        mover.moveY(-128);
        assertFalse(mover.register());

        assertTrue(mover.ifIn(new Vector3f(100, -118, 3)));
        assertFalse(mover.ifIn(new Vector3f(-300, 10, 3)));
        assertTrue(originalCells.stream().noneMatch(scene.getBoxToShapeMap()::containsKey));
        assertEquals(mover.getBoxes(), scene.getBoxToShapeMap().keySet());
        assertEquals(Set.of(target), scene.getShapeCollisionSet().get(mover));
        assertEquals(Set.of(mover), scene.getShapeCollisionSet().get(target));
    }

    @Test
    void nestedGroupsCompareTheirLeavesInEitherOrder() {
        ShapeGroup group = group(group(rectangle(-240, -200, 3)), rectangle(-180, -140, 7));
        HorizontalRectangle matchingLeaf = rectangle(-240, -200, 3);
        assertEquals(RELATION_COLLIDE, matchingLeaf.relation(group, true));
        assertEquals(RELATION_COLLIDE, group.relation(matchingLeaf, false));
        assertEquals(RELATION_COLLIDE, group.relation(group(matchingLeaf), true));
        assertEquals(RELATION_COLLIDE, group(matchingLeaf).relation(group, true));
        assertEquals(RELATION_NO_COLLIDE, group.relation(rectangle(-240, -200, 7), true));
        assertEquals(RELATION_NO_COLLIDE, group.relation(rectangle(-210, -170, 3), true));
    }

    @Test
    @SuppressWarnings("rawtypes")
    void exactOverloadsAndRegisteredJudgesTakePrecedenceOverGroupFallback() {
        TestGroup group = new TestGroup();
        GroupAwareRectangle rectangle = new GroupAwareRectangle();
        assertEquals(RELATION_COLLIDE, AbstractShape.relation(rectangle, group, true));
        assertEquals(RELATION_COLLIDE, AbstractShape.relation(group, rectangle, true));
        assertEquals(RELATION_NO_COLLIDE, AbstractShape.relation(rectangle, group, false));
        assertEquals(RELATION_NO_COLLIDE, group.relation(rectangle, true));

        var key = ImmutablePair.<Class, Class>of(TestGroup.class, GroupAwareRectangle.class);
        var judges = AbstractShape.getSHAPE_RELATION_JUDGES();
        judges.put(key, (left, right, rough) -> RELATION_INNER);
        try {
            assertEquals(RELATION_COLLIDE, AbstractShape.relation(rectangle, group, true));
            assertEquals(RELATION_INNER, AbstractShape.relation(group, rectangle, false));
            assertEquals(RELATION_OUTER, AbstractShape.relation(rectangle, group, false));
            judges.put(key, (left, right, rough) -> RELATION_UNDEFINED);
            assertEquals(RELATION_NO_COLLIDE, AbstractShape.relation(rectangle, group, false));
        } finally {
            judges.remove(key);
        }
    }

    @Test
    void copiesOwnTheirChildrenAndEmptyGroupsHaveNoBoxes() {
        HorizontalRectangle original = rectangle(-240, -200, 3);
        ShapeGroup empty = group(group());
        ShapeGroup live = group(empty, group(original));
        ShapeGroup copy = new ShapeGroup(live);

        assertSame(original, ((ShapeGroup) live.getShapes().get(1)).getShapes().get(0));
        original.move(300, 300);
        live.getShapes().add(rectangle(0, 0, 7));

        assertTrue(empty.getBoxes().isEmpty());
        assertTrue(live.ifIn(new Vector3f(60, 100, 3)));
        assertTrue(live.ifIn(new Vector3f(0, 0, 7)));
        assertEquals(-250f, copy.minX());
        assertEquals(-230f, copy.maxX());
        assertEquals(-210f, copy.minY());
        assertEquals(-190f, copy.maxY());
        assertTrue(copy.ifIn(new Vector3f(-240, -200, 3)));
        assertFalse(copy.ifIn(new Vector3f(60, 100, 3)));
        assertFalse(copy.ifIn(new Vector3f(0, 0, 7)));
    }

    @Test
    void widelySeparatedMembersRegisterMoveAndCollideInTheirOwnCells() {
        AbstractEntityScene scene = scene();
        var left = rectangle(-200_000, -200_000, 3);
        var right = rectangle(200_000, 200_000, 3);
        var fartherRight = rectangle(200_384, 200_256, 3);
        var mover = group(left, group(left), group(right, fartherRight));
        var gap = rectangle(64, 64, 3);
        var obstacle = rectangle(200_128, 200_000, 3);
        new StaticEntity(scene, 0, 0, 20, 20, 3, null, mover);
        new StaticEntity(scene, 64, 64, 20, 20, 3, null, gap);
        new StaticEntity(scene, 200_128, 200_000, 20, 20, 3, null, obstacle);

        assertTrue(mover.register());
        var originalCells = Set.of(left.getBoxes().iterator().next(), right.getBoxes().iterator().next(),
                fartherRight.getBoxes().iterator().next());
        assertEquals(originalCells, scene.getBoxToShapeMap().keySet());
        assertTrue(scene.getBoxToShapeMap().values().stream().allMatch(shapes -> shapes.contains(mover)));
        assertTrue(gap.register());
        assertTrue(gap.canMove(128, 0));
        assertTrue(obstacle.register());
        assertTrue(mover.tryMove(0, 128));
        assertTrue(mover.tryMove(0, -128));
        assertFalse(obstacle.canMove(-128, 0));
        assertFalse(mover.tryMove(128, 0));
        assertEquals(-200_000f, left.getCenterPosX());

        mover.forceMove(128, 0);

        assertEquals(-199_872f, left.getCenterPosX());
        assertTrue(originalCells.stream().noneMatch(scene.getBoxToShapeMap()::containsKey));
        assertTrue(mover.getBoxes().stream()
                .allMatch(cell -> scene.getBoxToShapeMap().getOrDefault(cell, Set.of()).contains(mover)));
        assertEquals(Set.of(obstacle), scene.getShapeCollisionSet().get(mover));
        assertEquals(Set.of(mover), scene.getShapeCollisionSet().get(obstacle));
        mover.unregister();
        assertEquals(Set.of(gap.getBoxes().iterator().next(), obstacle.getBoxes().iterator().next()),
                scene.getBoxToShapeMap().keySet());
        assertTrue(scene.getShapeCollisionSet().isEmpty());
    }

    @Test
    void compactGroupsKeepCustomCollisionsInEitherRegistrationOrder() {
        try (var manager = new GameManager()) {
            var window = new GameWindow(manager);
            for (boolean groupFirst : new boolean[]{true, false}) {
                var scene = new AbstractEntityScene(window) { };
                var group = group(rectangle(-300, 64, 3), rectangle(400, 64, 3));
                var gap = new GroupGapRectangle(64);
                new StaticEntity(scene, 0, 0, 20, 20, 3, null, group);
                new StaticEntity(scene, 64, 64, 20, 20, 3, null, gap);

                assertEquals(RELATION_NO_COLLIDE, group.relation(gap, true));
                if (groupFirst) {
                    assertTrue(group.register());
                    assertFalse(gap.register());
                } else {
                    assertTrue(gap.register());
                    assertFalse(group.register());
                }
                assertFalse(group.register());
                assertEquals(Set.of(group), scene.getShapeCollisionSet().get(gap));
                assertEquals(Set.of(gap), scene.getShapeCollisionSet().get(group));
            }
        }
    }

    @Test
    void groupMovementUsesTheNeighborCollisionOverloadInItsProjectedCells() {
        try (var manager = new GameManager()) {
            var scene = new AbstractEntityScene(new GameWindow(manager)) { };
            var group = group(rectangle(-300, 64, 3), rectangle(400, 64, 3));
            var gap = new GroupGapRectangle(576);
            new StaticEntity(scene, 0, 0, 20, 20, 3, null, group);
            new StaticEntity(scene, 576, 64, 20, 20, 3, null, gap);
            assertTrue(group.register());
            assertTrue(gap.register());

            assertFalse(group.canMove(256, 0));
            assertFalse(group.tryMove(256, 0));
            assertEquals(0f, group.getCenterPosX());
            assertTrue(scene.getShapeCollisionSet().isEmpty());

            group.forceMove(256, 0);
            assertEquals(256f, group.getCenterPosX());
            assertEquals(Set.of(group), scene.getShapeCollisionSet().get(gap));
            assertEquals(Set.of(gap), scene.getShapeCollisionSet().get(group));

            group.unregister();
            assertEquals(gap.getBoxes(), scene.getBoxToShapeMap().keySet());
            assertTrue(scene.getShapeCollisionSet().isEmpty());
        }
    }

    @Test
    @SuppressWarnings("rawtypes")
    void groupRegistrationUsesTheCurrentRuleForTwoBuiltInShapes() {
        try (var manager = new GameManager()) {
            var scene = new AbstractEntityScene(new GameWindow(manager)) { };
            var group = group(rectangle(-300, 64, 3), rectangle(400, 64, 3));
            var gap = rectangle(64, 64, 3);
            new StaticEntity(scene, 0, 0, 20, 20, 3, null, group);
            new StaticEntity(scene, 64, 64, 20, 20, 3, null, gap);
            assertTrue(gap.register());
            assertTrue(group.register());

            var judges = AbstractShape.getSHAPE_RELATION_JUDGES();
            var key = ImmutablePair.<Class, Class>of(ShapeGroup.class, HorizontalRectangle.class);
            judges.put(key, (first, second, rough) -> RELATION_COLLIDE);
            try {
                assertFalse(group.register());
                assertEquals(Set.of(group), scene.getShapeCollisionSet().get(gap));
                assertEquals(Set.of(gap), scene.getShapeCollisionSet().get(group));
            } finally {
                judges.remove(key);
            }

            assertTrue(group.register());
            assertTrue(scene.getShapeCollisionSet().isEmpty());
        }
    }

    @Test
    void oversizedMemberStillFailsWithoutDiscardingInstalledGroupCells() {
        AbstractEntityScene scene = scene();
        var member = rectangle(64, 64, 3);
        var group = group(member);
        new StaticEntity(scene, 0, 0, 20, 20, 3, null, group);
        assertTrue(group.register());
        var originalCells = Set.copyOf(scene.getBoxToShapeMap().keySet());

        member.getSize().set(400_000, 400_000, 0);

        assertThrows(IllegalArgumentException.class, group::register);
        assertEquals(originalCells, scene.getBoxToShapeMap().keySet());
        assertTrue(group.isRegistered());
    }

    @Test
    void compoundMovementUpdatesItsChildrenAndTheRegisteredIndex() {
        AbstractEntityScene scene = scene();
        ShapeGroup mover = group(group(rectangle(-300, 10, 3)), rectangle(100, 10, 7));
        HorizontalRectangle barrier = rectangle(200, 10, 3);
        new StaticEntity(scene, 0, 0, 20, 20, 0, null, mover);
        new StaticEntity(scene, 200, 10, 20, 20, 3, null, barrier);
        assertTrue(mover.register());
        assertTrue(barrier.register());
        var originalBoxes = Set.copyOf(scene.getBoxToShapeMap().keySet());

        assertFalse(barrier.canMove(-500, 0));
        assertFalse(mover.canMove(500, 0));
        assertFalse(mover.tryMove(500, 0));
        assertTrue(mover.ifIn(new Vector3f(-300, 10, 3)));
        assertEquals(originalBoxes, scene.getBoxToShapeMap().keySet());

        assertTrue(mover.tryMove(200, -20));
        assertTrue(mover.ifIn(new Vector3f(-100, -10, 3)));
        assertTrue(mover.ifIn(new Vector3f(300, -10, 7)));
        assertFalse(mover.ifIn(new Vector3f(-300, 10, 3)));
        assertTrue(mover.getBoxes().stream().allMatch(box -> scene.getBoxToShapeMap().get(box).contains(mover)));

        mover.forceMove(300, 20);
        assertTrue(mover.ifIn(new Vector3f(200, 10, 3)));
        assertTrue(scene.getShapeCollisionSet().get(mover).contains(barrier));
        assertTrue(scene.getShapeCollisionSet().get(barrier).contains(mover));
        mover.unregister();
        assertEquals(barrier.getBoxes(), scene.getBoxToShapeMap().keySet());
        assertTrue(scene.getShapeCollisionSet().isEmpty());
    }

    @Test
    void sharedDescendantMovesOnceAndStaysInItsProjectedBoxes() {
        AbstractEntityScene scene = scene();
        HorizontalRectangle shared = rectangle(-300, 10, 3);
        ShapeGroup mover = group(shared, group(group(shared)));
        new StaticEntity(scene, 0, 0, 20, 20, 0, null, mover);
        assertTrue(mover.register());

        assertTrue(mover.tryMove(300, 200));
        assertEquals(0f, shared.getCenterPosX());
        assertEquals(210f, shared.getCenterPosY());
        assertEquals(mover.getBoxes(), scene.getBoxToShapeMap().keySet());

        mover.forceMove(300, -200);
        assertEquals(300f, shared.getCenterPosX());
        assertEquals(10f, shared.getCenterPosY());
        assertEquals(mover.getBoxes(), scene.getBoxToShapeMap().keySet());
    }

    private static AbstractEntityScene scene() {
        return new AbstractEntityScene(new GameWindow(new GameManager())) {
            @Override
            protected void initProcessors() {
            }
        };
    }

    private static ShapeGroup group(AbstractShape... shapes) {
        return new ShapeGroup(null, new Vector3f(), new Vector3f(), List.of(shapes));
    }

    private static HorizontalRectangle rectangle(float x, float y, float plane) {
        return new HorizontalRectangle(null, new Vector3f(x, y, plane), new Vector3f(20, 20, 0));
    }

    public static final class TestGroup extends ShapeGroup {
        private TestGroup() {
            super(null, new Vector3f(), new Vector3f(), List.of());
        }
    }

    private static final class AxisComposedGroup extends ShapeGroup {
        private AxisComposedGroup(AbstractShape... shapes) {
            super(null, new Vector3f(), new Vector3f(), List.of(shapes));
        }

        @Override
        public void move(float movementX, float movementY) {
            moveX(movementX);
            moveY(movementY);
        }
    }

    public static final class GroupAwareRectangle extends HorizontalRectangle {
        private GroupAwareRectangle() {
            super(null, new Vector3f(), new Vector3f(20, 20, 0));
        }

        public ShapeRelation relation(TestGroup group, boolean rough) {
            return rough ? RELATION_COLLIDE : RELATION_UNDEFINED;
        }
    }

    public static final class GroupGapRectangle extends HorizontalRectangle {
        private GroupGapRectangle(float x) {
            super(null, new Vector3f(x, 64, 3), new Vector3f(20, 20, 0));
        }

        public ShapeRelation relation(ShapeGroup group, boolean rough) {
            return RELATION_COLLIDE;
        }
    }
}
