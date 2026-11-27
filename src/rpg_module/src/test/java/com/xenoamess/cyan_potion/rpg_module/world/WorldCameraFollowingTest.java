package com.xenoamess.cyan_potion.rpg_module.world;

import com.xenoamess.cyan_potion.base.GameManager;
import com.xenoamess.cyan_potion.base.GameWindow;
import com.xenoamess.cyan_potion.base.io.input.key.Key;
import com.xenoamess.cyan_potion.base.io.input.key.Keymap;
import com.xenoamess.cyan_potion.base.io.input.keyboard.KeyboardEvent;
import com.xenoamess.cyan_potion.base.setting_file.GameSettings;
import org.joml.Vector2f;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collections;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_RIGHT;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_UP;
import static org.lwjgl.glfw.GLFW.GLFW_PRESS;

class WorldCameraFollowingTest {
    @TempDir
    Path root;

    @Test
    void followsAShortUpdateAndDoesNotOvershootAfterALongUpdate() throws IOException {
        writeMap();
        try (GameManager manager = new GameManager() {
            private final GameWindow window = new GameWindow(this);

            @Override
            public GameWindow getGameWindow() {
                return window;
            }
        }) {
            GameSettings settings = new GameSettings(null);
            settings.setDefaultResourcesFolderPath(root.toUri().toString());
            settings.getViews().put(World.STRING_SCALE, "2");
            manager.getDataCenter().setGameSettings(settings);
            GameWindow window = manager.getGameWindow();
            window.setLogicWindowSize(320, 240);
            manager.getGameWindowComponentTree().init();
            World world = new World(window);
            manager.getGameWindowComponentTree().getRoot().newNode(world);
            manager.getKeymap().put(new Key(Key.TYPE_KEY, GLFW_KEY_RIGHT), new Key(Keymap.XENOAMESS_KEY_RIGHT));

            new KeyboardEvent(0, GLFW_KEY_RIGHT, 0, GLFW_PRESS, 0).apply(manager);
            float startX = world.getPlayer().getCenterPosX();
            float startY = world.getPlayer().getCenterPosY();

            manager.setTimeToLastUpdate(0.02);
            manager.getGameWindowComponentTree().update();
            assertEquals(startX + 2, world.getPlayer().getCenterPosX(), 0.0001f);
            assertEquals(startX + 0.2f, world.getCamera().getPosX(), 0.0001f);

            manager.setTimeToLastUpdate(0.5);
            manager.getGameWindowComponentTree().update();
            assertEquals(startX + 52, world.getPlayer().getCenterPosX(), 0.0001f);
            assertEquals(world.getPlayer().getCenterPosX(), world.getCamera().getPosX(), 0.0001f);
            assertEquals(startY, world.getCamera().getPosY(), 0.0001f);

            manager.getKeymap().put(new Key(Key.TYPE_KEY, GLFW_KEY_UP), new Key(Keymap.XENOAMESS_KEY_UP));
            new KeyboardEvent(0, GLFW_KEY_UP, 0, GLFW_PRESS, 0).apply(manager);
            var camera = world.getCamera();
            for (double step : new double[]{0.033, 0.19, 0.2, 0.25}) {
                var expected = new Vector2f(camera.getPosX(), camera.getPosY());
                manager.setTimeToLastUpdate(step);
                manager.getGameWindowComponentTree().update();
                expected.lerp(new Vector2f(world.getPlayer().getCenterPosX(), world.getPlayer().getCenterPosY()),
                        Math.min((float) (step * World.CAMERA_LERP), 1f));
                assertEquals(Float.floatToRawIntBits(expected.x), Float.floatToRawIntBits(camera.getPosX()));
                assertEquals(Float.floatToRawIntBits(expected.y), Float.floatToRawIntBits(camera.getPosY()));
            }
        }
    }

    private void writeMap() throws IOException {
        Path data = Files.createDirectories(root.resolve("www/data"));
        Files.writeString(data.resolve("System.json"), """
                {"startMapId":1,"startX":10,"startY":10}
                """);
        Files.writeString(data.resolve("MapInfos.json"), """
                [null,{"id":1,"name":"Field"}]
                """);
        Files.writeString(data.resolve("Tilesets.json"), """
                [null,{"id":1,"tilesetNames":["","","","","","","","",""]}]
                """);
        String tiles = String.join(",", Collections.nCopies(40 * 30, "0"));
        Files.writeString(data.resolve("Map001.json"), """
                {"width":40,"height":30,"tilesetId":1,"data":[%s],"events":[null]}
                """.formatted(tiles));
    }
}
