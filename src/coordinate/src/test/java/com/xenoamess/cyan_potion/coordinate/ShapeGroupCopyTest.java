package com.xenoamess.cyan_potion.coordinate;

import com.xenoamess.cyan_potion.base.GameManager;
import com.xenoamess.cyan_potion.base.GameWindow;
import com.xenoamess.cyan_potion.coordinate.entity.StaticEntity;
import com.xenoamess.cyan_potion.coordinate.physic.shapes.AbstractShape;
import com.xenoamess.cyan_potion.coordinate.physic.shapes.HorizontalRectangle;
import com.xenoamess.cyan_potion.coordinate.physic.shapes.ShapeGroup;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ShapeGroupCopyTest {
    @Test
    void copiesPreserveSharedMembersAndGroupsWithoutMergingEqualShapes() {
        var shared = rectangle(64);
        var equalButDistinct = rectangle(64);
        var branch = group(shared);
        var original = group(branch, group(shared, branch), shared, equalButDistinct);

        var copy = (ShapeGroup) original.copy();
        var branchCopy = (ShapeGroup) copy.getShapes().get(0);
        var overlappingBranchCopy = (ShapeGroup) copy.getShapes().get(1);
        var sharedCopy = branchCopy.getShapes().get(0);
        var independentCopy = copy.getShapes().get(3);

        assertNotSame(shared, sharedCopy);
        assertSame(sharedCopy, overlappingBranchCopy.getShapes().get(0));
        assertSame(branchCopy, overlappingBranchCopy.getShapes().get(1));
        assertSame(sharedCopy, copy.getShapes().get(2));
        assertEquals(sharedCopy, independentCopy);
        assertNotSame(sharedCopy, independentCopy);

        sharedCopy.moveX(32);
        assertEquals(96f, copy.getShapes().get(2).getCenterPosX());
        assertEquals(64f, independentCopy.getCenterPosX());
        assertEquals(64f, shared.getCenterPosX());
    }

    @Test
    void movementPreviewCopiesASharedShapeOnceAndStillDetectsItsCollision() {
        try (var manager = new GameManager()) {
            var scene = new AbstractEntityScene(new GameWindow(manager)) {
                @Override
                protected void initProcessors() {
                }
            };
            var shared = new CopyTrackingRectangle();
            var mover = group(group(shared), shared);
            var target = rectangle(320);
            new StaticEntity(scene, 64, 64, 24, 24, 0, null, mover).registerShape();
            new StaticEntity(scene, 320, 64, 24, 24, 0, null, target).registerShape();

            assertFalse(mover.tryMove(256, 0));
            assertEquals(1, shared.copies);
            assertEquals(64f, shared.getCenterPosX());

            mover.forceMove(256, 0);
            assertEquals(2, shared.copies);
            assertEquals(320f, shared.getCenterPosX());
            assertEquals(Set.of(target), scene.getShapeCollisionSet().get(mover));
            assertEquals(Set.of(mover), scene.getShapeCollisionSet().get(target));
            assertTrue(mover.tryMove(-256, 0));
            assertEquals(64f, shared.getCenterPosX());
        }
    }

    @Test
    void sharedCustomGroupsKeepTheirOwnCopyEntryPoint() {
        var custom = new CopyTrackingGroup();

        var copy = new ShapeGroup(group(custom, group(custom)));
        var first = assertInstanceOf(CopyTrackingGroup.class, copy.getShapes().get(0));
        var otherPath = (ShapeGroup) copy.getShapes().get(1);

        assertEquals(1, custom.copies);
        assertNotSame(custom, first);
        assertSame(first, otherPath.getShapes().get(0));
        assertNotSame(custom.getShapes().get(0), first.getShapes().get(0));
    }

    private static ShapeGroup group(AbstractShape... shapes) {
        return new ShapeGroup(null, new Vector3f(), new Vector3f(), List.of(shapes));
    }

    private static HorizontalRectangle rectangle(float x) {
        return new HorizontalRectangle(null, new Vector3f(x, 64, 0), new Vector3f(24, 24, 0));
    }

    private static final class CopyTrackingRectangle extends HorizontalRectangle {
        private int copies;

        private CopyTrackingRectangle() {
            super(rectangle(64));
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

    private static final class CopyTrackingGroup extends ShapeGroup {
        private int copies;

        private CopyTrackingGroup() {
            super(null, new Vector3f(), new Vector3f(), List.of(rectangle(64)));
        }

        private CopyTrackingGroup(CopyTrackingGroup source) {
            super(source);
        }

        @Override
        public CopyTrackingGroup copy() {
            copies++;
            return new CopyTrackingGroup(this);
        }
    }
}
