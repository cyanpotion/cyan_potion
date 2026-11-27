package com.xenoamess.cyan_potion.base.game_window_components.controllable_game_window_components;

import com.xenoamess.cyan_potion.base.GameManager;
import com.xenoamess.cyan_potion.base.GameWindow;
import com.xenoamess.cyan_potion.base.game_window_components.GameWindowComponentTree;
import com.xenoamess.cyan_potion.base.io.input.mouse.MouseButtonEvent;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BiConsumer;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.lwjgl.glfw.GLFW.GLFW_MOUSE_BUTTON_LEFT;
import static org.lwjgl.glfw.GLFW.GLFW_PRESS;
import static org.lwjgl.glfw.GLFW.GLFW_RELEASE;

class PanelRemovalTest {
    @Test
    void bothRemovalMethodsDetachTheButtonWhenItsCloseCallbackThrows() {
        assertAll(
                () -> assertRemovesFailedButton((panel, button) -> panel.removeContent(0)),
                () -> assertRemovesFailedButton(Panel::removeContent));
    }

    private static void assertRemovesFailedButton(BiConsumer<Panel, Button> removeButton) {
        try (var manager = new GameManager()) {
            var window = new GameWindow(manager);
            manager.getKeymap().put("GLFW_MOUSE_BUTTON_LEFT", "XENOAMESS_MOUSE_BUTTON_LEFT");
            var panel = new Panel(window);
            try (var tree = new GameWindowComponentTree(manager, panel)) {
                var failure = new IllegalStateException("Button cleanup failed");
                var throwsOnClose = new AtomicBoolean(true);
                var removed = new Button(window) {
                    @Override
                    public void close() {
                        if (throwsOnClose.get()) {
                            throw failure;
                        }
                        super.close();
                    }
                };
                var remaining = new Button(window);
                var removedClicks = new AtomicInteger();
                var remainingClicks = new AtomicInteger();
                addButton(panel, removed, 0, removedClicks);
                addButton(panel, remaining, 40, remainingClicks);
                var removedNode = removed.getGameWindowComponentTreeNode();
                var parent = removedNode.getParent();

                try {
                    assertSame(failure, assertThrows(IllegalStateException.class, () -> removeButton.accept(panel, removed)));
                } finally {
                    throwsOnClose.set(false);
                }
                click(tree, 10);
                click(tree, 50);

                assertAll(
                        () -> assertEquals(List.of(remaining), panel.getContents()),
                        () -> assertEquals(List.of(remaining.getGameWindowComponentTreeNode()), parent.getChildren()),
                        () -> assertFalse(removedNode.isAlive()),
                        () -> assertEquals(0, removedClicks.get()),
                        () -> assertEquals(1, remainingClicks.get()));
            }
        }
    }

    private static void addButton(Panel panel, Button button, int left, AtomicInteger clicks) {
        button.init(left, 0, 20, 20);
        button.registerOnMouseButtonLeftDownCallback(event -> {
            clicks.incrementAndGet();
            return null;
        });
        panel.addContent(button);
    }

    private static void click(GameWindowComponentTree tree, int x) {
        tree.process(new MouseButtonEvent(0, GLFW_MOUSE_BUTTON_LEFT, GLFW_PRESS, 0, x, 10));
        tree.process(new MouseButtonEvent(0, GLFW_MOUSE_BUTTON_LEFT, GLFW_RELEASE, 0, x, 10));
    }
}
