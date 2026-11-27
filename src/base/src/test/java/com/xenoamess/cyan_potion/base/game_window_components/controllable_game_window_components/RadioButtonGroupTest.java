package com.xenoamess.cyan_potion.base.game_window_components.controllable_game_window_components;

import com.xenoamess.cyan_potion.base.GameManager;
import com.xenoamess.cyan_potion.base.GameWindow;
import com.xenoamess.cyan_potion.base.events.Event;
import com.xenoamess.cyan_potion.base.game_window_components.GameWindowComponentTree;
import com.xenoamess.cyan_potion.base.io.input.mouse.MouseButtonEvent;
import org.junit.jupiter.api.Test;

import java.lang.management.ManagementFactory;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;
import static org.lwjgl.glfw.GLFW.GLFW_MOUSE_BUTTON_LEFT;
import static org.lwjgl.glfw.GLFW.GLFW_PRESS;
import static org.lwjgl.glfw.GLFW.GLFW_RELEASE;

class RadioButtonGroupTest {
    @Test
    void radioPanelListsAndRemovesOnlyItsRadioButtons() {
        try (var manager = new GameManager(); var panel = new RadioButtonsPanel(new GameWindow(manager))) {
            var first = panel.createNewRadioButton("First", null, null);
            var help = new Button(panel.getGameWindow(), null, "Help");
            assertTrue(panel.addContent(help));
            var second = panel.createNewRadioButton("Second", null, null);
            var helpNode = help.getGameWindowComponentTreeNode();
            assertTrue(second.select());

            assertAll(
                    () -> assertEquals(List.of(first, second), panel.getRadioButtons()),
                    panel::removeAllRadioButtons
            );

            assertEquals(List.of(help), panel.getContents());
            assertSame(helpNode, help.getGameWindowComponentTreeNode());
            assertTrue(helpNode.isAlive());
            assertTrue(help.isAlive());
            assertFalse(first.isAlive());
            assertFalse(second.isAlive());
            assertTrue(panel.getSelectedRadioButtons().isEmpty());
        }
    }

    @Test
    void mouseAndGroupSelectionCanFinishWhileTheComponentHandlesInput() throws Exception {
        var manager = new GameManager();
        var window = new GameWindow(manager);
        var panel = new Panel(window);
        var tree = new GameWindowComponentTree(manager, panel);
        manager.getKeymap().put("GLFW_MOUSE_BUTTON_LEFT", "XENOAMESS_MOUSE_BUTTON_LEFT");
        var receivingMouse = new CountDownLatch(1);
        var groupLocked = new CountDownLatch(1);
        var group = new RadioButtonGroup() {
            @Override
            public synchronized boolean select(RadioButton button) {
                groupLocked.countDown();
                return super.select(button);
            }
        };
        var button = new RadioButton(window, group) {
            @Override
            protected Event processMouseButtonEventsInside(MouseButtonEvent event) {
                assertTrue(Thread.holdsLock(this));
                receivingMouse.countDown();
                await(groupLocked);
                return super.processMouseButtonEventsInside(event);
            }
        };
        button.init(0, 0, 30, 30);
        panel.addContent(button);
        var press = new MouseButtonEvent(0, GLFW_MOUSE_BUTTON_LEFT, GLFW_PRESS, 0, 10, 10);
        var click = new FutureTask<>(() -> tree.process(press));
        var programmatic = new FutureTask<>(() -> group.select(button));

        try {
            startDaemon(click, "radio-mouse-input");
            await(receivingMouse);
            startDaemon(programmatic, "radio-programmatic-selection");
            assertTrue(programmatic.get(5, TimeUnit.SECONDS));
            click.get(5, TimeUnit.SECONDS);
            assertFalse(button.isSelected());
            assertTrue(group.getSelectedRadioButtons().isEmpty());

            tree.process(new MouseButtonEvent(0, GLFW_MOUSE_BUTTON_LEFT, GLFW_RELEASE, 0, 10, 10));
            tree.process(press);
            assertTrue(button.isSelected());
            assertEquals(List.of(button), group.getSelectedRadioButtons());
        } catch (TimeoutException failure) {
            var deadlockedThreads = ManagementFactory.getThreadMXBean().findDeadlockedThreads();
            fail("Selection workers did not finish. Deadlocked threads " + Arrays.toString(deadlockedThreads), failure);
        } finally {
            if (click.isDone() && programmatic.isDone()) {
                try {
                    tree.close();
                } finally {
                    manager.close();
                }
            }
        }
    }

    @Test
    void buttonAndGroupSelectionPreserveTheirEvictionOrder() {
        try (var manager = new GameManager()) {
            var window = new GameWindow(manager);
            try (var group = new RadioButtonGroup(2)) {
                var first = new RadioButton(window, group);
                var second = new RadioButton(window, group);
                var third = new RadioButton(window, group);

                assertTrue(first.select());
                assertTrue(second.select());
                assertFalse(first.select());
                assertEquals(List.of(first, second), group.getSelectedRadioButtons());

                assertFalse(group.select(first));
                assertEquals(List.of(second, first), group.getSelectedRadioButtons());
                assertTrue(third.select());
                assertFalse(second.isSelected());
                assertEquals(List.of(first, third), group.getSelectedRadioButtons());
                var foreign = new RadioButtonGroup();
                assertThrows(IllegalArgumentException.class, () -> foreign.select(first));
                assertThrows(IllegalArgumentException.class, () -> foreign.deselect(first));
                assertTrue(first.isSelected());

                group.clear();
                assertFalse(first.isSelected());
                assertFalse(third.isSelected());
                assertTrue(group.getSelectedRadioButtons().isEmpty());
            }
        }
    }

    private static void await(CountDownLatch latch) {
        try {
            assertTrue(latch.await(5, TimeUnit.SECONDS));
        } catch (InterruptedException failure) {
            Thread.currentThread().interrupt();
            fail(failure);
        }
    }

    private static void startDaemon(Runnable task, String name) {
        var thread = new Thread(task, name);
        thread.setDaemon(true);
        thread.start();
    }
}
