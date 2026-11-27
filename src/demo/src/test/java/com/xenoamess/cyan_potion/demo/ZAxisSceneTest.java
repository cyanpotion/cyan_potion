package com.xenoamess.cyan_potion.demo;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectReader;
import com.xenoamess.cyan_potion.base.GameManager;
import com.xenoamess.cyan_potion.base.GameWindow;
import com.xenoamess.cyan_potion.base.game_window_components.controllable_game_window_components.Panel;
import com.xenoamess.cyan_potion.base.game_window_components.zsupport.CoordinateSystemMode;
import com.xenoamess.cyan_potion.base.io.input.mouse.MouseButtonEvent;
import com.xenoamess.cyan_potion.base.render.Texture;
import com.xenoamess.cyan_potion.base.setting_file.GameSettings;
import com.xenoamess.cyan_potion.mcp.McpServer;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;

import java.io.BufferedReader;
import java.io.PrintWriter;
import java.io.StringReader;
import java.io.StringWriter;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static com.xenoamess.cyan_potion.mcp.AutomationBridge.JSON;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.lwjgl.glfw.GLFW.GLFW_ANY_PLATFORM;
import static org.lwjgl.glfw.GLFW.GLFW_CLIENT_API;
import static org.lwjgl.glfw.GLFW.GLFW_MOUSE_BUTTON_LEFT;
import static org.lwjgl.glfw.GLFW.GLFW_MOUSE_BUTTON_RIGHT;
import static org.lwjgl.glfw.GLFW.GLFW_NO_API;
import static org.lwjgl.glfw.GLFW.GLFW_PLATFORM;
import static org.lwjgl.glfw.GLFW.GLFW_PLATFORM_NULL;
import static org.lwjgl.glfw.GLFW.GLFW_PRESS;
import static org.lwjgl.glfw.GLFW.GLFW_RELEASE;
import static org.lwjgl.glfw.GLFW.glfwCreateWindow;
import static org.lwjgl.glfw.GLFW.glfwDestroyWindow;
import static org.lwjgl.glfw.GLFW.glfwGetPlatform;
import static org.lwjgl.glfw.GLFW.glfwInit;
import static org.lwjgl.glfw.GLFW.glfwInitHint;
import static org.lwjgl.glfw.GLFW.glfwTerminate;
import static org.lwjgl.glfw.GLFW.glfwWindowHint;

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

    @EnabledOnOs({OS.WINDOWS, OS.LINUX})
    @Test
    void publishesPhysicalPanelPressesAlongsideMcpClicks(@TempDir Path directory) throws Exception {
        Path session = directory.resolve("session.json");
        glfwInitHint(GLFW_PLATFORM, GLFW_PLATFORM_NULL);
        try (var manager = new HeadlessManager()) {
            assertTrue(glfwInit());
            assertEquals(GLFW_PLATFORM_NULL, glfwGetPlatform());
            glfwWindowHint(GLFW_CLIENT_API, GLFW_NO_API);
            long handle = glfwCreateWindow(800, 600, "Z-axis event test", 0, 0);
            assertTrue(handle != 0);
            var window = manager.getGameWindow();
            try {
                window.setWindow(handle);
                window.setLogicWindowSize(800, 600);
                manager.getArgsMap().put("SessionFile", session.toString());
                manager.getDataCenter().setGameSettings(new GameSettings(null));
                manager.getKeymap().put("GLFW_MOUSE_BUTTON_LEFT", "XENOAMESS_MOUSE_BUTTON_LEFT");
                manager.getGameWindowComponentTree().init();
                Texture.PUT_TEXTURE_LOADERS.apply(manager);
                try (var scene = new ZAxisScene(window)) {
                    scene.addToGameWindowComponentTree(manager.getGameWindowComponentTree().getRoot());
                    clickThroughMcpAndComponentTree(manager, scene, session, handle);
                }
            } finally {
                window.setWindow(0);
                glfwDestroyWindow(handle);
            }
        } finally {
            glfwTerminate();
            glfwInitHint(GLFW_PLATFORM, GLFW_ANY_PLATFORM);
        }
    }

    private static void clickThroughMcpAndComponentTree(GameManager manager, ZAxisScene scene, Path session,
                                                      long handle) throws Exception {
        var owner = Executors.newSingleThreadScheduledExecutor();
        try {
            owner.scheduleWithFixedDelay(scene::update, 0, 5, TimeUnit.MILLISECONDS);
            var press = new MouseButtonEvent(handle, GLFW_MOUSE_BUTTON_LEFT, GLFW_PRESS, 0, 300.8f, 250.4f);
            var release = new MouseButtonEvent(handle, GLFW_MOUSE_BUTTON_LEFT, GLFW_RELEASE, 0, 300.8f, 250.4f);
            owner.submit(() -> press.apply(manager)).get(5, TimeUnit.SECONDS);
            var selected = mcpTool(session, "engine_status", null).at("/structuredContent/data");
            assertEquals(1000, selected.path("lastClickedZ").asInt());
            var args = JSON.createObjectNode().put("name", "ui_click");
            args.putObject("arguments").put("x", 130).put("y", 150);
            var rejected = mcpTool(session, "engine_command", args);
            assertTrue(rejected.path("isError").asBoolean());
            assertTrue(rejected.at("/content/0/text").asText().contains("Release the left mouse button"));
            owner.submit(() -> release.apply(manager)).get(5, TimeUnit.SECONDS);
            var scripted = mcpTool(session, "engine_command", args).at("/structuredContent/data");
            assertEquals(10, scripted.path("lastClickedZ").asInt());
            owner.submit(() -> {
                for (int action : new int[]{GLFW_PRESS, GLFW_RELEASE}) {
                    new MouseButtonEvent(handle, GLFW_MOUSE_BUTTON_LEFT, action, 0, 132.8f, 151.2f).apply(manager);
                }
                for (int action : new int[]{GLFW_PRESS, GLFW_RELEASE}) {
                    new MouseButtonEvent(handle, GLFW_MOUSE_BUTTON_LEFT, action, 0, 725, 12).apply(manager);
                    new MouseButtonEvent(handle, GLFW_MOUSE_BUTTON_RIGHT, action, 0, 300, 250).apply(manager);
                }
            }).get(5, TimeUnit.SECONDS);

            var events = mcpTool(session, "engine_events", null).at("/structuredContent/data");
            assertEquals(3, events.size());
            assertClickEvent(events.get(0), 1, 300, 250, selected);
            assertClickEvent(events.get(1), 2, 130, 150, scripted);
            assertClickEvent(events.get(2), 3, 132, 151, scripted);
            assertEquals(scripted, mcpTool(session, "engine_status", null).at("/structuredContent/data"));
        } finally {
            owner.shutdownNow();
            assertTrue(owner.awaitTermination(5, TimeUnit.SECONDS));
        }
    }

    private static void assertClickEvent(JsonNode event, int sequence, int x, int y, JsonNode result) {
        assertEquals(sequence, event.path("sequence").asInt());
        assertEquals("ui_click", event.path("command").asText());
        assertEquals(JSON.createObjectNode().put("x", x).put("y", y), event.path("arguments"));
        assertEquals(result, event.path("result"));
    }

    private static JsonNode mcpTool(Path session, String tool, JsonNode arguments) throws Exception {
        var request = JSON.createObjectNode().put("jsonrpc", "2.0").put("id", 2).put("method", "tools/call");
        var params = request.putObject("params").put("name", tool);
        if (arguments != null) {
            params.set("arguments", arguments);
        }
        var output = new StringWriter();
        new McpServer(session).run(new BufferedReader(new StringReader("""
                {"jsonrpc":"2.0","id":1,"method":"initialize","params":{"protocolVersion":"2025-11-25"}}
                {"jsonrpc":"2.0","method":"notifications/initialized"}
                """ + request + "\n")), new PrintWriter(output));
        return JSON.readTree(output.toString().lines().toList().get(1)).path("result");
    }

    private static final class HeadlessManager extends GameManager {
        private final GameWindow window = new GameWindow(this);

        @Override
        public GameWindow getGameWindow() {
            return window;
        }
    }
}
