package com.xenoamess.cyan_potion.base.game_window_components.controllable_game_window_components;

import com.xenoamess.cyan_potion.base.GameManager;
import com.xenoamess.cyan_potion.base.GameWindow;
import com.xenoamess.cyan_potion.base.game_window_components.GameWindowComponentTree;
import com.xenoamess.cyan_potion.base.game_window_components.GameWindowComponentTreeNode;
import com.xenoamess.cyan_potion.base.io.input.mouse.MouseButtonEvent;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.lwjgl.glfw.GLFW.GLFW_MOUSE_BUTTON_LEFT;
import static org.lwjgl.glfw.GLFW.GLFW_PRESS;

class PanelAdmissionTest {
    @Test
    void addingAnExistingButtonCannotDuplicateItOrGiveAnotherPanelItsLifecycle() {
        try (var manager = new GameManager()) {
            var window = setupWindow(manager);
            try (var tree = new GameWindowComponentTree(manager, new Panel(window))) {
                var owner = new Panel(window);
                var other = new Panel(window);
                tree.getRoot().newNode(owner);
                tree.getRoot().newNode(other);
                var clicks = new AtomicInteger();
                var button = buttonAt(window, 0, clicks);
                assertTrue(owner.addContent(button));
                var node = button.getGameWindowComponentTreeNode();

                boolean duplicate = owner.addContent(button);
                boolean foreign = other.addContent(button);
                other.close();
                click(tree, 10);

                assertAll(
                        () -> assertFalse(duplicate),
                        () -> assertFalse(foreign),
                        () -> assertEquals(List.of(button), owner.getContents()),
                        () -> assertTrue(other.getContents().isEmpty()),
                        () -> assertTrue(node.isAlive()),
                        () -> assertSame(node, button.getGameWindowComponentTreeNode()),
                        () -> assertEquals(1, clicks.get()));
            }
        }
    }

    @Test
    void singlePanelKeepsItsExistingButtonWhenAReplacementHasAnOwner() {
        try (var manager = new GameManager()) {
            var window = setupWindow(manager);
            try (var tree = new GameWindowComponentTree(manager, new Panel(window))) {
                var owner = new Panel(window);
                var single = new SingleContentPanel(window);
                tree.getRoot().newNode(owner);
                tree.getRoot().newNode(single);
                var foreignClicks = new AtomicInteger();
                var originalClicks = new AtomicInteger();
                var foreign = buttonAt(window, 0, foreignClicks);
                var original = buttonAt(window, 40, originalClicks);
                assertTrue(owner.addContent(foreign));
                assertTrue(single.addContent(original));

                boolean replaced = single.addContent(foreign);
                click(tree, 10);
                click(tree, 50);

                assertAll(
                        () -> assertFalse(replaced),
                        () -> assertEquals(List.of(original), single.getContents()),
                        () -> assertTrue(original.getGameWindowComponentTreeNode().isAlive()),
                        () -> assertEquals(1, foreignClicks.get()),
                        () -> assertEquals(1, originalClicks.get()));
            }
        }
    }

    @Test
    void singlePanelKeepsItsButtonWhenAnotherWindowSuppliesAReplacement() {
        try (var manager = new GameManager()) {
            var window = setupWindow(manager);
            var otherWindow = new GameWindow(manager);
            otherWindow.setLogicWindowSize(32, 32);
            var panel = new SingleContentPanel(window);
            try (var tree = new GameWindowComponentTree(manager, panel)) {
                var localClicks = new AtomicInteger();
                var foreignClicks = new AtomicInteger();
                var localButton = buttonAt(window, 0, localClicks);
                var foreignButton = buttonAt(otherWindow, 40, foreignClicks);
                assertTrue(panel.addContent(localButton));
                var original = localButton.getGameWindowComponentTreeNode();

                boolean accepted = panel.addContent(foreignButton);
                click(tree, 10);
                click(tree, 50);

                assertAll(
                        () -> assertFalse(accepted),
                        () -> assertEquals(List.of(localButton), panel.getContents()),
                        () -> assertSame(original, localButton.getGameWindowComponentTreeNode()),
                        () -> assertTrue(original.isAlive()),
                        () -> assertNull(foreignButton.getGameWindowComponentTreeNode()),
                        () -> assertEquals(1, localClicks.get()),
                        () -> assertEquals(0, foreignClicks.get()));
            }
        }
    }

    @Test
    void aFailedAttachmentLeavesTheContentListConsistentWithTheTree() {
        try (var manager = new GameManager(); var panel = new Panel(new GameWindow(manager))) {
            var failure = new IllegalStateException("attachment failed");
            var button = new Button(panel.getGameWindow()) {
                @Override
                public void addToGameWindowComponentTree(GameWindowComponentTreeNode parent) {
                    throw failure;
                }
            };

            assertSame(failure, assertThrows(IllegalStateException.class, () -> panel.addContent(button)));
            assertTrue(panel.getContents().isEmpty());
            assertNull(button.getGameWindowComponentTreeNode());

            var attachedButton = new Button(panel.getGameWindow()) {
                @Override
                public void addToGameWindowComponentTree(GameWindowComponentTreeNode parent) {
                    super.addToGameWindowComponentTree(parent);
                    throw failure;
                }
            };
            assertSame(failure, assertThrows(IllegalStateException.class, () -> panel.addContent(attachedButton)));
            assertEquals(List.of(attachedButton), panel.getContents());
            assertTrue(attachedButton.getGameWindowComponentTreeNode().isAlive());
        }
    }

    @Test
    void deferredContentIsRegisteredOnlyOnceBeforeTheTreeAttachesIt() {
        try (var manager = new GameManager() {
            private final GameWindow window = new GameWindow(this);

            @Override
            public GameWindow getGameWindow() {
                return window;
            }
        }; var deferredTree = new GameWindowComponentTree(manager); var panel = new Panel(manager.getGameWindow()) {
            @Override
            protected GameWindowComponentTree getSubGameWindowComponentTree() {
                return deferredTree;
            }
        }) {
            var button = new Button(manager.getGameWindow());
            assertTrue(panel.addContent(button));
            assertFalse(panel.addContent(button));

            deferredTree.init();
            assertFalse(panel.addContent(button));
            assertTrue(panel.update());
            assertEquals(List.of(button), panel.getContents());
            assertSame(deferredTree, button.getGameWindowComponentTreeNode().getGameWindowComponentTree());
        }
    }

    private static GameWindow setupWindow(GameManager manager) {
        manager.getKeymap().put("GLFW_MOUSE_BUTTON_LEFT", "XENOAMESS_MOUSE_BUTTON_LEFT");
        return new GameWindow(manager);
    }

    private static Button buttonAt(GameWindow window, int x, AtomicInteger clicks) {
        var button = new Button(window);
        button.init(x, 0, 20, 20);
        button.registerOnMouseButtonLeftDownCallback(event -> {
            clicks.incrementAndGet();
            return null;
        });
        return button;
    }

    private static void click(GameWindowComponentTree tree, int x) {
        tree.process(new MouseButtonEvent(0, GLFW_MOUSE_BUTTON_LEFT, GLFW_PRESS, 0, x, 10));
    }
}
