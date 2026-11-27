package com.xenoamess.cyan_potion.rpg_module.world;

import com.xenoamess.cyan_potion.base.GameManager;
import com.xenoamess.cyan_potion.base.GameWindow;
import com.xenoamess.cyan_potion.base.io.input.key.Key;
import com.xenoamess.cyan_potion.base.io.input.key.Keymap;
import com.xenoamess.cyan_potion.base.io.input.keyboard.KeyboardEvent;
import com.xenoamess.cyan_potion.base.render.Texture;
import com.xenoamess.cyan_potion.base.setting_file.GameSettings;
import com.xenoamess.cyan_potion.base.visual.Picture;
import com.xenoamess.cyan_potion.rpg_module.event_unit.EventUnit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collections;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_LEFT;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_RIGHT;
import static org.lwjgl.glfw.GLFW.GLFW_PRESS;
import static org.lwjgl.glfw.GLFW.GLFW_RELEASE;

class WorldEventCollisionTest {
    @TempDir
    Path root;

    @Test
    void preventsMovingIntoATouchingEventAndAllowsMovementAlongAndAwayFromIt() throws IOException {
        writeTouchingEvents();
        try (GameManager manager = new GameManager()) {
            World world = loadWorld(manager);
            var player = world.getPlayer();
            assertAll(
                    () -> assertFalse(player.canMove(1, 0)),
                    () -> assertFalse(player.canMove(1, 31)),
                    () -> assertFalse(player.tryMove(1, 0)),
                    () -> assertEquals(64, player.getCenterPosX()),
                    () -> assertEquals(64, player.getShape().getCenterPosX()));

            assertTrue(player.tryMove(0, 2));
            assertEquals(66, player.getCenterPosY());
            assertTrue(player.tryMove(-32, 0), "Movement away and onto a through event should still succeed");
            assertEquals(32, player.getCenterPosX());
        }
    }

    @Test
    void keyboardMovementUsesTheSameRuleForATouchingEvent() throws IOException {
        writeTouchingEvents();
        try (GameManager manager = new GameManager() {
            private final GameWindow window = new GameWindow(this);

            @Override
            public GameWindow getGameWindow() {
                return window;
            }
        }) {
            World world = loadWorld(manager.getGameWindow());
            manager.getGameWindowComponentTree().init();
            manager.getGameWindowComponentTree().getRoot().newNode(world);
            manager.getKeymap().put(new Key(Key.TYPE_KEY, GLFW_KEY_RIGHT), new Key(Keymap.XENOAMESS_KEY_RIGHT));
            manager.getKeymap().put(new Key(Key.TYPE_KEY, GLFW_KEY_LEFT), new Key(Keymap.XENOAMESS_KEY_LEFT));
            EventUnit blockingEvent = world.getGameMap().getEventUnits().get(0);
            Picture picture = assertInstanceOf(Picture.class, blockingEvent.getPicture());
            Texture character = assertInstanceOf(Texture.class, picture.getBindable());
            assertTrue(character.getResourceInfo().getFileObject().exists());

            manager.setTimeToLastUpdate(0.02);
            new KeyboardEvent(0, GLFW_KEY_RIGHT, 0, GLFW_PRESS, 0).apply(manager);
            manager.getGameWindowComponentTree().update();
            assertEquals(64, world.getPlayer().getCenterPosX());

            new KeyboardEvent(0, GLFW_KEY_RIGHT, 0, GLFW_RELEASE, 0).apply(manager);
            new KeyboardEvent(0, GLFW_KEY_LEFT, 0, GLFW_PRESS, 0).apply(manager);
            manager.getGameWindowComponentTree().update();
            assertEquals(62, world.getPlayer().getCenterPosX());
        }
    }

    @Test
    void permitsEscapingAnEventThatAlreadyOverlapsTheSpawn() throws IOException {
        writeMap("""
                {"id":1,"x":2,"y":2,"pages":[{"priorityType":1}]}
                """);
        try (GameManager manager = new GameManager()) {
            var player = loadWorld(manager).getPlayer();
            assertTrue(player.tryMove(0, -32));
            assertEquals(32, player.getCenterPosY());
            assertFalse(player.canMove(0, 1));
            assertTrue(player.tryMove(0, -1));
            assertEquals(31, player.getCenterPosY());
        }
    }

    @Test
    void honorsTheInitialEventPageThroughSetting() throws IOException {
        writeMap("""
                {"id":1,"x":4,"y":2,"pages":[{"priorityType":1,"through":true}]},
                {"id":2,"x":6,"y":2,"pages":[{"priorityType":1,"through":false}]},
                {"id":3,"x":8,"y":2,"pages":[{"priorityType":1}]}
                """);
        try (GameManager manager = new GameManager()) {
            World world = loadWorld(manager);
            var player = world.getPlayer();
            EventUnit throughEvent = world.getGameMap().getEventUnits().get(0);

            assertTrue(world.getDynamicEntityList().contains(throughEvent));
            assertTrue(player.tryMove(64, 0), "The player should enter the through event's tile");
            assertEquals(128, player.getCenterPosX());
            assertFalse(player.tryMove(64, 0), "An event with through disabled should block the player");
            assertFalse(player.tryMove(128, 0), "An event without a through setting should block the player");
            assertEquals(128, player.getCenterPosX());
            assertTrue(throughEvent.tryMove(64, 0), "A through event should enter a blocking event's tile");
            assertEquals(192, throughEvent.getCenterPosX());
        }
    }

    @Test
    void largePositiveAndNegativeEventTilesDoNotBlockWrappedPositions() throws IOException {
        writeMap("""
                {"id":1,"x":134217732,"y":2,"pages":[{"priorityType":1}]},
                {"id":2,"x":2,"y":-134217724,"pages":[{"priorityType":1}]},
                {"id":3,"x":6,"y":2,"pages":[{"priorityType":1}]},
                {"id":4,"x":2147483647,"y":-2147483648,"pages":[{"priorityType":1}]}
                """);
        try (var manager = new GameManager()) {
            var world = loadWorld(manager);
            var events = world.getGameMap().getEventUnits();
            var farX = events.get(0);
            var farY = events.get(1);
            var endpoints = events.get(3);
            var player = world.getPlayer();

            assertAll(
                    () -> assertEquals(0x1p32f, farX.getCenterPosX()),
                    () -> assertEquals(0x1p32f, farX.getShape().getCenterPosX()),
                    () -> assertEquals(-0x1p32f, farY.getCenterPosY()),
                    () -> assertEquals(-0x1p32f, farY.getShape().getCenterPosY()),
                    () -> assertEquals(0x1p36f, endpoints.getCenterPosX()),
                    () -> assertEquals(-0x1p36f, endpoints.getCenterPosY()),
                    () -> assertTrue(farX.getShape().isRegistered()),
                    () -> assertTrue(farY.getShape().isRegistered()),
                    () -> assertTrue(player.canMove(64, 0)),
                    () -> assertTrue(player.canMove(0, 64)),
                    () -> assertFalse(player.canMove(128, 0))
            );

            assertTrue(player.tryMove(64, 0));
            assertTrue(player.tryMove(-64, 64));
            assertEquals(64, player.getCenterPosX());
            assertEquals(128, player.getCenterPosY());
        }
    }

    private World loadWorld(GameManager manager) {
        return loadWorld(new GameWindow(manager));
    }

    private World loadWorld(GameWindow window) {
        var settings = new GameSettings(null);
        settings.setDefaultResourcesFolderPath(root.toUri().toString());
        window.getGameManager().getDataCenter().setGameSettings(settings);
        window.setLogicWindowSize(320, 240);
        return new World(window);
    }

    private void writeTouchingEvents() throws IOException {
        writeMap("""
                {"id":1,"x":3,"y":2,"pages":[{"priorityType":1,
                    "image":{"characterName":"r2c_male_test","direction":2,"pattern":1}}]},
                {"id":2,"x":1,"y":2,"pages":[{"priorityType":1,"through":true}]}
                """);
        Path resources = Files.isDirectory(Path.of("resources")) ? Path.of("resources") : Path.of("../../resources");
        Path characters = Files.createDirectories(root.resolve("www/img/characters"));
        Files.copy(resources.resolve("www/img/characters/r2c_male_test.png"), characters.resolve("r2c_male_test.png"));
    }

    private void writeMap(String events) throws IOException {
        Path data = Files.createDirectories(root.resolve("www/data"));
        Files.writeString(data.resolve("System.json"), """
                {"startMapId":1,"startX":2,"startY":2}
                """);
        Files.writeString(data.resolve("MapInfos.json"), """
                [null,{"id":1,"name":"Field"}]
                """);
        Files.writeString(data.resolve("Tilesets.json"), """
                [null,{"id":1,"tilesetNames":["","","","","","","","",""]}]
                """);
        String tiles = String.join(",", Collections.nCopies(60, "0"));
        Files.writeString(data.resolve("Map001.json"), """
                {"width":10,"height":6,"tilesetId":1,"data":[%s],"events":[null,%s]}
                """.formatted(tiles, events));
    }
}
