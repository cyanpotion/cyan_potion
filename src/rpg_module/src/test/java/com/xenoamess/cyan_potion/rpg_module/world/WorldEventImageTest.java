package com.xenoamess.cyan_potion.rpg_module.world;

import com.xenoamess.cyan_potion.base.GameManager;
import com.xenoamess.cyan_potion.base.GameWindow;
import com.xenoamess.cyan_potion.base.render.Bindable;
import com.xenoamess.cyan_potion.base.render.Model;
import com.xenoamess.cyan_potion.base.render.Texture;
import com.xenoamess.cyan_potion.base.setting_file.GameSettings;
import com.xenoamess.cyan_potion.base.visual.Picture;
import com.xenoamess.cyan_potion.rpg_module.event_unit.EventUnit;
import com.xenoamess.cyan_potion.rpg_module.render.TextureUtils;
import org.joml.Vector4fc;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class WorldEventImageTest {
    @TempDir
    Path root;

    @Test
    void anEventWithoutAnImageStillLoadsAndBlocksItsTile() throws IOException {
        writeMap("""
                {"id":1,"x":2,"y":0,"pages":[{"priorityType":1,
                 "list":[{"code":108,"indent":0,"parameters":["Invisible event"]}]}]}
                """);
        try (GameManager manager = new GameManager()) {
            World world = loadWorld(manager);
            EventUnit event = world.getGameMap().getEventUnits().get(0);

            assertNull(picture(event).getBindable());
            assertEquals(108, event.getEventPages().get(0).getPageJson().list.get(0).code);
            assertTrue(event.getShape().isRegistered());
            assertFalse(world.getPlayer().canMove(64, 0));
            assertDoesNotThrow(() -> event.draw(world));
        }
    }

    @Test
    void emptyMissingAndNullPageListsHaveTheSameEventBehavior() throws IOException {
        writeMap("""
                {"id":1,"x":2,"y":0,"pages":[]},
                {"id":2,"x":3,"y":0},
                {"id":3,"x":4,"y":0,"pages":null},
                {"id":4,"x":0,"y":2,"pages":[{"through":true,
                    "list":[{"code":108,"indent":0,"parameters":["Ordinary page"]}]}]}
                """);
        try (GameManager manager = new GameManager()) {
            World world = loadWorld(manager);
            var events = world.getGameMap().getEventUnits();
            assertEquals(4, events.size());
            for (int index = 0; index < 3; index++) {
                EventUnit event = events.get(index);
                assertEmptyPageEvent(event);
                assertDoesNotThrow(() -> event.draw(world));
                assertFalse(world.getPlayer().canMove((index + 2) * 32, 0));
            }
            assertNotSame(events.get(1).getEventUnitJson().pages, events.get(2).getEventUnitJson().pages);

            EventUnit ordinaryEvent = events.get(3);
            assertEquals(108, ordinaryEvent.getEventPages().get(0).getPageJson().list.get(0).code);
            assertTrue(world.getPlayer().canMove(0, 64));
        }
    }

    private static void assertEmptyPageEvent(EventUnit event) {
        assertTrue(event.getEventUnitJson().pages.isEmpty());
        assertTrue(event.getEventPages().isEmpty());
        assertNull(picture(event).getBindable());
        assertTrue(event.getShape().isRegistered());
    }

    @Test
    void absentAndEmptyCharacterNamesUseNoTextureWhileNamedImagesStillSelectTheirFrame() throws IOException {
        writeMap("""
                {"id":1,"x":2,"y":0,"pages":[{"image":{"tileId":0}}]},
                {"id":2,"x":3,"y":0,"pages":[{"image":{"characterName":""}}]},
                {"id":3,"x":4,"y":0,"pages":[{"image":{"characterName":"r2c_male_test",
                 "characterIndex":0,"direction":6,"pattern":1}}]}
                """);
        copyTestCharacterImage();
        try (GameManager manager = new GameManager()) {
            World world = loadWorld(manager);
            var events = world.getGameMap().getEventUnits();

            assertEquals(3, events.size());
            assertNull(picture(events.get(0)).getBindable());
            assertNull(picture(events.get(1)).getBindable());
            Texture tile = assertInstanceOf(Texture.class, picture(events.get(2)).getBindable());
            assertTrue(tile.getResourceInfo().getFileObject().exists());
            assertEquals("0", tile.getResourceInfo().getValues()[0]);
            assertEquals("7", tile.getResourceInfo().getValues()[1]);
        }
    }

    @Test
    void namedImagesDefaultTheirMissingDirectionAndPatternIndependently() throws IOException {
        writeMap("""
                {"id":1,"x":1,"y":1,"pages":[{"image":{"characterName":"r2c_male_test"}}]},
                {"id":2,"x":2,"y":1,"pages":[{"image":{"characterName":"r2c_male_test","direction":8}}]},
                {"id":3,"x":3,"y":1,"pages":[{"image":{"characterName":"r2c_male_test","pattern":0}}]},
                {"id":4,"x":4,"y":1,"pages":[{"image":{"characterName":"r2c_male_test","direction":null,"pattern":null}}]},
                {"id":5,"x":5,"y":1,"pages":[{"image":{"characterName":"r2c_male_test","direction":8,"pattern":0}}]}
                """);
        copyTestCharacterImage();

        try (GameManager manager = new GameManager()) {
            List<Texture> draws = new ArrayList<>();
            World world = loadWorld(recordingWindow(manager, draws));
            world.getPlayer().setPicture(new Picture());

            world.draw();

            assertEquals(List.of("1", "10", "0", "1", "9"), drawnFrames(draws));
            assertSame(draws.get(0), draws.get(3));
        }
    }

    @Test
    void eventPicturesUseTheMiddleColumnForTheFourthStep() throws IOException {
        writeMap("""
                {"id":1,"x":1,"y":1,"pages":[{"image":{"characterName":"r2c_male_test","direction":2,"pattern":3}}]},
                {"id":2,"x":2,"y":1,"pages":[{"image":{"characterName":"r2c_male_test","direction":6,"pattern":3}}]},
                {"id":3,"x":3,"y":1,"pages":[{"image":{"characterName":"r2c_male_test","direction":8,"pattern":3}}]},
                {"id":4,"x":4,"y":1,"pages":[{"image":{"characterName":"r2c_male_test","direction":4,"pattern":7}}]},
                {"id":5,"x":5,"y":1,"pages":[{"image":{"characterName":"r2c_male_test","direction":2,"pattern":1}}]}
                """);
        copyTestCharacterImage();

        try (GameManager manager = new GameManager()) {
            List<Texture> draws = new ArrayList<>();
            World world = loadWorld(recordingWindow(manager, draws));
            world.getPlayer().setPicture(new Picture());

            world.draw();

            assertEquals(List.of("1", "7", "10", "4", "1"), drawnFrames(draws));
            assertSame(draws.get(0), draws.get(4));
        }
    }

    @Test
    void eventPriorityOrdersImagesRelativeToThePlayerAfterLoadingAndReloadingTheMap() throws IOException {
        writeMap("""
                {"id":1,"x":2,"y":0,"pages":[{"priorityType":2,
                    "image":{"characterName":"r2c_male_test","direction":8,"pattern":2}}]},
                {"id":2,"x":1,"y":0,"pages":[{"priorityType":1,
                    "image":{"characterName":"r2c_male_test","direction":4,"pattern":0}}]},
                {"id":3,"x":0,"y":1,"pages":[{"priorityType":0,
                    "image":{"characterName":"r2c_male_test","direction":2,"pattern":0}}]},
                {"id":4,"x":1,"y":1,"pages":[{
                    "image":{"characterName":"r2c_male_test","direction":4,"pattern":2}}]},
                {"id":5,"x":2,"y":1,"pages":[{"priorityType":null,
                    "image":{"characterName":"r2c_male_test","direction":6,"pattern":0}}]}
                """);
        copyTestCharacterImage();

        try (GameManager manager = new GameManager()) {
            List<Texture> draws = new ArrayList<>();
            World world = loadWorld(recordingWindow(manager, draws));
            Texture playerFrame = manager.getResourceManager().fetchResource(Texture.class,
                    TextureUtils.STRING_CHARACTER, root.resolve("www/img/characters/r2c_male_test.png").toUri().toString(),
                    "0", "1");
            world.getPlayer().setPicture(new Picture(playerFrame));

            world.draw();
            List<String> initialFrames = drawnFrames(draws);
            world.loadGameMap(world.getGameMap());
            draws.clear();
            world.draw();

            assertAll(
                    () -> assertEquals(List.of("0", "3", "5", "6", "1", "11"), initialFrames),
                    () -> assertEquals(List.of("0", "1", "3", "5", "6", "11"), drawnFrames(draws)));
        }
    }

    @Test
    void tileImagesUseTheTilesetOfTheEventsOwnMap() throws IOException {
        writeMap("""
                {"id":1,"x":2,"y":0,"pages":[{"image":{"tileId":1}}]}
                """);
        Path data = root.resolve("www/data");
        Files.writeString(data.resolve("MapInfos.json"), """
                [null,{"id":1,"name":"First"},{"id":2,"name":"Second"}]
                """);
        Files.writeString(data.resolve("Tilesets.json"), """
                [null,{"id":1,"tilesetNames":["","","","","","first","","",""]},
                      {"id":2,"tilesetNames":["","","","","","second","","",""]}]
                """);
        writeMap(data.resolve("Map002.json"), 2, """
                {"id":1,"x":2,"y":0,"pages":[{"through":true,"image":{"tileId":1,"characterName":"unused"}}]},
                {"id":2,"x":4,"y":0,"pages":[{"image":{"tileId":1023}}]}
                """);
        writeTileset("first", 0xff408020);
        writeTileset("second", 0xff6040c0);

        try (GameManager manager = new GameManager()) {
            List<Texture> draws = new ArrayList<>();
            World world = loadWorld(recordingWindow(manager, draws));
            world.getPlayer().setPicture(new Picture());
            Texture firstTile = world.getGameMap().getGameTileset().getGameTilesetTextureByID(1);
            var secondMap = world.getRpgModuleDataCenter().getGameMaps().get(2);
            Texture secondTile = secondMap.getGameTileset().getGameTilesetTextureByID(1);
            assertNotNull(firstTile);
            assertNotNull(secondTile);
            assertNotSame(firstTile, secondTile);

            world.draw();
            assertAll(
                    () -> assertSame(firstTile, picture(world.getGameMap().getEventUnits().get(0)).getBindable()),
                    () -> assertEquals(List.of(firstTile), draws),
                    () -> assertFalse(world.getPlayer().canMove(64, 0)));

            world.loadGameMap(secondMap);
            assertSame(secondTile, picture(secondMap.getEventUnits().get(0)).getBindable());
            assertNull(picture(secondMap.getEventUnits().get(1)).getBindable());
            assertTrue(world.getPlayer().canMove(64, 0));
            draws.clear();
            world.draw();
            assertEquals(List.of(secondTile), draws);
        }
    }

    private static Picture picture(EventUnit event) {
        return assertInstanceOf(Picture.class, event.getPicture());
    }

    private static List<String> drawnFrames(List<Texture> draws) {
        return draws.stream().map(texture -> texture.getResourceInfo().getValues()[1]).toList();
    }

    private static GameWindow recordingWindow(GameManager manager, List<Texture> draws) {
        return new GameWindow(manager) {
            @Override
            public void drawBindableRelativeCenter(Bindable bindable, float centerPosX, float centerPosY,
                                                   float width, float height, Model model, Vector4fc colorScale,
                                                   float rotateRadius) {
                if (bindable instanceof Texture texture) {
                    draws.add(texture);
                }
            }
        };
    }

    private void copyTestCharacterImage() throws IOException {
        Path resources = Files.isDirectory(Path.of("resources")) ? Path.of("resources") : Path.of("../../resources");
        Path characters = Files.createDirectories(root.resolve("www/img/characters"));
        Files.copy(resources.resolve("www/img/characters/r2c_male_test.png"), characters.resolve("r2c_male_test.png"));
    }

    private World loadWorld(GameManager manager) {
        return loadWorld(new GameWindow(manager));
    }

    private World loadWorld(GameWindow window) {
        GameSettings settings = new GameSettings(null);
        settings.setDefaultResourcesFolderPath(root.toUri().toString());
        settings.getViews().put(World.STRING_SCALE, "2");
        window.getGameManager().getDataCenter().setGameSettings(settings);
        window.setLogicWindowSize(320, 240);
        return new World(window);
    }

    private void writeMap(String events) throws IOException {
        Path data = Files.createDirectories(root.resolve("www/data"));
        Files.writeString(data.resolve("System.json"), """
                {"startMapId":1,"startX":0,"startY":0}
                """);
        Files.writeString(data.resolve("MapInfos.json"), """
                [null,{"id":1,"name":"Field"}]
                """);
        Files.writeString(data.resolve("Tilesets.json"), """
                [null,{"id":1,"tilesetNames":["","","","","","","","",""]}]
                """);
        writeMap(data.resolve("Map001.json"), 1, events);
    }

    private static void writeMap(Path path, int tilesetId, String events) throws IOException {
        String tiles = String.join(",", Collections.nCopies(24, "0"));
        Files.writeString(path, """
                {"width":6,"height":4,"tilesetId":%d,"data":[%s],"events":[null,%s]}
                """.formatted(tilesetId, tiles, events));
    }

    private void writeTileset(String name, int tileColor) throws IOException {
        Path directory = Files.createDirectories(root.resolve("www/img/tilesets"));
        BufferedImage atlas = new BufferedImage(16, 1, BufferedImage.TYPE_INT_ARGB);
        atlas.setRGB(1, 0, tileColor);
        assertTrue(ImageIO.write(atlas, "png", directory.resolve(name + ".png").toFile()));
    }
}
