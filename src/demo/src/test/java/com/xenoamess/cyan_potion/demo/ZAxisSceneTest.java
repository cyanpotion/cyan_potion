package com.xenoamess.cyan_potion.demo;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectReader;
import com.xenoamess.cyan_potion.base.GameManager;
import com.xenoamess.cyan_potion.base.GameWindow;
import com.xenoamess.cyan_potion.base.game_window_components.controllable_game_window_components.Panel;
import com.xenoamess.cyan_potion.base.game_window_components.zsupport.CoordinateSystemMode;
import com.xenoamess.cyan_potion.base.io.input.mouse.MouseButtonEvent;
import com.xenoamess.cyan_potion.base.setting_file.GameSettings;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static com.xenoamess.cyan_potion.mcp.AutomationBridge.JSON;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.lwjgl.glfw.GLFW.GLFW_MOUSE_BUTTON_LEFT;
import static org.lwjgl.glfw.GLFW.GLFW_PRESS;
import static org.lwjgl.glfw.GLFW.GLFW_RELEASE;

class ZAxisSceneTest {
    private static final ObjectReader REQUESTS = JSON.reader().with(
            DeserializationFeature.FAIL_ON_TRAILING_TOKENS, DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS);

    @Test
    void acceptsExactIntegersFromJsonNumbersRegardlessOfSpelling() throws Exception {
        for (String value : List.of("210", "210.0", "2.1e2")) {
            assertEquals(210, ZAxisScene.coordinate(REQUESTS.readTree(value), 800), value);
        }
        assertEquals(0, ZAxisScene.coordinate(REQUESTS.readTree("0.0"), 800));
        assertEquals(799, ZAxisScene.coordinate(REQUESTS.readTree("7.99e2"), 800));
    }

    @Test
    void rejectsFractionalAndUnusableCoordinates() throws Exception {
        for (String value : List.of("210.0000000000000000001", "2.105e2", "4.294967297e9",
                "-1", "8e2", "\"210\"", "null", "false")) {
            var parsed = REQUESTS.readTree(value);
            assertThrows(IllegalArgumentException.class, () -> ZAxisScene.coordinate(parsed, 800), value);
        }
    }

    @Test
    void releasesAFailedSyntheticPressAndKeepsTheOriginalError() {
        try (var manager = new HeadlessManager()) {
            manager.getDataCenter().setGameSettings(new GameSettings(null));
            var components = manager.getGameWindowComponentTree();
            components.init();
            var keymap = manager.getKeymap();
            keymap.put("GLFW_MOUSE_BUTTON_LEFT", "XENOAMESS_MOUSE_BUTTON_LEFT");
            var panel = new Panel(manager.getGameWindow());
            panel.setLeftTopPos(20, 20);
            panel.setSize(100);
            var pressFailure = new IllegalStateException("press handler failed");
            var releaseFailure = new IllegalArgumentException("release handler failed");
            panel.registerOnMouseButtonLeftDownCallback(event -> {
                throw pressFailure;
            });
            panel.registerOnMouseButtonLeftUpCallback(event -> {
                throw releaseFailure;
            });
            panel.addToGameWindowComponentTree(components.getRoot());

            var failure = assertThrows(IllegalStateException.class,
                    () -> ZAxisScene.dispatchClick(manager.getGameWindow(), 50, 50));
            var mouse = new MouseButtonEvent(0, GLFW_MOUSE_BUTTON_LEFT, GLFW_RELEASE, 0, 50, 50);
            assertSame(pressFailure, failure);
            assertArrayEquals(new Throwable[]{releaseFailure}, failure.getSuppressed());
            assertFalse(keymap.isKeyDownRaw(mouse.getKeyRaw()));
            assertFalse(keymap.isKeyDown(mouse.getKeyTranslated(keymap)));
        }
    }

    @Test
    void preservesAHeldPhysicalGestureUntilItsRelease() {
        try (var manager = new HeadlessManager()) {
            manager.getDataCenter().setGameSettings(new GameSettings(null));
            var components = manager.getGameWindowComponentTree();
            components.init();
            var root = components.getRoot();
            root.getGameWindowComponent().setCoordinateSystemMode(CoordinateSystemMode.Z_AXIS_MODE);
            var keymap = manager.getKeymap();
            keymap.put("GLFW_MOUSE_BUTTON_LEFT", "XENOAMESS_MOUSE_BUTTON_LEFT");
            var clicked = new AtomicInteger(-1);
            var heldUpdates = new AtomicInteger();
            var releases = new AtomicInteger();
            for (int z : new int[]{1000, 0}) {
                var panel = new Panel(manager.getGameWindow());
                panel.setSize(z == 1000 ? 100 : 200);
                panel.setLeftTopPos(20, 20);
                panel.setZ(z);
                panel.registerOnMouseButtonLeftDownCallback(event -> {
                    clicked.set(z);
                    return null;
                });
                if (z == 1000) {
                    panel.registerOnMouseButtonLeftPressingCallback(event -> {
                        heldUpdates.incrementAndGet();
                        return null;
                    });
                    panel.registerOnMouseButtonLeftUpCallback(event -> {
                        releases.incrementAndGet();
                        return event;
                    });
                }
                panel.addToGameWindowComponentTree(root);
            }

            var physicalPress = new MouseButtonEvent(0, GLFW_MOUSE_BUTTON_LEFT, GLFW_PRESS, 0, 50, 50);
            physicalPress.apply(manager);
            components.update();
            var raw = physicalPress.getKeyRaw();
            var mapped = physicalPress.getKeyTranslated(keymap);
            assertEquals(1000, clicked.get());
            assertEquals(1, heldUpdates.get());

            var error = assertThrows(IllegalStateException.class,
                    () -> ZAxisScene.dispatchClick(manager.getGameWindow(), 150, 50));
            assertTrue(error.getMessage().contains("Release the left mouse button"));
            assertTrue(keymap.isKeyDownRaw(raw));
            assertTrue(keymap.isKeyDown(mapped));
            assertEquals(1000, clicked.get());
            assertEquals(0, releases.get());
            components.update();
            assertEquals(2, heldUpdates.get());

            new MouseButtonEvent(0, GLFW_MOUSE_BUTTON_LEFT, GLFW_RELEASE, 0, 50, 50).apply(manager);
            components.update();
            assertFalse(keymap.isKeyDownRaw(raw));
            assertFalse(keymap.isKeyDown(mapped));
            assertEquals(1, releases.get());
            assertEquals(2, heldUpdates.get());

            ZAxisScene.dispatchClick(manager.getGameWindow(), 150, 50);
            assertEquals(0, clicked.get());
            ZAxisScene.dispatchClick(manager.getGameWindow(), 50, 50);
            assertEquals(1000, clicked.get());
            assertFalse(keymap.isKeyDownRaw(raw));
            assertFalse(keymap.isKeyDown(mapped));
        }
    }

    private static final class HeadlessManager extends GameManager {
        private final GameWindow window = new GameWindow(this);

        @Override
        public GameWindow getGameWindow() {
            return window;
        }
    }
}
