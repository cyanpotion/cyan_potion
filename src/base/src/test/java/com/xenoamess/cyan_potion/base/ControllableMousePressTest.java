package com.xenoamess.cyan_potion.base;

import com.xenoamess.cyan_potion.base.game_window_components.controllable_game_window_components.Button;
import com.xenoamess.cyan_potion.base.io.input.key.Key;
import com.xenoamess.cyan_potion.base.io.input.key.Keymap;
import com.xenoamess.cyan_potion.base.io.input.mouse.MouseButtonEvent;
import com.xenoamess.cyan_potion.base.setting_file.GameSettings;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.lwjgl.glfw.GLFW.GLFW_MOUSE_BUTTON_LEFT;
import static org.lwjgl.glfw.GLFW.GLFW_MOUSE_BUTTON_MIDDLE;
import static org.lwjgl.glfw.GLFW.GLFW_MOUSE_BUTTON_RIGHT;
import static org.lwjgl.glfw.GLFW.GLFW_PRESS;
import static org.lwjgl.glfw.GLFW.GLFW_RELEASE;

class ControllableMousePressTest {
    private static final List<Integer> BUTTONS = List.of(
            GLFW_MOUSE_BUTTON_LEFT, GLFW_MOUSE_BUTTON_RIGHT, GLFW_MOUSE_BUTTON_MIDDLE);

    @Test
    void reactivatingAComponentDoesNotResumePreviousMousePresses() {
        try (var manager = new HeadlessGameManager()) {
            var button = new Button(manager.getGameWindow());
            button.init(0, 0, 20, 20);
            var held = new ArrayList<Integer>();
            var released = new ArrayList<Integer>();
            button.registerOnMouseButtonLeftPressingCallback(event -> {
                held.add(GLFW_MOUSE_BUTTON_LEFT);
                return null;
            });
            button.registerOnMouseButtonRightPressingCallback(event -> {
                held.add(GLFW_MOUSE_BUTTON_RIGHT);
                return null;
            });
            button.registerOnMouseButtonMiddlePressingCallback(event -> {
                held.add(GLFW_MOUSE_BUTTON_MIDDLE);
                return null;
            });
            button.registerOnMouseButtonLeftUpCallback(event -> {
                released.add(event.getKey());
                return null;
            });
            button.registerOnMouseButtonRightUpCallback(event -> {
                released.add(event.getKey());
                return null;
            });
            button.registerOnMouseButtonMiddleUpCallback(event -> {
                released.add(event.getKey());
                return null;
            });

            var tree = manager.getGameWindowComponentTree();
            tree.getRoot().newNode(button);
            manager.sendMouseButtons(GLFW_PRESS);
            tree.update();
            assertEquals(BUTTONS, held);

            button.setActive(false);
            manager.sendMouseButtons(GLFW_RELEASE);
            for (int code : BUTTONS) {
                assertFalse(manager.getKeymap().isKeyDownRaw(new Key(Key.TYPE_MOUSE, code)));
            }
            assertEquals(List.of(), released);

            button.setActive(true);
            tree.update();
            assertEquals(BUTTONS, held);

            held.clear();
            manager.sendMouseButtons(GLFW_PRESS);
            tree.update();
            manager.sendMouseButtons(GLFW_RELEASE);
            tree.update();
            assertEquals(BUTTONS, held);
            assertEquals(BUTTONS, released);
        }
    }

    private static class HeadlessGameManager extends GameManager {
        private final GameWindow window = new GameWindow(this) {
            @Override
            public void pollEvents() {
            }

            @Override
            MouseButtonEvent readMouseButtonEvent(long handle, int button, int action, int mods) {
                return new MouseButtonEvent(handle, button, action, mods, 10, 10);
            }
        };

        HeadlessGameManager() {
            getDataCenter().setGameSettings(new GameSettings(null));
            getGameWindowComponentTree().init();
            getKeymap().put(new Key(Key.TYPE_MOUSE, GLFW_MOUSE_BUTTON_LEFT), new Key(Keymap.XENOAMESS_MOUSE_BUTTON_LEFT));
            getKeymap().put(new Key(Key.TYPE_MOUSE, GLFW_MOUSE_BUTTON_RIGHT), new Key(Keymap.XENOAMESS_MOUSE_BUTTON_RIGHT));
            getKeymap().put(new Key(Key.TYPE_MOUSE, GLFW_MOUSE_BUTTON_MIDDLE), new Key(Keymap.XENOAMESS_MOUSE_BUTTON_MIDDLE));
        }

        @Override
        public GameWindow getGameWindow() {
            return window;
        }

        void sendMouseButtons(int action) {
            for (int code : BUTTONS) {
                getCallbackManager().getMouseButtonCallback().invoke(0, code, action, 0);
            }
            solveEvents();
        }
    }
}
