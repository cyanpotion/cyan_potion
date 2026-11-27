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
}
