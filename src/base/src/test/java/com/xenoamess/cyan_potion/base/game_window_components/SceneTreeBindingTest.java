package com.xenoamess.cyan_potion.base.game_window_components;

import com.xenoamess.cyan_potion.base.GameManager;
import com.xenoamess.cyan_potion.base.GameWindow;
import com.xenoamess.cyan_potion.base.events.WindowResizeEvent;
import com.xenoamess.cyan_potion.base.io.input.mouse.MouseButtonEvent;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.TimeUnit;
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

class SceneTreeBindingTest {
    @Test
    void rejectsDuplicateChildAndRootBindingsWithoutChangingDispatch() {
        try (var game = new GameManager()) {
            var window = new GameWindow(game);
            try (var tree = new GameWindowComponentTree(game, new TestComponent(window))) {
                var root = tree.getRoot();
                var left = root.newNode(new TestComponent(window));
                var right = root.newNode(new TestComponent(window));
                var shared = new TestComponent(window);
                var inputs = new AtomicInteger();
                shared.registerProcessor(WindowResizeEvent.class, event -> {
                    inputs.incrementAndGet();
                    return null;
                });
                var original = left.newNode(shared);

                assertAll(
                        () -> assertThrows(IllegalStateException.class, () -> right.newNode(shared)),
                        () -> assertThrows(IllegalStateException.class, () -> new GameWindowComponentTree(game, shared)),
                        () -> assertSame(original, shared.getGameWindowComponentTreeNode()),
                        () -> assertEquals(List.of(original), left.getChildren()),
                        () -> assertTrue(right.getChildren().isEmpty()),
                        () -> {
                            tree.process(new WindowResizeEvent(0, 640, 480));
                            assertEquals(1, inputs.get());
                        });

                right.close();
                assertSame(original, tree.leafNodesFirst());
            }
        }
    }

    @Test
    void aDifferentWindowCannotReceiveInputThroughThisTree() {
        try (var game = new GameManager(); var otherGame = new GameManager()) {
            var window = new GameWindow(game);
            var otherWindow = new GameWindow(game);
            otherWindow.setLogicWindowSize(64, 64);
            var otherRoot = new TestComponent(new GameWindow(otherGame));

            try (var tree = new GameWindowComponentTree(game, new TestComponent(window))) {
                var root = tree.getRoot();
                var local = new TestComponent(window);
                var foreign = new TestComponent(otherWindow);
                var localClicks = new AtomicInteger();
                var foreignClicks = new AtomicInteger();
                local.registerProcessor(MouseButtonEvent.class, event -> {
                    localClicks.incrementAndGet();
                    return event;
                });
                foreign.registerProcessor(MouseButtonEvent.class, event -> {
                    foreignClicks.incrementAndGet();
                    return event;
                });
                root.newNode(local);
                var children = root.getChildren();

                assertAll(
                        () -> assertThrows(IllegalArgumentException.class, () -> root.newNode(foreign)),
                        () -> assertThrows(IllegalArgumentException.class, () -> {
                            try (var invalidTree = new GameWindowComponentTree(game, otherRoot)) {
                                assertSame(otherRoot, invalidTree.getRoot().getGameWindowComponent());
                            }
                        }),
                        () -> assertSame(children, root.getChildren()),
                        () -> assertNull(foreign.getGameWindowComponentTreeNode()),
                        () -> {
                            tree.process(new MouseButtonEvent(0, GLFW_MOUSE_BUTTON_LEFT, GLFW_PRESS, 0, 180, 20));
                            assertEquals(1, localClicks.get());
                            assertEquals(0, foreignClicks.get());
                        });
            }
        }
    }

    @Test
    void childListAppendCannotChangeTheParentOrDuplicateDispatch() {
        try (var game = new GameManager()) {
            var window = new GameWindow(game);
            try (var tree = new GameWindowComponentTree(game, new TestComponent(window))) {
                var root = tree.getRoot();
                var owner = root.newNode(new TestComponent(window));
                var other = root.newNode(new TestComponent(window));
                var target = new TestComponent(window);
                var inputs = new AtomicInteger();
                target.registerProcessor(WindowResizeEvent.class, event -> {
                    inputs.incrementAndGet();
                    return null;
                });
                var child = owner.newNode(target);
                var children = owner.getChildren();
                var sorted = owner.getSortedChildren();

                assertAll(
                        () -> assertThrows(IllegalArgumentException.class, () -> other.childrenAdd(child)),
                        () -> {
                            owner.childrenAdd(child);
                            assertSame(children, owner.getChildren());
                            assertSame(sorted, owner.getSortedChildren());
                        },
                        () -> {
                            tree.process(new WindowResizeEvent(0, 640, 480));
                            assertEquals(1, inputs.get());
                        },
                        () -> assertFalse(other.deleteNode(child)),
                        () -> assertTrue(child.isAlive()),
                        () -> assertSame(owner, child.getParent()),
                        () -> assertSame(child, target.getGameWindowComponentTreeNode()));
            }
        }
    }

    @Test
    void childListAppendRejectsAClosedNode() {
        try (var game = new GameManager()) {
            var window = new GameWindow(game);
            try (var tree = new GameWindowComponentTree(game, new TestComponent(window))) {
                var owner = tree.getRoot().newNode(new TestComponent(window));
                var child = owner.newNode(new TestComponent(window));
                owner.childrenRemove(child);
                assertTrue(owner.getChildren().isEmpty());
                owner.childrenAdd(child);
                assertEquals(List.of(child), owner.getChildren());
                assertSame(child, tree.leafNodesFirst());
                child.close();

                assertAll(
                        () -> assertThrows(IllegalStateException.class, () -> owner.childrenAdd(child)),
                        () -> assertTrue(owner.getChildren().isEmpty()),
                        () -> assertTrue(owner.getSortedChildren().isEmpty()),
                        () -> assertSame(owner, tree.leafNodesFirst()));
            }
        }
    }

    @Test
    void concurrentParentsCannotBothAttachTheSameComponent() throws Exception {
        try (var game = new GameManager()) {
            var window = new GameWindow(game);
            try (var tree = new GameWindowComponentTree(game, new TestComponent(window))) {
                var left = tree.getRoot().newNode(new TestComponent(window));
                var right = tree.getRoot().newNode(new TestComponent(window));
                var shared = new TestComponent(window);
                var barrier = new CyclicBarrier(2);
                var workers = game.getScheduledExecutorService();

                var first = workers.submit(() -> attemptBinding(barrier, left, shared));
                var second = workers.submit(() -> attemptBinding(barrier, right, shared));
                var firstNode = first.get(5, TimeUnit.SECONDS);
                var secondNode = second.get(5, TimeUnit.SECONDS);

                assertTrue((firstNode == null) ^ (secondNode == null));
                assertSame(firstNode == null ? secondNode : firstNode, shared.getGameWindowComponentTreeNode());
                assertEquals(1, left.getChildren().size() + right.getChildren().size());
            }
        }
    }

    private static GameWindowComponentTreeNode attemptBinding(CyclicBarrier barrier, GameWindowComponentTreeNode parent,
                                                             AbstractGameWindowComponent component) throws Exception {
        barrier.await(5, TimeUnit.SECONDS);
        try {
            return parent.newNode(component);
        } catch (IllegalStateException duplicate) {
            return null;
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
}
