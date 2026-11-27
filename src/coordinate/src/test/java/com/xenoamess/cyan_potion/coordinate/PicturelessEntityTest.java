package com.xenoamess.cyan_potion.coordinate;

import com.xenoamess.cyan_potion.base.GameManager;
import com.xenoamess.cyan_potion.base.GameWindow;
import com.xenoamess.cyan_potion.base.render.Bindable;
import com.xenoamess.cyan_potion.base.visual.AbstractPictureInterface;
import com.xenoamess.cyan_potion.base.visual.Picture;
import com.xenoamess.cyan_potion.coordinate.entity.AbstractDynamicEntity;
import com.xenoamess.cyan_potion.coordinate.entity.StaticEntity;
import com.xenoamess.cyan_potion.coordinate.physic.shapes.AbstractShape;
import com.xenoamess.cyan_potion.coordinate.physic.shapes.HorizontalRectangle;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PicturelessEntityTest {
    @Test
    void tryMoveWithoutAPicturePreservesCollisionRulesAndMovesTheIndex() {
        try (GameManager manager = new GameManager()) {
            var scene = scene(manager);
            var shape = collider(10);
            var mover = mover(scene, shape);
            var barrier = new StaticEntity(scene, 300, 0, 24, 24, 0, null, collider(300));
            barrier.registerShape();
            mover.setPicture(null);

            assertFalse(mover.tryMove(290, 0));
            assertEquals(10f, mover.getCenterPosX());
            assertEquals(10f, shape.getCenterPosX());

            var previousBoxes = shape.getBoxes();
            assertAll(
                    () -> assertTrue(mover.tryMove(130, 0)),
                    () -> assertEquals(140f, mover.getCenterPosX()),
                    () -> assertEquals(140f, shape.getCenterPosX()),
                    () -> assertFalse(previousBoxes.equals(shape.getBoxes())),
                    () -> assertTrue(shape.getBoxes().stream()
                            .allMatch(box -> scene.getBoxToShapeMap().get(box).contains(shape))));
        }
    }

    @Test
    void forcedMoveWithoutAPictureKeepsGeometryReadyForTheNextPicture() {
        try (GameManager manager = new GameManager()) {
            var scene = scene(manager);
            var shape = collider(10);
            var mover = mover(scene, shape);
            mover.setPicture(null);

            assertAll(
                    () -> mover.forceMove(-130, 50),
                    () -> assertEquals(-120f, mover.getCenterPosX()),
                    () -> assertEquals(50f, mover.getCenterPosY()),
                    () -> assertEquals(-120f, shape.getCenterPosX()),
                    () -> assertEquals(50f, shape.getCenterPosY()));

            var replacement = new Picture();
            mover.setPicture(replacement);
            assertEquals(-120f, replacement.getCenterPosX());
            assertEquals(50f, replacement.getCenterPosY());
            mover.forceMove(5, -10);
            assertEquals(-115f, replacement.getCenterPosX());
            assertEquals(40f, replacement.getCenterPosY());
        }
    }

    @Test
    void constructorAllowsAnEntityToDeclineTheInitialPicture() {
        try (var manager = new GameManager()) {
            var scene = scene(manager);
            var shape = collider(10);
            var entity = new StaticEntity(scene, 10, 0, 24, 24, 0, null, shape) {
                @Override
                public void setPicture(AbstractPictureInterface picture) {
                    super.setPicture(null);
                }
            };

            entity.registerShape();
            entity.draw(scene);
            assertNull(entity.getPicture());
            assertSame(entity, shape.getEntity());
            assertTrue(shape.isRegistered());
        }
    }

    @Test
    void constructorBindsThePictureAfterInstallingTheShapeAndSynchronizesAnOverride() {
        try (var manager = new GameManager()) {
            var scene = scene(manager);
            var shape = collider(10);
            Bindable bindable = sampler -> { };
            var entity = new StaticEntity(scene, 10, 64, 24, 32, 3, bindable, shape) {
                @Override
                public void setShape(AbstractShape shape) {
                    assertNull(((Picture) getPicture()).getBindable());
                    super.setShape(shape);
                }

                @Override
                public void setPicture(AbstractPictureInterface picture) {
                    var replacement = new Picture(((Picture) picture).getBindable());
                    super.setPicture(replacement);
                    replacement.setLeftTopPosX(-100);
                }
            };

            var picture = (Picture) entity.getPicture();
            assertSame(entity, shape.getEntity());
            assertSame(bindable, picture.getBindable());
            assertEquals(10f, picture.getCenterPosX());
            assertEquals(64f, picture.getCenterPosY());
            assertEquals(24f, picture.getWidth());
            assertEquals(32f, picture.getHeight());
        }
    }

    private static AbstractEntityScene scene(GameManager manager) {
        return new AbstractEntityScene(new GameWindow(manager)) {
            @Override
            protected void initProcessors() {
            }
        };
    }

    private static AbstractDynamicEntity mover(AbstractEntityScene scene, HorizontalRectangle shape) {
        var entity = new AbstractDynamicEntity(scene, 10, 0, 24, 24, 0, null, shape) {
            @Override
            public void update() {
            }
        };
        entity.registerShape();
        return entity;
    }

    private static HorizontalRectangle collider(float x) {
        return new HorizontalRectangle(null, new Vector3f(x, 0, 0), new Vector3f(24, 24, 0));
    }
}
