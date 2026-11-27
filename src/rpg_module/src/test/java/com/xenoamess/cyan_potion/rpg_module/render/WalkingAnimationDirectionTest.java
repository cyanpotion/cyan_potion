package com.xenoamess.cyan_potion.rpg_module.render;

import com.xenoamess.cyan_potion.base.GameManager;
import com.xenoamess.cyan_potion.base.GameWindow;
import com.xenoamess.cyan_potion.base.memory.ResourceInfo;
import com.xenoamess.cyan_potion.base.render.Texture;
import com.xenoamess.cyan_potion.base.setting_file.GameSettings;
import com.xenoamess.cyan_potion.base.visual.AbstractPictureInterface;
import com.xenoamess.cyan_potion.base.visual.Picture;
import com.xenoamess.cyan_potion.coordinate.AbstractEntityScene;
import com.xenoamess.cyan_potion.coordinate.physic.shapes.AbstractShape;
import com.xenoamess.cyan_potion.rpg_module.units.Unit;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class WalkingAnimationDirectionTest {
    @Test
    void usesTheStartingFacingWhenTheFirstStepIsDiagonal() {
        try (GameManager manager = createManager()) {
            var downward = walkingUnit(manager, 180);
            step(downward.getUnit(), 1, 1);
            assertEquals(135, downward.getUnit().getFaceDir());
            assertEquals(1, downward.getUnit().getCenterPosX());
            assertEquals(1, downward.getUnit().getCenterPosY());
            var picture = assertDirection(manager, downward, 180);
            Texture tile = assertInstanceOf(Texture.class, assertInstanceOf(Picture.class, picture).getBindable());
            assertEquals("0", tile.getResourceInfo().getValues()[1]);

            var leftward = walkingUnit(manager, 270);
            step(leftward.getUnit(), 1, 1);
            assertDirection(manager, leftward, 270);
        }
    }

    @Test
    void keepsAStandingTurnAndStillPrefersAnExactDiagonalTrack() {
        try (GameManager manager = createManager()) {
            var animation = walkingUnit(manager, 180);
            Unit unit = animation.getUnit();
            unit.setFaceDir(270);
            unit.update();
            assertEquals(1, animation.getIndex());
            assertDirection(manager, animation, 270);

            step(unit, 1, 1);
            assertDirection(manager, animation, 270);

            List<AbstractPictureInterface> diagonalFrames = List.of(new Picture(), new Picture(), new Picture());
            animation.getFaceDirFrameMap().put(135, diagonalFrames);
            unit.update();
            assertDirection(manager, animation, 135);

            step(unit, -1, 1);
            assertEquals(225, unit.getFaceDir());
            assertDirection(manager, animation, 135);
        }
    }

    private static GameManager createManager() {
        GameManager manager = new GameManager();
        manager.getDataCenter().setGameSettings(new GameSettings(null));
        manager.setTimeToLastUpdate(0.125);
        WalkingAnimation4DirsResource.PUT_WALKING_ANIMATION_4_DIRS_RESOURCE_LOADERS.apply(manager);
        return manager;
    }

    private static WalkingAnimation4Dirs walkingUnit(GameManager manager, int faceDir) {
        Path resources = Files.isDirectory(Path.of("resources")) ? Path.of("resources") : Path.of("../../resources");
        Path atlas = resources.resolve("www/img/characters/r2c_male_test.png");
        assertTrue(Files.isRegularFile(atlas));
        var scene = new AbstractEntityScene(new GameWindow(manager)) {
            @Override
            protected void initProcessors() {
            }
        };
        var unit = new Unit(scene, 0, 0, 4, 4, 0, null, (AbstractShape) null);
        unit.setFaceDir(faceDir);
        unit.loadWalkingAnimations(ResourceInfo.of(WalkingAnimation4DirsResource.class, TextureUtils.STRING_CHARACTER,
                atlas.toUri().toString(), "0"), manager.getResourceManager());
        return assertInstanceOf(WalkingAnimation4Dirs.class, unit.getPicture());
    }

    private static void step(Unit unit, float x, float y) {
        unit.setMovement(x, y);
        unit.update();
    }

    private static AbstractPictureInterface assertDirection(GameManager manager, WalkingAnimation4Dirs animation,
                                                            int facing) {
        var selected = animation.getCurrentPicture(manager);
        assertSame(animation.getFaceDirFrameMap().get(facing).get(animation.getIndex()), selected);
        return selected;
    }
}
