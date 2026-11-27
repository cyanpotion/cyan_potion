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

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class WalkingAnimationDirectionTest {
    @Test
    void exposesTheCompletePlaybackCycleForTheBuiltInCharacter() {
        try (GameManager manager = createManager()) {
            manager.setTimeToLastUpdate(0.25);
            var animation = walkingUnit(manager, 180, 0);
            var middleFrame = animation.getCurrentPicture(manager);
            assertEquals(4, animation.getFrameNum());

            int[] expectedFrames = {0, 1, 2, 1};
            for (int index = 0; index < expectedFrames.length; index++) {
                Picture frame = assertInstanceOf(Picture.class, animation.getFrame(index));
                Texture texture = assertInstanceOf(Texture.class, frame.getBindable());
                assertArrayEquals(new String[]{"0", Integer.toString(expectedFrames[index])},
                        texture.getResourceInfo().getValues());
            }

            var unit = animation.getUnit();
            for (int position = 1; position <= animation.getFrameNum(); position++) {
                step(unit, 0, 1);
                assertSame(animation.getFrame(position % animation.getFrameNum()), animation.getCurrentPicture(manager));
            }
            assertSame(middleFrame, animation.getFrame(3));
            assertThrows(IndexOutOfBoundsException.class, () -> animation.getFrame(-1));
            assertThrows(IndexOutOfBoundsException.class, () -> animation.getFrame(animation.getFrameNum()));

            List<AbstractPictureInterface> customFrames = List.of(new Picture(), new Picture(), new Picture(),
                    new Picture());
            animation.getFaceDirFrameMap().put(135, customFrames);
            step(unit, 1, 1);
            assertSame(customFrames.get(3), animation.getFrame(3));
        }
    }

    @Test
    void usesTheStartingFacingWhenTheFirstStepIsDiagonal() {
        try (GameManager manager = createManager()) {
            var downward = walkingUnit(manager, 180, 0);
            step(downward.getUnit(), 1, 1);
            assertEquals(135, downward.getUnit().getFaceDir());
            assertEquals(1, downward.getUnit().getCenterPosX());
            assertEquals(1, downward.getUnit().getCenterPosY());
            var picture = assertDirection(manager, downward, 180);
            Texture tile = assertInstanceOf(Texture.class, assertInstanceOf(Picture.class, picture).getBindable());
            assertEquals("0", tile.getResourceInfo().getValues()[1]);

            var leftward = walkingUnit(manager, 270, 0);
            step(leftward.getUnit(), 1, 1);
            assertDirection(manager, leftward, 270);
        }
    }

    @Test
    void keepsAStandingTurnAndStillPrefersAnExactDiagonalTrack() {
        try (GameManager manager = createManager()) {
            var animation = walkingUnit(manager, 180, 0);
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

    @Test
    void preparesOnlyTheRequestedCharactersFrames() {
        try (GameManager manager = createManager()) {
            var resources = manager.getResourceManager();
            var lastCharacter = walkingUnit(manager, 180, 7);
            Texture lastCharacterFrame = currentTexture(manager, lastCharacter);
            assertArrayEquals(new String[]{"7", "1"}, lastCharacterFrame.getResourceInfo().getValues());
            var registeredTextures = resources.getDefaultResourcesURIMap().get(Texture.class);
            assertEquals(12, registeredTextures.size(), "registered textures after one character");

            assertSame(lastCharacterFrame, currentTexture(manager, walkingUnit(manager, 180, 7)));
            assertEquals(12, registeredTextures.size());
            Texture anotherCharacterFrame = currentTexture(manager, walkingUnit(manager, 180, 2));
            assertArrayEquals(new String[]{"2", "1"}, anotherCharacterFrame.getResourceInfo().getValues());
            assertEquals(24, registeredTextures.size());

            var allCharacters = TextureUtils.getWalkingTextures(resources, lastCharacterFrame.getResourceInfo().getFileString());
            assertEquals(8, allCharacters.size());
            assertTrue(allCharacters.stream().allMatch(frames -> frames.size() == 12));
            assertSame(lastCharacterFrame, allCharacters.get(7).get(1));
            assertSame(anotherCharacterFrame, allCharacters.get(2).get(1));
            assertEquals(96, registeredTextures.size());
        }
    }

    private static Texture currentTexture(GameManager manager, WalkingAnimation4Dirs animation) {
        Picture picture = assertInstanceOf(Picture.class, animation.getCurrentPicture(manager));
        return assertInstanceOf(Texture.class, picture.getBindable());
    }

    private static GameManager createManager() {
        GameManager manager = new GameManager();
        manager.getDataCenter().setGameSettings(new GameSettings(null));
        manager.setTimeToLastUpdate(0.125);
        WalkingAnimation4DirsResource.PUT_WALKING_ANIMATION_4_DIRS_RESOURCE_LOADERS.apply(manager);
        return manager;
    }

    private static WalkingAnimation4Dirs walkingUnit(GameManager manager, int faceDir, int characterIndex) {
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
                atlas.toUri().toString(), Integer.toString(characterIndex)), manager.getResourceManager());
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
