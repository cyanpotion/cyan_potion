package com.xenoamess.cyan_potion.base.io.input.gamepad;

import com.xenoamess.cyan_potion.base.GameManager;
import com.xenoamess.cyan_potion.base.GameWindow;
import com.xenoamess.cyan_potion.base.game_window_components.AbstractGameWindowComponent;
import com.xenoamess.cyan_potion.base.io.input.key.Key;
import com.xenoamess.cyan_potion.base.setting_file.GameSettings;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.lwjgl.glfw.GLFW.GLFW_PRESS;
import static org.lwjgl.glfw.GLFW.GLFW_RELEASE;
import static org.lwjgl.glfw.GLFW.GLFW_REPEAT;

class GamepadButtonOwnershipTest {
    private static final int BUTTON = JamepadGamepadData.JAMEPAD_KEY_A;
    private static final int TRIGGER = JamepadGamepadData.JAMEPAD_KEY_RT;

    @Test
    void releasesAGamepadKeyOnlyAfterBothDevicesReleaseIt() {
        var manager = new TestGameManager();
        var first = new TestDevice();
        var second = new TestDevice();
        var mapped = new Key(123);
        manager.getKeymap().put(new Key(Key.TYPE_GAMEPAD, BUTTON), mapped);

        List<Boolean> mappedStates = new ArrayList<>();
        var listener = new TestComponent(manager.getGameWindow());
        listener.registerProcessor(GamepadButtonEvent.class, event -> {
            mappedStates.add(manager.getKeymap().isKeyDown(mapped));
            return null;
        });
        manager.getGameWindowComponentTree().getRoot().newNode(listener);

        manager.eventListAdd(new GamepadButtonEvent(0, BUTTON, GLFW_PRESS, first));
        manager.eventListAdd(new GamepadButtonEvent(0, BUTTON, GLFW_PRESS, second));
        manager.eventListAdd(new GamepadButtonEvent(0, BUTTON, GLFW_RELEASE, first));
        manager.eventListAdd(new GamepadButtonEvent(0, BUTTON, GLFW_RELEASE, second));
        manager.solveEvents();

        assertEquals(List.of(true, true, true, false), mappedStates);
    }

    @Test
    void disconnectEmitsOrderedReleasesAndReconnectEmitsNewPresses() {
        var manager = new TestGameManager();
        var window = manager.getGameWindow();
        var first = new TestDevice();
        var second = new TestDevice();
        var left = new TestGamepadData(first);
        var right = new TestGamepadData(second);
        var rawButton = new Key(Key.TYPE_GAMEPAD, BUTTON);
        var rawTrigger = new Key(Key.TYPE_GAMEPAD, TRIGGER);

        List<GamepadButtonEvent> events = new ArrayList<>();
        var listener = new TestComponent(window);
        listener.registerProcessor(GamepadButtonEvent.class, event -> {
            events.add(event);
            return null;
        });
        manager.getGameWindowComponentTree().getRoot().newNode(listener);

        first.buttonPressed = true;
        first.triggerPressed = true;
        second.buttonPressed = true;
        left.update(window);
        right.update(window);
        first.connected = false;
        left.update(window);
        left.update(window);
        manager.solveEvents();

        assertEquals(List.of(BUTTON, TRIGGER, BUTTON, BUTTON, TRIGGER),
                events.stream().map(GamepadButtonEvent::getKey).toList());
        assertEquals(List.of(GLFW_PRESS, GLFW_PRESS, GLFW_PRESS, GLFW_RELEASE, GLFW_RELEASE),
                events.stream().map(GamepadButtonEvent::getAction).toList());
        assertSame(first, events.get(3).getGamepadDevice());
        assertSame(first, events.get(4).getGamepadDevice());
        assertTrue(manager.getKeymap().isKeyDownRaw(rawButton));
        assertFalse(manager.getKeymap().isKeyDownRaw(rawTrigger));

        events.clear();
        right.update(window);
        first.connected = true;
        left.update(window);
        second.connected = false;
        right.update(window);
        manager.solveEvents();
        assertEquals(List.of(GLFW_REPEAT, GLFW_PRESS, GLFW_PRESS, GLFW_RELEASE),
                events.stream().map(GamepadButtonEvent::getAction).toList());
        assertTrue(manager.getKeymap().isKeyDownRaw(rawButton));
        assertTrue(manager.getKeymap().isKeyDownRaw(rawTrigger));

        first.buttonPressed = false;
        first.triggerPressed = false;
        left.update(window);
        manager.solveEvents();
        assertFalse(manager.getKeymap().isKeyDownRaw(rawButton));
        assertFalse(manager.getKeymap().isKeyDownRaw(rawTrigger));
    }

    @Test
    void closesGamepadsThroughOrderedReleasesAndStopsPollingRetiredDevices() {
        try (var manager = new TestGameManager()) {
            var input = manager.getGamepadInputManager();
            var first = new TestDevice();
            var second = new TestDevice();
            var firstData = new TestGamepadData(first);
            var secondData = new TestGamepadData(second);
            var rawButton = new Key(Key.TYPE_GAMEPAD, BUTTON);
            first.buttonPressed = true;
            second.buttonPressed = true;
            input.getGamepadDatas().add(firstData);
            input.getGamepadDatas().add(secondData);

            List<GamepadButtonEvent> events = new ArrayList<>();
            List<Boolean> down = new ArrayList<>();
            var listener = new TestComponent(manager.getGameWindow());
            listener.registerProcessor(GamepadButtonEvent.class, event -> {
                events.add(event);
                down.add(manager.getKeymap().isKeyDownRaw(rawButton));
                return null;
            });
            manager.getGameWindowComponentTree().getRoot().newNode(listener);

            input.update();
            manager.solveEvents();
            assertTrue(manager.getKeymap().isKeyDownRaw(rawButton));

            input.close();
            input.close();
            input.update();
            manager.solveEvents();

            assertAll(
                    () -> assertEquals(List.of(GLFW_PRESS, GLFW_PRESS, GLFW_RELEASE, GLFW_RELEASE),
                            events.stream().map(GamepadButtonEvent::getAction).toList()),
                    () -> assertEquals(List.of(true, true, true, false), down),
                    () -> assertSame(first, events.get(2).getGamepadDevice()),
                    () -> assertSame(second, events.get(3).getGamepadDevice()),
                    () -> assertFalse(manager.getKeymap().isKeyDownRaw(rawButton)),
                    () -> assertTrue(input.getGamepadDatas().isEmpty()),
                    () -> assertEquals(1, first.polls),
                    () -> assertEquals(1, second.polls),
                    () -> assertEquals(1, firstData.resets),
                    () -> assertEquals(1, secondData.resets));

            events.clear();
            var replacement = new TestDevice();
            replacement.buttonPressed = true;
            input.getGamepadDatas().add(new TestGamepadData(replacement));
            input.update();
            manager.solveEvents();

            assertEquals(List.of(GLFW_PRESS), events.stream().map(GamepadButtonEvent::getAction).toList());
            assertSame(replacement, events.get(0).getGamepadDevice());
            assertTrue(manager.getKeymap().isKeyDownRaw(rawButton));
        }
    }

    private static final class TestGamepadData extends AbstractGamepadData {
        private final TestDevice device;
        private int resets;

        private TestGamepadData(TestDevice device) {
            super(device);
            this.device = device;
        }

        @Override
        public void updateGamepadStatus(GameWindow window) {
            updateButton(window, BUTTON, device.buttonPressed);
            updateButton(window, TRIGGER, device.triggerPressed);
        }

        @Override
        public void reset() {
            resets++;
        }
    }

    private static final class TestDevice extends AbstractGamepadDevice {
        private boolean connected = true;
        private boolean buttonPressed;
        private boolean triggerPressed;
        private int polls;

        @Override
        public void update() {
            polls++;
        }

        @Override
        public boolean isConnected() {
            return connected;
        }

        @Override
        public void setVibration(int leftVibration, int rightVibration) {
        }
    }

    private static final class TestComponent extends AbstractGameWindowComponent {
        private TestComponent(GameWindow window) {
            super(window);
        }

        @Override
        protected void initProcessors() {
        }
    }

    private static final class TestGameManager extends GameManager {
        private final GameWindow window = new GameWindow(this) {
            @Override
            public void pollEvents() {
            }
        };

        private TestGameManager() {
            getDataCenter().setGameSettings(new GameSettings(null));
            getGameWindowComponentTree().init();
        }

        @Override
        public GameWindow getGameWindow() {
            return window;
        }
    }
}
