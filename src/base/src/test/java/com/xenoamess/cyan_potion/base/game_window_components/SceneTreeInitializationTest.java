package com.xenoamess.cyan_potion.base.game_window_components;

import com.xenoamess.cyan_potion.base.GameManager;
import com.xenoamess.cyan_potion.base.GameWindow;
import com.xenoamess.cyan_potion.base.io.input.mouse.MouseButtonEvent;
import org.junit.jupiter.api.Test;

import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.lwjgl.glfw.GLFW.GLFW_MOUSE_BUTTON_LEFT;
import static org.lwjgl.glfw.GLFW.GLFW_PRESS;

class SceneTreeInitializationTest {
    @Test
    void repeatedInitializationPreservesTheExistingSceneAndItsClose() {
        try (var manager = new WindowedManager()) {
            var tree = manager.getGameWindowComponentTree();
            tree.init();
            var originalRoot = tree.getRoot();
            var probe = new Probe(manager.getGameWindow());
            var originalLeaf = originalRoot.newNode(probe);

            tree.init();
            var rootAfterInit = tree.getRoot();
            var leafAfterInit = tree.leafNodesFirst();
            exerciseTree(tree);
            tree.close();
            tree.init();

            assertAll(
                    () -> assertSame(originalRoot, rootAfterInit),
                    () -> assertSame(originalLeaf, leafAfterInit),
                    () -> assertEquals(1, probe.events),
                    () -> assertEquals(1, probe.updates),
                    () -> assertEquals(1, probe.draws),
                    () -> assertEquals(1, probe.closes),
                    () -> assertFalse(originalLeaf.isAlive()),
                    () -> assertSame(originalRoot, tree.getRoot()));
        }
    }

    @Test
    void initializationUsesTheRootProvidedToTheConstructor() {
        try (var manager = new WindowedManager()) {
            var customRoot = new Probe(manager.getGameWindow());
            try (var tree = new GameWindowComponentTree(manager, customRoot)) {
                tree.init();
                exerciseTree(tree);
                assertAll(
                        () -> assertSame(customRoot, tree.getRoot().getGameWindowComponent()),
                        () -> assertEquals(1, customRoot.events),
                        () -> assertEquals(1, customRoot.updates),
                        () -> assertEquals(1, customRoot.draws));
            }
        }
    }

    @Test
    void concurrentInitializationRequestsOnlyCreateOneRoot() throws Exception {
        try (var manager = new WindowedManager()) {
            var tree = manager.getGameWindowComponentTree();
            var ready = new CyclicBarrier(2);
            var workers = manager.getScheduledExecutorService();
            var first = workers.submit(() -> {
                ready.await(5, TimeUnit.SECONDS);
                tree.init();
                return tree.getRoot();
            });
            var second = workers.submit(() -> {
                ready.await(5, TimeUnit.SECONDS);
                tree.init();
                return tree.getRoot();
            });
            var firstRoot = first.get(5, TimeUnit.SECONDS);
            var secondRoot = second.get(5, TimeUnit.SECONDS);

            assertAll(
                    () -> assertSame(firstRoot, secondRoot),
                    () -> assertEquals(1, manager.windowRequests.get()));
        }
    }

    private static void exerciseTree(GameWindowComponentTree tree) {
        tree.process(new MouseButtonEvent(0, GLFW_MOUSE_BUTTON_LEFT, GLFW_PRESS, 0, 30, 40));
        tree.update();
        tree.draw();
    }

    private static final class WindowedManager extends GameManager {
        private final GameWindow window = new GameWindow(this);
        private final AtomicInteger windowRequests = new AtomicInteger();

        @Override
        public GameWindow getGameWindow() {
            windowRequests.incrementAndGet();
            return window;
        }
    }

    private static final class Probe extends AbstractGameWindowComponent {
        private int events;
        private int updates;
        private int draws;
        private int closes;

        private Probe(GameWindow window) {
            super(window);
        }

        @Override
        protected void initProcessors() {
            registerProcessor(MouseButtonEvent.class, event -> {
                events++;
                return event;
            });
        }

        @Override
        public boolean update() {
            updates++;
            return true;
        }

        @Override
        public boolean draw() {
            draws++;
            return true;
        }

        @Override
        public void close() {
            closes++;
            super.close();
        }
    }
}
