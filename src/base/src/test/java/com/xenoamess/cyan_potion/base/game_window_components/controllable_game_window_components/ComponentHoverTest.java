package com.xenoamess.cyan_potion.base.game_window_components.controllable_game_window_components;

import com.xenoamess.cyan_potion.base.GameManager;
import com.xenoamess.cyan_potion.base.GameWindow;
import com.xenoamess.cyan_potion.base.game_window_components.GameWindowComponentTree;
import com.xenoamess.cyan_potion.base.game_window_components.zsupport.CoordinateSystemMode;
import com.xenoamess.cyan_potion.base.io.input.mouse.MouseButtonEvent;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.lwjgl.glfw.GLFW.GLFW_MOUSE_BUTTON_LEFT;
import static org.lwjgl.glfw.GLFW.GLFW_PRESS;
import static org.lwjgl.glfw.GLFW.GLFW_RELEASE;

class ComponentHoverTest {
    @Test
    void movingAndResizingTheButtonUpdatesHoverWithAStationaryCursor() {
        try (var manager = new GameManager()) {
            var window = new GameWindow(manager);
            window.setLastMousePosX(50);
            window.setLastMousePosY(50);
            window.setMousePosX(50);
            window.setMousePosY(50);
            List<Hover> transitions = new ArrayList<>();
            var button = new Button(window);
            button.init(0, 0, 20, 20);
            recordTransitions(button, transitions);
            try (var tree = new GameWindowComponentTree(manager, new Panel(window))) {
                tree.getRoot().newNode(button);
                tree.update();
                assertEquals(List.of(), transitions);

                button.setLeftTopPos(40, 40);
                tree.update();
                tree.update();
                button.setSize(5, 5);
                tree.update();
                tree.update();

                assertEquals(List.of(new Hover(true, 50, 50), new Hover(false, 50, 50)), transitions);
            }
        }
    }

    @Test
    void repeatedUpdatesOfOneCursorSampleDoNotRepeatItsTransition() {
        try (var manager = new GameManager()) {
            var window = new GameWindow(manager);
            window.setMousePosX(30);
            window.setMousePosY(30);
            List<Hover> transitions = new ArrayList<>();
            var button = new Button(window);
            button.init(20, 20, 20, 20);
            recordTransitions(button, transitions);
            try (var tree = new GameWindowComponentTree(manager, new Panel(window))) {
                tree.getRoot().newNode(button);
                tree.update();
                tree.update();

                window.setLastMousePosX(30);
                window.setLastMousePosY(30);
                window.setMousePosX(50);
                tree.update();
                tree.update();

                window.setLastMousePosX(50);
                var addedUnderTheCursor = new Button(window);
                addedUnderTheCursor.init(45, 20, 20, 20);
                recordTransitions(addedUnderTheCursor, transitions);
                tree.getRoot().newNode(addedUnderTheCursor);
                tree.update();

                assertEquals(List.of(new Hover(true, 30, 30), new Hover(false, 50, 30)), transitions);
            }
        }
    }

    @Test
    void collapsedButtonsPassClicksThroughAndStopHovering() {
        try (var manager = new GameManager()) {
            var window = new GameWindow(manager);
            manager.getKeymap().put("GLFW_MOUSE_BUTTON_LEFT", "XENOAMESS_MOUSE_BUTTON_LEFT");
            window.setLastMousePosX(50);
            window.setLastMousePosY(30);
            window.setMousePosX(50);
            window.setMousePosY(30);
            List<Hover> transitions = new ArrayList<>();
            List<String> presses = new ArrayList<>();
            List<Float> upperReleases = new ArrayList<>();
            var upper = new Button(window);
            upper.init(50, 30, 0, 20);
            upper.setZ(1);
            recordTransitions(upper, transitions);
            upper.registerOnMouseButtonLeftDownCallback(event -> {
                presses.add("upper");
                return null;
            });
            upper.registerOnMouseButtonLeftUpCallback(event -> {
                upperReleases.add(event.getMousePosX());
                return event;
            });
            var lower = new Button(window);
            lower.init(0, 0, 100, 80);
            lower.registerOnMouseButtonLeftDownCallback(event -> {
                presses.add("lower");
                return null;
            });

            var root = new Panel(window);
            root.setCoordinateSystemMode(CoordinateSystemMode.Z_AXIS_MODE);
            try (var tree = new GameWindowComponentTree(manager, root)) {
                tree.getRoot().newNode(lower);
                tree.getRoot().newNode(upper);
                tree.update();
                var firstHover = List.copyOf(transitions);
                mouse(tree, GLFW_PRESS);
                mouse(tree, GLFW_RELEASE);

                upper.setWidth(20);
                tree.update();
                tree.update();
                mouse(tree, GLFW_PRESS);

                upper.setHeight(0);
                tree.update();
                tree.update();
                int releasesBeforeCollapse = upperReleases.size();
                mouse(tree, GLFW_RELEASE);
                int releasesDuringCollapse = upperReleases.size() - releasesBeforeCollapse;
                mouse(tree, GLFW_PRESS);
                mouse(tree, GLFW_RELEASE);

                assertAll(
                        () -> assertEquals(List.of(), firstHover),
                        () -> assertEquals(List.of("lower", "upper", "lower"), presses),
                        () -> assertEquals(List.of(new Hover(true, 50, 30), new Hover(false, 50, 30)), transitions),
                        () -> assertEquals(1, releasesDuringCollapse));
            }
        }
    }

    private static void mouse(GameWindowComponentTree tree, int action) {
        tree.process(new MouseButtonEvent(0, GLFW_MOUSE_BUTTON_LEFT, action, 0, 50, 30));
    }

    private static void recordTransitions(Button button, List<Hover> transitions) {
        button.registerOnMouseEnterAreaCallback(event -> {
            transitions.add(new Hover(true, event.getMousePosX(), event.getMousePosY()));
            return null;
        });
        button.registerOnMouseLeaveAreaCallback(event -> {
            transitions.add(new Hover(false, event.getMousePosX(), event.getMousePosY()));
            return null;
        });
    }

    private record Hover(boolean entered, float x, float y) {
    }
}
