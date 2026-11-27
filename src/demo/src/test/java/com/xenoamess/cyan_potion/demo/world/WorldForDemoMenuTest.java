package com.xenoamess.cyan_potion.demo.world;

import com.xenoamess.cyan_potion.base.GameManager;
import com.xenoamess.cyan_potion.base.GameWindow;
import com.xenoamess.cyan_potion.base.io.input.keyboard.KeyboardEvent;
import com.xenoamess.cyan_potion.base.render.Texture;
import com.xenoamess.cyan_potion.base.setting_file.GameSettings;
import com.xenoamess.cyan_potion.base.steam.SteamTextureUtils;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collections;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_D;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_ESCAPE;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_RIGHT;
import static org.lwjgl.glfw.GLFW.GLFW_PRESS;
import static org.lwjgl.glfw.GLFW.GLFW_RELEASE;

class WorldForDemoMenuTest {
    @TempDir
    Path resources;

    @Test
    void keepsThePlayerStillWhileTheMenuConsumesMovementKeys() throws IOException {
        writeMap();
        try (var manager = new HeadlessManager()) {
            GameSettings settings = new GameSettings(null);
            settings.setDefaultResourcesFolderPath(resources.toUri().toString());
            settings.setIconFilePath(resources.resolve("icon.png").toUri().toString());
            manager.getDataCenter().setGameSettings(settings);
            manager.setTimeToLastUpdate(1.0 / 60);
            Texture.PUT_TEXTURE_LOADERS.apply(manager);
            SteamTextureUtils.PUT_TEXTURE_LOADER_STEAM_AVATAR.apply(manager);
            manager.getKeymap().put("GLFW_KEY_D", "XENOAMESS_KEY_RIGHT");
            manager.getKeymap().put("GLFW_KEY_RIGHT", "XENOAMESS_KEY_RIGHT");
            manager.getKeymap().put("GLFW_KEY_ESCAPE", "XENOAMESS_KEY_ESCAPE");
            var components = manager.getGameWindowComponentTree();
            components.init();
            var world = new WorldForDemo(manager.getGameWindow());
            world.addToGameWindowComponentTree(components.getRoot());
            var player = world.getPlayer();

            components.update();
            tapEscape(manager);
            components.update();
            assertFalse(world.getMenu().isShow());
            float startX = player.getCenterPosX();
            key(manager, GLFW_KEY_D, GLFW_PRESS);
            components.update();
            float beforeMenu = player.getCenterPosX();
            assertTrue(beforeMenu > startX);

            tapEscape(manager);
            assertTrue(world.getMenu().isShow());
            components.update();
            float whileHolding = player.getCenterPosX();

            key(manager, GLFW_KEY_D, GLFW_RELEASE);
            key(manager, GLFW_KEY_RIGHT, GLFW_PRESS);
            components.update();
            float whilePressing = player.getCenterPosX();

            tapEscape(manager);
            assertFalse(world.getMenu().isShow());
            components.update();
            assertAll(
                    () -> assertEquals(beforeMenu, whileHolding, "A held movement key cannot move behind the menu"),
                    () -> assertEquals(whileHolding, whilePressing, "A new movement key cannot move behind the menu"),
                    () -> assertTrue(player.getCenterPosX() > whilePressing));
        }
    }

    private void writeMap() throws IOException {
        Path data = Files.createDirectories(resources.resolve("www/data"));
        Files.writeString(data.resolve("System.json"), "{\"startMapId\":1,\"startX\":2,\"startY\":2}");
        Files.writeString(data.resolve("MapInfos.json"), "[null,{\"id\":1,\"name\":\"Field\"}]");
        Files.writeString(data.resolve("Tilesets.json"),
                "[null,{\"id\":1,\"tilesetNames\":[\"\",\"\",\"\",\"\",\"\",\"\",\"\",\"\",\"\"]}]");
        String tiles = String.join(",", Collections.nCopies(25, "0"));
        Files.writeString(data.resolve("Map001.json"), """
                {"width":5,"height":5,"tilesetId":1,"data":[%s],"events":[null]}
                """.formatted(tiles));
    }

    private static void tapEscape(GameManager manager) {
        key(manager, GLFW_KEY_ESCAPE, GLFW_PRESS);
        key(manager, GLFW_KEY_ESCAPE, GLFW_RELEASE);
    }

    private static void key(GameManager manager, int key, int action) {
        new KeyboardEvent(0, key, 0, action, 0).apply(manager);
    }

    private static final class HeadlessManager extends GameManager {
        private final GameWindow window = new GameWindow(this);

        private HeadlessManager() {
            window.setLogicWindowSize(320, 240);
            window.setRealWindowSize(320, 240);
        }

        @Override
        public GameWindow getGameWindow() {
            return window;
        }
    }
}
