package com.xenoamess.cyan_potion.base.game_window_components.controllable_game_window_components;

import com.xenoamess.cyan_potion.base.GameManager;
import com.xenoamess.cyan_potion.base.GameWindow;
import com.xenoamess.cyan_potion.base.game_window_components.GameWindowComponentTree;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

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
