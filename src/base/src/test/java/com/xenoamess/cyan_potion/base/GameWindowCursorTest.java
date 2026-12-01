package com.xenoamess.cyan_potion.base;

import com.xenoamess.cyan_potion.base.game_window_components.controllable_game_window_components.Button;
import com.xenoamess.cyan_potion.base.io.input.mouse.MouseButtonEvent;
import com.xenoamess.cyan_potion.base.setting_file.GameSettings;
import org.joml.Vector2f;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.parallel.ResourceLock;
import org.junit.jupiter.api.parallel.Resources;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.lwjgl.glfw.GLFW.GLFW_ANY_PLATFORM;
import static org.lwjgl.glfw.GLFW.GLFW_CLIENT_API;
import static org.lwjgl.glfw.GLFW.GLFW_MOUSE_BUTTON_LEFT;
import static org.lwjgl.glfw.GLFW.GLFW_NO_API;
import static org.lwjgl.glfw.GLFW.GLFW_PLATFORM;
import static org.lwjgl.glfw.GLFW.GLFW_PLATFORM_NULL;
import static org.lwjgl.glfw.GLFW.GLFW_PRESS;
import static org.lwjgl.glfw.GLFW.glfwCreateWindow;
import static org.lwjgl.glfw.GLFW.glfwFocusWindow;
import static org.lwjgl.glfw.GLFW.glfwGetPlatform;
import static org.lwjgl.glfw.GLFW.glfwInit;
import static org.lwjgl.glfw.GLFW.glfwInitHint;
import static org.lwjgl.glfw.GLFW.glfwPollEvents;
import static org.lwjgl.glfw.GLFW.glfwSetCharCallback;
import static org.lwjgl.glfw.GLFW.glfwSetCursorPos;
import static org.lwjgl.glfw.GLFW.glfwSetDropCallback;
import static org.lwjgl.glfw.GLFW.glfwSetKeyCallback;
import static org.lwjgl.glfw.GLFW.glfwSetMouseButtonCallback;
import static org.lwjgl.glfw.GLFW.glfwSetScrollCallback;
import static org.lwjgl.glfw.GLFW.glfwSetWindowSize;
import static org.lwjgl.glfw.GLFW.glfwTerminate;
import static org.lwjgl.glfw.GLFW.glfwWindowHint;

@EnabledOnOs({OS.WINDOWS, OS.LINUX})
class GameWindowCursorTest {
    @BeforeAll
    static void initGlfwWithoutDesktop() {
        glfwInitHint(GLFW_PLATFORM, GLFW_PLATFORM_NULL);
        assertTrue(glfwInit());
        assertEquals(GLFW_PLATFORM_NULL, glfwGetPlatform());
        glfwWindowHint(GLFW_CLIENT_API, GLFW_NO_API);
    }

    @AfterAll
    static void terminateGlfw() {
        glfwTerminate();
        glfwInitHint(GLFW_PLATFORM, GLFW_ANY_PLATFORM);
    }

    @Test
    void leavingTheWindowEndsHoverOnBothEdgeControls() {
        try (var manager = new CursorGameManager()) {
            List<String> events = new ArrayList<>();
            addEdgeButton(manager, events, "left", 0);
            addEdgeButton(manager, events, "right", 630);

            manager.moveCursor(319, 90);
            manager.moveCursor(321, 90);
            manager.moveCursor(0, 90);
            manager.moveCursor(-1, 90);

            assertEquals(List.of("right entered", "right left", "left entered", "left left"), events);
        }
    }

    @Test
    @ResourceLock(Resources.SYSTEM_PROPERTIES)
    void desktopInputIsolationKeepsTheNativeWindowResponsive() {
        String property = "cyanPotion.window.disableDesktopInput";
        String previous = System.setProperty(property, "true");
        try (var manager = new CursorGameManager()) {
            var window = manager.getGameWindow();
            long handle = window.getWindow();
            assertFalse(window.isDesktopInputEnabled());
            manager.getCallbackManager().setWrapperCallbacks(window);

            assertNull(glfwSetKeyCallback(handle, null));
            assertNull(glfwSetCharCallback(handle, null));
            assertNull(glfwSetMouseButtonCallback(handle, null));
            assertNull(glfwSetScrollCallback(handle, null));
            assertNull(glfwSetDropCallback(handle, null));

            window.setMousePosX(19);
            window.setMousePosY(23);
            manager.moveCursor(120, 50);
            assertEquals(19, window.getMousePosX());
            assertEquals(23, window.getMousePosY());

            glfwSetWindowSize(handle, 400, 225);
            glfwPollEvents();
            assertEquals(400, window.viewport().clientWidth());
            assertEquals(225, window.viewport().clientHeight());
        } finally {
            if (previous == null) {
                System.clearProperty(property);
            } else {
                System.setProperty(property, previous);
            }
        }
    }

    @Test
    void buttonEventsKeepTheScaledPositionSampledAtTheCallback() {
        try (var manager = new CursorGameManager()) {
            List<Vector2f> positions = new ArrayList<>();
            manager.getGameWindowComponentTree().getRoot().getGameWindowComponent()
                    .registerProcessor(MouseButtonEvent.class, event -> {
                        positions.add(new Vector2f(event.getMousePosX(), event.getMousePosY()));
                        return null;
                    });

            manager.queueClickAt(0, 0);
            manager.queueClickAt(319, 179);
            manager.queueClickAt(-1, -2);
            manager.queueClickAt(321, 181);
            manager.moveCursor(160, 90);
            manager.solveEvents();

            assertEquals(List.of(new Vector2f(0, 0), new Vector2f(638, 358),
                    new Vector2f(-2, -4), new Vector2f(642, 362)), positions);
        }
    }

    @Test
    void fractionalResizeKeepsPointerAndQueuedClickInLogicalCoordinates() {
        try (var manager = new CursorGameManager()) {
            GameWindow window = manager.getGameWindow();
            List<Vector2f> clicks = new ArrayList<>();
            manager.getGameWindowComponentTree().getRoot().getGameWindowComponent()
                    .registerProcessor(MouseButtonEvent.class, event -> {
                        clicks.add(new Vector2f(event.getMousePosX(), event.getMousePosY()));
                        return null;
                    });
            manager.getCallbackManager().wrapWindowSizeCallback().invoke(window.getWindow(), 256, 150);
            manager.queueClickAt(128, 75);
            manager.getCallbackManager().wrapWindowSizeCallback().invoke(window.getWindow(), 400, 225);
            manager.moveCursor(200, 113);
            manager.solveEvents();

            assertEquals(List.of(new Vector2f(320, 180)), clicks);
            assertEquals(320f, window.getMousePosX());
            assertEquals(180.8f, window.getMousePosY());
            assertEquals(400, window.viewport().clientWidth());
            assertEquals(225, window.viewport().clientHeight());
        }
    }

    private static void addEdgeButton(CursorGameManager manager, List<String> events, String name, float left) {
        var button = new Button(manager.getGameWindow());
        button.init(left, 170, 10, 20);
        button.registerOnMouseEnterAreaCallback(event -> {
            events.add(name + " entered");
            return null;
        });
        button.registerOnMouseLeaveAreaCallback(event -> {
            events.add(name + " left");
            return null;
        });
        manager.getGameWindowComponentTree().getRoot().newNode(button);
    }

    private static final class CursorGameManager extends GameManager {
        private final GameWindow window = new GameWindow(this);

        CursorGameManager() {
            getDataCenter().setGameSettings(new GameSettings(null));
            getGameWindowComponentTree().init();
            window.setRealWindowSize(320, 180);
            window.setLogicWindowSize(640, 360);
            window.setWindow(glfwCreateWindow(320, 180, "cursor test", 0, 0));
            assertNotEquals(0L, window.getWindow());
            glfwFocusWindow(window.getWindow());
        }

        @Override
        public GameWindow getGameWindow() {
            return window;
        }

        void moveCursor(double x, double y) {
            glfwSetCursorPos(window.getWindow(), x, y);
            window.update();
            getGameWindowComponentTree().update();
        }

        void queueClickAt(double x, double y) {
            glfwSetCursorPos(window.getWindow(), x, y);
            getCallbackManager().getMouseButtonCallback().invoke(window.getWindow(), GLFW_MOUSE_BUTTON_LEFT,
                    GLFW_PRESS, 0);
        }
    }
}
