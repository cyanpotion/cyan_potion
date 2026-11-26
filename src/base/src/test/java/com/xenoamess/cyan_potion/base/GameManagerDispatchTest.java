package com.xenoamess.cyan_potion.base;

import com.xenoamess.cyan_potion.base.events.Event;
import com.xenoamess.cyan_potion.base.events.MainThreadEvent;
import com.xenoamess.cyan_potion.base.game_window_components.AbstractGameWindowComponent;
import com.xenoamess.cyan_potion.base.io.DropFilesEvent;
import com.xenoamess.cyan_potion.base.io.input.key.Key;
import com.xenoamess.cyan_potion.base.io.input.keyboard.CharEvent;
import com.xenoamess.cyan_potion.base.io.input.keyboard.KeyboardEvent;
import com.xenoamess.cyan_potion.base.io.input.keyboard.TextEvent;
import com.xenoamess.cyan_potion.base.setting_file.GameSettings;
import org.junit.jupiter.api.Test;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_A;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_D;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_UNKNOWN;
import static org.lwjgl.glfw.GLFW.GLFW_PRESS;
import static org.lwjgl.glfw.GLFW.GLFW_RELEASE;

class GameManagerDispatchTest {
    @Test
    void pollsAndDispatchesOnTheOwnerThreadInOneBatch() {
        TestGameManager manager = new TestGameManager();
        List<String> calls = new ArrayList<>();
        Thread owner = Thread.currentThread();
        Event followUp = event(calls, "follow-up");
        manager.eventListAdd((MainThreadEvent) eventManager -> {
            calls.add("main-thread");
            return Set.of(followUp);
        });
        manager.eventListAdd(eventManager -> {
            assertSame(owner, Thread.currentThread());
            calls.add("ordinary");
            CompletableFuture.runAsync(() -> manager.eventListAdd(event(calls, "worker")))
                    .orTimeout(2, TimeUnit.SECONDS).join();
            manager.solveEvents();
            manager.delayMainThreadEventProcess(ignored -> {
                calls.add("deferred");
                manager.delayMainThreadEventProcess(later -> {
                    calls.add("later-deferred");
                    return later;
                }, Event.EMPTY);
                return followUp;
            }, Event.EMPTY);
            return Set.of(followUp);
        });
        manager.poll = () -> manager.eventListAdd(event(calls, "native-input"));

        manager.solveEvents();
        assertEquals(List.of("ordinary", "native-input", "main-thread", "deferred"), calls);
        manager.solveEvents();
        assertEquals(List.of("ordinary", "native-input", "main-thread", "deferred",
                "worker", "follow-up", "later-deferred"), calls);
    }

    @Test
    void exceptionDoesNotBlockTheCurrentOrNextBatch() {
        TestGameManager manager = new TestGameManager();
        List<String> calls = new ArrayList<>();
        manager.eventListAdd(eventManager -> {
            throw new IllegalStateException("Rejected by a component");
        });
        manager.eventListAdd(event(calls, "current"));
        manager.solveEvents();
        manager.eventListAdd(event(calls, "next"));
        manager.solveEvents();
        assertEquals(List.of("current", "next"), calls);
    }

    @Test
    void physicalKeyStateUsesPressReleaseAndMultipleBindings() {
        TestGameManager manager = new TestGameManager();
        var keymap = manager.getKeymap();
        Key mapped = new Key(123);
        keymap.put(new Key(Key.TYPE_KEY, GLFW_KEY_A), mapped);
        keymap.put(new Key(Key.TYPE_KEY, GLFW_KEY_D), mapped);
        List<Boolean> state = new ArrayList<>();
        AbstractGameWindowComponent component = new TestComponent(manager.getGameWindow());
        component.registerProcessor(KeyboardEvent.class, event -> {
            state.add(keymap.isKeyDown(mapped));
            return null;
        });
        manager.getGameWindowComponentTree().getRoot().newNode(component);
        int[] keys = {GLFW_KEY_A, GLFW_KEY_A, GLFW_KEY_D, GLFW_KEY_A, GLFW_KEY_UNKNOWN, GLFW_KEY_D};
        int[] actions = {GLFW_PRESS, GLFW_PRESS, GLFW_PRESS, GLFW_RELEASE, GLFW_PRESS, GLFW_RELEASE};
        for (int i = 0; i < keys.length; i++) {
            manager.eventListAdd(new KeyboardEvent(0, keys[i], 0, actions[i], 0));
        }
        manager.solveEvents();
        assertEquals(List.of(true, true, true, true, true, false), state);
    }

    @Test
    void aggregatesTextWithoutTruncatingUnicodeCodePoints() {
        TestGameManager manager = new TestGameManager();
        List<String> text = new ArrayList<>();
        AbstractGameWindowComponent component = new TestComponent(manager.getGameWindow());
        component.registerProcessor(TextEvent.class, event -> {
            text.add(event.getContentString());
            return null;
        });
        manager.getGameWindowComponentTree().getRoot().newNode(component);
        manager.poll = () -> {
            manager.eventListAdd(new CharEvent(0, 0x82f1));
            manager.eventListAdd(new CharEvent(0, 0x1f680));
        };
        manager.solveEvents();
        assertEquals(List.of("\u82f1\ud83d\ude80"), text);
    }

    @Test
    void snapshotsDroppedPathsWhileNativeMemoryIsAvailable() {
        DropFilesEvent event;
        try (MemoryStack stack = MemoryStack.stackPush()) {
            var path = stack.UTF8("folder/\u82f1.txt");
            var names = stack.pointers(MemoryUtil.memAddress(path));
            event = new DropFilesEvent(0, 1, MemoryUtil.memAddress(names));
            path.put(0, (byte) 'X');
        }
        assertEquals(List.of("folder/\u82f1.txt"), event.getFileNames());
    }

    @Test
    void drawsOncePerLogicBatchAndCapsCatchUpWhileWaitingBetweenFrames() {
        List<Double> steps = new ArrayList<>();
        List<Integer> draws = new ArrayList<>();
        GameManager manager = new TestGameManager() {
            @Override
            protected void loopOnce() {
                steps.add(getTimeToLastUpdate());
            }

            @Override
            protected void draw() {
                draws.add(steps.size());
                if (draws.size() == 2) {
                    shutdown();
                }
            }
        };
        manager.getDataCenter().getGameSettings().setMaxFPS(20);
        manager.setAlive(true);
        AtomicLong time = new AtomicLong();
        AtomicInteger waits = new AtomicInteger();
        manager.runLoop(time::get, nanos -> {
            if (waits.getAndIncrement() == 0) {
                time.set(475_000_000);
            } else {
                time.addAndGet(nanos + 100);
            }
        });
        assertEquals(List.of(5, 6), draws);
        assertEquals(2, waits.get());
        assertEquals(List.of(0.05, 0.05, 0.05, 0.05, 0.05, 0.05), steps);
        assertFalse(manager.isCanRender());
    }

    private static Event event(List<String> calls, String name) {
        return manager -> {
            calls.add(name);
            return Set.of();
        };
    }

    private static class TestComponent extends AbstractGameWindowComponent {
        TestComponent(GameWindow window) {
            super(window);
        }

        @Override
        protected void initProcessors() {
        }
    }

    private static class TestGameManager extends GameManager {
        private Runnable poll = () -> { };
        private final GameWindow window = new GameWindow(this) {
            @Override
            public void pollEvents() {
                Runnable input = poll;
                poll = () -> { };
                input.run();
            }
        };

        TestGameManager() {
            getDataCenter().setGameSettings(new GameSettings(null));
            getGameWindowComponentTree().init();
        }

        @Override
        public GameWindow getGameWindow() {
            return window;
        }
    }
}
