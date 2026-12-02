package com.xenoamess.cyan_potion.base;

import com.xenoamess.cyan_potion.base.events.WindowResizeEvent;
import com.xenoamess.cyan_potion.base.events.Event;
import com.xenoamess.cyan_potion.base.events.EventsEvent;
import com.xenoamess.cyan_potion.base.events.MainThreadEvent;
import com.xenoamess.cyan_potion.base.events.RemoteCallEvent;
import com.xenoamess.cyan_potion.base.exceptions.KeyShallBeXenoAmessKeyButItIsNotException;
import com.xenoamess.cyan_potion.base.game_window_components.AbstractGameWindowComponent;
import com.xenoamess.cyan_potion.base.game_window_components.controllable_game_window_components.InputBox;
import com.xenoamess.cyan_potion.base.game_window_components.controllable_game_window_components.MainThreadEventProcessor;
import com.xenoamess.cyan_potion.base.game_window_components.controllable_game_window_components.Panel;
import com.xenoamess.cyan_potion.base.game_window_components.controllable_game_window_components.Button;
import com.xenoamess.cyan_potion.base.game_window_components.controllable_game_window_components.RadioButton;
import com.xenoamess.cyan_potion.base.game_window_components.controllable_game_window_components.RadioButtonsPanel;
import com.xenoamess.cyan_potion.base.game_window_components.zsupport.CoordinateSystemMode;
import com.xenoamess.cyan_potion.base.io.DropFilesEvent;
import com.xenoamess.cyan_potion.base.io.input.gamepad.GamepadButtonEvent;
import com.xenoamess.cyan_potion.base.io.input.key.Key;
import com.xenoamess.cyan_potion.base.io.input.key.Keymap;
import com.xenoamess.cyan_potion.base.io.input.keyboard.CharEvent;
import com.xenoamess.cyan_potion.base.io.input.keyboard.KeyboardEvent;
import com.xenoamess.cyan_potion.base.io.input.keyboard.TextEvent;
import com.xenoamess.cyan_potion.base.io.input.mouse.MouseButtonEvent;
import com.xenoamess.cyan_potion.base.setting_file.GameSettings;
import org.apache.log4j.AppenderSkeleton;
import org.apache.log4j.Logger;
import org.apache.log4j.spi.LoggingEvent;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.ResourceLock;
import org.junit.jupiter.api.parallel.Resources;
import org.joml.Vector2f;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;

import java.awt.GraphicsEnvironment;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.locks.LockSupport;
import java.util.function.Function;

import static com.xenoamess.cyan_potion.base.plugins.CodePluginPosition.rightAfterLogicFrame;
import static com.xenoamess.cyan_potion.base.plugins.CodePluginPosition.rightAfterSolveEvents;
import static com.xenoamess.cyan_potion.base.plugins.CodePluginPosition.rightAfterUpdate;
import static com.xenoamess.cyan_potion.base.plugins.CodePluginPosition.rightBeforeUpdate;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_A;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_BACKSPACE;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_C;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_D;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_DELETE;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_DOWN;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_END;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_ENTER;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_ESCAPE;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_HOME;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_KP_ENTER;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_LAST;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_LEFT;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_RIGHT;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_UNKNOWN;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_UP;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_V;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_X;
import static org.lwjgl.glfw.GLFW.GLFW_MOD_ALT;
import static org.lwjgl.glfw.GLFW.GLFW_MOD_CAPS_LOCK;
import static org.lwjgl.glfw.GLFW.GLFW_MOD_CONTROL;
import static org.lwjgl.glfw.GLFW.GLFW_MOD_NUM_LOCK;
import static org.lwjgl.glfw.GLFW.GLFW_MOD_SHIFT;
import static org.lwjgl.glfw.GLFW.GLFW_MOD_SUPER;
import static org.lwjgl.glfw.GLFW.GLFW_MOUSE_BUTTON_1;
import static org.lwjgl.glfw.GLFW.GLFW_MOUSE_BUTTON_LAST;
import static org.lwjgl.glfw.GLFW.GLFW_MOUSE_BUTTON_LEFT;
import static org.lwjgl.glfw.GLFW.GLFW_PRESS;
import static org.lwjgl.glfw.GLFW.GLFW_RELEASE;
import static org.lwjgl.glfw.GLFW.GLFW_REPEAT;

class GameManagerDispatchTest {
    @Test
    void followUpCallsUsingOneFunctionReachEachDistinctTarget() {
        try (var manager = new TestGameManager()) {
            class EqualTarget extends TestComponent {
                EqualTarget() {
                    super(manager.getGameWindow());
                }

                @Override
                public boolean equals(Object other) {
                    return other instanceof EqualTarget;
                }

                @Override
                public int hashCode() {
                    return 0;
                }
            }

            var first = new EqualTarget();
            var second = new EqualTarget();
            var root = manager.getGameWindowComponentTree().getRoot();
            root.newNode(first);
            root.newNode(second);
            assertEquals(first, second);

            List<EqualTarget> called = new ArrayList<>();
            Function<EqualTarget, Event> callback = target -> {
                called.add(target);
                return null;
            };
            manager.eventListAdd(game -> Set.of(new RemoteCallEvent<>(first, callback)));
            manager.eventListAdd(game -> Set.of(new RemoteCallEvent<>(second, callback)));
            manager.eventListAdd(game -> Set.of(new RemoteCallEvent<>(first, callback)));

            manager.solveEvents();
            assertTrue(called.isEmpty());
            manager.solveEvents();

            assertEquals(2, called.size());
            assertSame(first, called.get(0));
            assertSame(second, called.get(1));
        }
    }

    @Test
    void inputDispatchWorksBeforeGameSettingsAreInstalled() {
        try (var manager = new TestGameManager(false)) {
            List<String> calls = new ArrayList<>();
            var listener = new TestComponent(manager.getGameWindow());
            listener.registerProcessor(KeyboardEvent.class, event -> {
                assertTrue(manager.getKeymap().isKeyDownRaw(event.getKeyRaw()));
                calls.add("key");
                return null;
            });
            listener.registerProcessor(CharEvent.class, event -> {
                calls.add("char");
                return null;
            });
            listener.registerProcessor(TextEvent.class, event -> {
                calls.add(event.getContentString());
                return null;
            });
            listener.registerProcessor(MouseButtonEvent.class, event -> {
                calls.add("mouse");
                return null;
            });
            listener.registerProcessor(GamepadButtonEvent.class, event -> {
                calls.add("gamepad");
                return null;
            });
            listener.registerProcessor(DropFilesEvent.class, event -> {
                calls.addAll(event.getFileNames());
                return null;
            });
            manager.getGameWindowComponentTree().getRoot().newNode(listener);

            var callbacks = manager.getCallbackManager();
            manager.poll = () -> {
                callbacks.getKeyCallback().invoke(0, GLFW_KEY_A, 0, GLFW_PRESS, 0);
                callbacks.getCharCallback().invoke(0, 'a');
                callbacks.getCharCallback().invoke(0, 'b');
                callbacks.getMouseButtonCallback().invoke(0, GLFW_MOUSE_BUTTON_LEFT, GLFW_PRESS, 0);
                manager.eventListAdd(new GamepadButtonEvent(0, 0, GLFW_PRESS, null));
                try (var stack = MemoryStack.stackPush()) {
                    var names = stack.pointers(stack.UTF8("dropped.txt"));
                    callbacks.getDropCallback().invoke(0, 1, MemoryUtil.memAddress(names));
                }
            };

            manager.solveEvents();

            assertEquals(List.of("key", "char", "char", "ab", "mouse", "gamepad", "dropped.txt"), calls);
            assertFalse(manager.getDataCenter().isDebugEnabled());
            var settings = new GameSettings(null);
            manager.getDataCenter().setGameSettings(settings);
            assertFalse(manager.getDataCenter().isDebugEnabled());
            settings.setDebug(true);
            assertTrue(manager.getDataCenter().isDebugEnabled());
        }
    }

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
    void closeDiscardsPendingEventsAndPreventsAnotherPoll() {
        try (var manager = new TestGameManager()) {
            List<String> calls = new ArrayList<>();
            manager.poll = () -> calls.add("poll");
            manager.eventListAdd(event(calls, "queued before close"));
            manager.delayMainThreadEventProcess(ignored -> {
                calls.add("deferred before close");
                return null;
            }, Event.EMPTY);

            manager.close();
            int queuedAfterClose = manager.getEventList().size();
            manager.eventListAdd(event(calls, "queued after close"));
            manager.delayMainThreadEventProcess(ignored -> {
                calls.add("deferred after close");
                return null;
            }, Event.EMPTY);
            int queuedAfterSubmission = manager.getEventList().size();
            manager.solveEvents();

            assertAll(
                    () -> assertEquals(0, queuedAfterClose),
                    () -> assertEquals(0, queuedAfterSubmission),
                    () -> assertEquals(List.of(), calls));
        }
    }

    @Test
    void closeFromAnEventStopsTheCurrentBatchAndDropsItsFollowUp() {
        try (var manager = new TestGameManager()) {
            List<String> calls = new ArrayList<>();
            manager.eventListAdd(eventManager -> {
                calls.add("close");
                eventManager.close();
                return Set.of(event(calls, "follow-up"));
            });
            manager.eventListAdd(event(calls, "ordinary"));
            manager.eventListAdd((MainThreadEvent) ignored -> {
                calls.add("main-thread");
                return Set.of();
            });
            manager.delayMainThreadEventProcess(ignored -> {
                calls.add("deferred");
                return null;
            }, Event.EMPTY);

            manager.solveEvents();
            manager.solveEvents();

            assertEquals(List.of("close"), calls);
            assertTrue(manager.getEventList().isEmpty());
        }
    }

    @Test
    void closeFromADeferredProcessorStopsOtherDetachedProcessors() {
        try (var manager = new TestGameManager()) {
            List<String> calls = new ArrayList<>();
            manager.delayMainThreadEventProcess(ignored -> {
                calls.add("close");
                manager.close();
                return event(calls, "follow-up");
            }, Event.EMPTY);
            manager.delayMainThreadEventProcess(ignored -> {
                calls.add("deferred");
                return null;
            }, Event.EMPTY);

            manager.solveEvents();
            manager.solveEvents();

            assertEquals(List.of("close"), calls);
            assertTrue(manager.getEventList().isEmpty());
        }
    }

    @Test
    void doesNotPollOrConsumeEventsFromAWorkerDuringStartup() {
        Thread owner = Thread.currentThread();
        var endStartup = new IllegalStateException("fixture completed");
        List<Thread> polls = new ArrayList<>();
        List<Thread> events = new ArrayList<>();
        TestGameManager manager = new TestGameManager() {
            @Override
            protected void initGameSettings() {
                CompletableFuture.runAsync(this::solveEvents).orTimeout(3, TimeUnit.SECONDS).join();
                assertEquals(List.of(), polls);
                assertEquals(List.of(), events);
                solveEvents();
                throw endStartup;
            }
        };
        manager.poll = () -> polls.add(Thread.currentThread());
        manager.eventListAdd(ignored -> {
            events.add(Thread.currentThread());
            return Set.of();
        });

        assertSame(endStartup, assertThrows(IllegalStateException.class, manager::startup));
        assertEquals(List.of(owner), polls);
        assertEquals(List.of(owner), events);
    }

    @Test
    void dispatchesToTheGenericEventProcessorAfterSpecificTypesAreExhausted() {
        try (var manager = new TestGameManager()) {
            var component = new TestComponent(manager.getGameWindow());
            List<Event> generic = new ArrayList<>();
            List<KeyboardEvent> specific = new ArrayList<>();
            component.registerProcessor(Event.class, event -> {
                generic.add(event);
                return null;
            });
            manager.getGameWindowComponentTree().getRoot().newNode(component);

            manager.poll = () -> manager.getCallbackManager().getKeyCallback()
                    .invoke(0, GLFW_KEY_A, 0, GLFW_PRESS, 0);
            manager.solveEvents();

            component.registerProcessor(KeyboardEvent.class, event -> {
                specific.add(event);
                return null;
            });
            manager.poll = () -> manager.getCallbackManager().getKeyCallback()
                    .invoke(0, GLFW_KEY_A, 0, GLFW_RELEASE, 0);
            manager.solveEvents();
            var subclassEvent = new KeyboardEvent(0, GLFW_KEY_A, 0, GLFW_REPEAT, 0) { };
            manager.eventListAdd(subclassEvent);
            manager.solveEvents();

            assertAll(
                    () -> assertEquals(List.of(new KeyboardEvent(0, GLFW_KEY_A, 0, GLFW_PRESS, 0)), generic),
                    () -> assertEquals(List.of(new KeyboardEvent(0, GLFW_KEY_A, 0, GLFW_RELEASE, 0), subclassEvent),
                            specific));
        }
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
    void ignoresNullFollowUpsWithoutDroppingTheRestOfTheBatch() {
        try (var manager = new TestGameManager()) {
            List<String> calls = new ArrayList<>();
            var followUps = new EventsEvent();
            followUps.addEvent(event(calls, "first follow-up"));
            followUps.addEvent(null);
            followUps.addEvent(event(calls, "second follow-up"));

            manager.eventListAdd(followUps);
            manager.solveEvents();
            assertTrue(calls.isEmpty());

            manager.eventListAdd(event(calls, "independent event"));
            assertDoesNotThrow(manager::solveEvents);
            assertEquals(List.of("first follow-up", "second follow-up", "independent event"), calls);
        }
    }

    @Test
    void dispatchesPanelFollowUpsInChildOrderAcrossBatches() {
        TestGameManager manager = new TestGameManager();
        Panel panel = new Panel(manager.getGameWindow());
        List<String> calls = new ArrayList<>();
        Event first = new FollowUpEvent(9, event(calls, "first follow-up"));
        Event second = new FollowUpEvent(2, event(calls, "second follow-up"));
        for (String name : List.of("first child", "second child", "third child")) {
            TestComponent child = new TestComponent(manager.getGameWindow());
            child.registerProcessor(PanelInput.class, input -> {
                calls.add(name);
                return name.equals("second child") ? second : first;
            });
            panel.addContent(child);
        }
        manager.getGameWindowComponentTree().getRoot().newNode(panel);
        manager.eventListAdd(new PanelInput(true));
        List<String> childCalls = List.of("first child", "second child", "third child");

        manager.solveEvents();
        assertEquals(childCalls, calls);
        manager.solveEvents();
        assertEquals(childCalls, calls);
        manager.solveEvents();
        assertEquals(List.of("first child", "second child", "third child", "first follow-up", "second follow-up"), calls);
    }

    @Test
    void panelStopsConsumedInputAndForwardsUnhandledInputToLowerSiblings() {
        TestGameManager manager = new TestGameManager();
        List<String> calls = new ArrayList<>();
        Panel panel = new Panel(manager.getGameWindow());
        panel.setZ(1);
        panel.registerProcessor(PanelInput.class, input -> {
            calls.add("panel");
            return input;
        });
        TestComponent child = new TestComponent(manager.getGameWindow());
        child.registerProcessor(PanelInput.class, input -> {
            calls.add(input.consume() ? "child consumed" : "child passed");
            return input.consume() ? null : input;
        });
        panel.addContent(child);
        TestComponent behind = new TestComponent(manager.getGameWindow());
        behind.registerProcessor(PanelInput.class, input -> {
            calls.add("behind");
            return null;
        });
        var root = manager.getGameWindowComponentTree().getRoot();
        root.getGameWindowComponent().setCoordinateSystemMode(CoordinateSystemMode.Z_AXIS_MODE);
        root.newNode(behind);
        root.newNode(panel);
        manager.eventListAdd(new PanelInput(true));
        manager.eventListAdd(new PanelInput(false));

        manager.solveEvents();

        assertEquals(List.of("child consumed", "child passed", "panel", "behind"), calls);
    }

    @Test
    void removingFromAnotherPanelLeavesTheButtonAttachedAndReceivingInput() {
        try (var manager = new TestGameManager()) {
            var owner = new RadioButtonsPanel(manager.getGameWindow());
            var other = new RadioButtonsPanel(manager.getGameWindow());
            var button = new TrackedRadioButton(owner);
            List<Integer> actions = new ArrayList<>();
            button.registerProcessor(KeyboardEvent.class, event -> {
                actions.add(event.getAction());
                return null;
            });
            owner.addContent(button);
            manager.getGameWindowComponentTree().getRoot().newNode(owner);
            manager.poll = () -> manager.getCallbackManager().getKeyCallback()
                    .invoke(0, GLFW_KEY_A, 0, GLFW_PRESS, 0);
            manager.solveEvents();

            assertFalse(other.removeContent(button));
            assertFalse(other.removeRadioButton(button));
            manager.poll = () -> manager.getCallbackManager().getKeyCallback()
                    .invoke(0, GLFW_KEY_A, 0, GLFW_RELEASE, 0);
            manager.solveEvents();

            assertAll(
                    () -> assertEquals(List.of(GLFW_PRESS, GLFW_RELEASE), actions),
                    () -> assertTrue(button.isAlive()),
                    () -> assertTrue(button.getGameWindowComponentTreeNode().isAlive()),
                    () -> assertSame(button, owner.getRadioButtons().get(0)),
                    () -> assertEquals(0, button.closes));
        }
    }

    @Test
    void removingAnEqualRadioButtonClosesOnlyTheRegisteredMember() {
        try (var manager = new TestGameManager()) {
            var panel = new RadioButtonsPanel(manager.getGameWindow());
            var member = new TrackedRadioButton(panel);
            var equal = new TrackedRadioButton(panel);
            panel.addContent(member);
            manager.getGameWindowComponentTree().getRoot().newNode(panel);
            assertTrue(member.select());
            assertEquals(member, equal);

            assertTrue(panel.removeRadioButton(equal));

            assertAll(
                    () -> assertTrue(panel.getRadioButtons().isEmpty()),
                    () -> assertTrue(panel.getSelectedRadioButtons().isEmpty()),
                    () -> assertFalse(member.isAlive()),
                    () -> assertEquals(1, member.closes),
                    () -> assertTrue(equal.isAlive()),
                    () -> assertEquals(0, equal.closes));
        }
    }

    @Test
    void rejectedKeyRebindKeepsThePreviousBindingAndItsEvents() {
        assertAll(
                () -> verifyRejectedRebind(new Key(Key.TYPE_MOUSE, GLFW_MOUSE_BUTTON_LEFT),
                        KeyShallBeXenoAmessKeyButItIsNotException.class),
                () -> verifyRejectedRebind(new Key(Integer.MAX_VALUE), ArrayIndexOutOfBoundsException.class));
    }

    private static void verifyRejectedRebind(Key invalid, Class<? extends RuntimeException> expectedFailure) {
        try (var manager = new TestGameManager()) {
            var keymap = manager.getKeymap();
            var raw = new Key(Key.TYPE_KEY, GLFW_KEY_A);
            var mapped = new Key(123);
            keymap.put(raw, mapped);
            List<Boolean> delivered = new ArrayList<>();
            var listener = new TestComponent(manager.getGameWindow());
            listener.registerProcessor(KeyboardEvent.class, event -> {
                delivered.add(keymap.isKeyDown(mapped));
                return null;
            });
            manager.getGameWindowComponentTree().getRoot().newNode(listener);

            manager.poll = () -> manager.getCallbackManager().getKeyCallback()
                    .invoke(0, GLFW_KEY_A, 0, GLFW_PRESS, 0);
            manager.solveEvents();
            assertTrue(keymap.isKeyDown(mapped));

            assertThrows(expectedFailure, () -> keymap.put(raw, invalid));
            boolean heldAfterRejection = keymap.isKeyDown(mapped);

            manager.poll = () -> manager.getCallbackManager().getKeyCallback()
                    .invoke(0, GLFW_KEY_A, 0, GLFW_RELEASE, 0);
            manager.solveEvents();

            assertAll(
                    () -> assertTrue(heldAfterRejection),
                    () -> assertSame(mapped, keymap.get(raw)),
                    () -> assertEquals(List.of(raw), keymap.getKeymapReverse().get(mapped)),
                    () -> assertFalse(keymap.getKeymapReverse().containsKey(invalid)),
                    () -> assertEquals(List.of(true, false), delivered),
                    () -> assertFalse(keymap.isKeyDown(mapped)));
        }
    }

    @Test
    void standardMouseButtonsReuseTheRawKeyAcrossActions() {
        for (int button = GLFW_MOUSE_BUTTON_1; button <= GLFW_MOUSE_BUTTON_LAST; button++) {
            var down = new MouseButtonEvent(0, button, GLFW_PRESS, 0, 20, 30);
            var up = new MouseButtonEvent(0, button, GLFW_RELEASE, 0, 100, 120);
            assertEquals(new Key(Key.TYPE_MOUSE, button), down.getKeyRaw());
            assertSame(down.getKeyRaw(), up.getKeyRaw());
        }
    }

    @Test
    void standardKeyboardNumbersReuseTheRawKeyAcrossActions() {
        for (int key = GLFW_KEY_UNKNOWN; key <= GLFW_KEY_LAST; key++) {
            var down = new KeyboardEvent(0, key, 0, GLFW_PRESS, 0);
            var held = new KeyboardEvent(0, key, 0, GLFW_REPEAT, 0);
            var up = new KeyboardEvent(0, key, 0, GLFW_RELEASE, 0);
            Key raw = down.getKeyRaw();
            assertEquals(new Key(Key.TYPE_KEY, key), raw);
            assertSame(raw, held.getKeyRaw());
            assertSame(raw, up.getKeyRaw());
        }
    }

    @Test
    void outOfRangeKeyboardNumbersKeepTheirProgrammaticBindings() {
        try (var manager = new TestGameManager()) {
            var keymap = manager.getKeymap();
            var mapped = new Key(Keymap.XENOAMESS_KEY_LEFT);
            var expected = new ArrayList<Key>();
            var received = new ArrayList<Key>();
            var component = new TestComponent(manager.getGameWindow());
            component.registerProcessor(KeyboardEvent.class, event -> {
                assertSame(mapped, event.getKeyTranslated(keymap));
                assertFalse(keymap.isKeyDown(mapped));
                received.add(event.getKeyRaw());
                return null;
            });
            manager.getGameWindowComponentTree().getRoot().newNode(component);

            var callback = manager.getCallbackManager().getKeyCallback();
            for (int key : new int[]{Integer.MIN_VALUE, GLFW_KEY_UNKNOWN - 1, GLFW_KEY_LAST + 1, Integer.MAX_VALUE}) {
                var raw = new Key(Key.TYPE_KEY, key);
                keymap.put(raw, mapped);
                expected.add(raw);
                callback.invoke(0, key, 0, GLFW_PRESS, 0);
            }
            manager.solveEvents();

            assertEquals(expected, received);
        }
    }

    @Test
    void syntheticMouseButtonNumbersStillReachControlsThroughTheirBindings() {
        try (var manager = new TestGameManager()) {
            var keymap = manager.getKeymap();
            var mapped = new Key(Keymap.XENOAMESS_MOUSE_BUTTON_LEFT);
            var buttonComponent = new Button(manager.getGameWindow());
            buttonComponent.init(10, 20, 30, 30);
            List<Integer> actions = new ArrayList<>();
            buttonComponent.registerOnMouseButtonLeftDownCallback(event -> {
                actions.add(event.getAction());
                return null;
            });
            buttonComponent.registerOnMouseButtonLeftUpCallback(event -> {
                actions.add(event.getAction());
                return null;
            });
            manager.getGameWindowComponentTree().getRoot().newNode(buttonComponent);
            for (int button : new int[]{-1, GLFW_MOUSE_BUTTON_LAST + 1}) {
                var raw = new Key(Key.TYPE_MOUSE, button);
                keymap.put(raw, mapped);
                var down = new MouseButtonEvent(0, button, GLFW_PRESS, 0, 20, 30);
                assertEquals(raw, down.getKeyRaw());
                assertEquals(mapped, down.getKeyTranslated(keymap));
                manager.eventListAdd(down);
                manager.solveEvents();
                assertFalse(keymap.isKeyDownRaw(raw));
                assertFalse(keymap.isKeyDown(mapped));

                manager.eventListAdd(new MouseButtonEvent(0, button, GLFW_RELEASE, 0, 20, 30));
                manager.solveEvents();
                assertFalse(keymap.isKeyDownRaw(raw));
                assertFalse(keymap.isKeyDown(mapped));
            }
            assertEquals(List.of(GLFW_PRESS, GLFW_RELEASE, GLFW_PRESS, GLFW_RELEASE), actions);
        }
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
    void aggregatesConsecutiveCharactersInDispatchOrder() {
        TestGameManager manager = new TestGameManager();
        List<String> calls = new ArrayList<>();
        AbstractGameWindowComponent component = new TestComponent(manager.getGameWindow());
        component.registerProcessor(CharEvent.class, event -> {
            calls.add("char " + event.getCodepoint());
            return null;
        });
        component.registerProcessor(TextEvent.class, event -> {
            calls.add("text " + event.getContentString());
            return null;
        });
        manager.getGameWindowComponentTree().getRoot().newNode(component);
        manager.poll = () -> {
            CharEvent rocket = new CharEvent(0, 0x1f680);
            manager.eventListAdd(new CharEvent(0, 0x82f1));
            manager.eventListAdd((MainThreadEvent) eventManager -> {
                calls.add("main-thread");
                return Set.of();
            });
            manager.eventListAdd(rocket);
            manager.eventListAdd(event(calls, "first barrier"));
            manager.eventListAdd(new CharEvent(0, 'b'));
            manager.eventListAdd(event(calls, "second barrier"));
            manager.eventListAdd(new CharEvent(0, 'c'));
        };
        manager.solveEvents();
        assertEquals(List.of("char 33521", "char 128640", "text \u82f1\ud83d\ude80", "first barrier",
                "char 98", "text b", "second barrier", "char 99", "text c", "main-thread"), calls);
    }

    @Test
    void emptyCharacterMarkersDoNotProduceTextOrSplitCharacterRuns() {
        try (var manager = new TestGameManager()) {
            List<String> calls = new ArrayList<>();
            var component = new TestComponent(manager.getGameWindow());
            component.registerProcessor(CharEvent.class, event -> {
                calls.add("char " + event.getCodepoint());
                return null;
            });
            component.registerProcessor(TextEvent.class, event -> {
                calls.add("text " + event.getContentString());
                return null;
            });
            manager.getGameWindowComponentTree().getRoot().newNode(component);
            var first = new CharEvent(0, 'a');
            var rocket = new CharEvent(0, 0x1f680);
            var explicitZero = new CharEvent(0, 0);
            manager.eventListAdd(CharEvent.EMPTY);
            manager.eventListAdd(event(calls, "before"));
            manager.eventListAdd(first);
            manager.eventListAdd(CharEvent.EMPTY);
            manager.eventListAdd(rocket);
            manager.eventListAdd(explicitZero);
            manager.eventListAdd(event(calls, "after"));
            manager.eventListAdd(CharEvent.EMPTY);
            manager.eventListAdd((MainThreadEvent) ignored -> {
                calls.add("main-thread");
                return Set.of();
            });

            manager.solveEvents();

            String text = "a\ud83d\ude80\0";
            assertAll(
                    () -> assertEquals(List.of("before", "char 97", "char 128640", "char 0",
                            "text " + text, "after", "main-thread"), calls),
                    () -> assertEquals(text, new TextEvent(0,
                            List.of(CharEvent.EMPTY, first, CharEvent.EMPTY, rocket, explicitZero)).getContentString()),
                    () -> assertEquals("", TextEvent.getStringFromCharEvents(List.of(CharEvent.EMPTY))));
        }
    }

    @Test
    void nonScalarCharactersDoNotInterruptTheEventBatchOrCreateText() {
        try (var manager = new TestGameManager()) {
            List<String> calls = new ArrayList<>();
            var receiver = new TestComponent(manager.getGameWindow());
            receiver.registerProcessor(CharEvent.class, event -> {
                calls.add("char " + event.getCodepoint());
                return null;
            });
            receiver.registerProcessor(TextEvent.class, event -> {
                calls.add("text " + event.getContentString());
                return null;
            });
            manager.getGameWindowComponentTree().getRoot().newNode(receiver);
            manager.delayMainThreadEventProcess(ignored -> {
                calls.add("deferred");
                return null;
            }, Event.EMPTY);
            manager.poll = () -> {
                var characters = manager.getCallbackManager().getCharCallback();
                characters.invoke(0, -1);
                characters.invoke(0, Character.MIN_HIGH_SURROGATE);
                manager.eventListAdd(event(calls, "before"));
                characters.invoke(0, 'a');
                characters.invoke(0, 0x110000);
                characters.invoke(0, Character.MAX_LOW_SURROGATE);
                characters.invoke(0, 0x1f680);
                manager.eventListAdd(ignored -> {
                    calls.add("ordinary");
                    return Set.of(event(calls, "follow-up"));
                });
                characters.invoke(0, Integer.MAX_VALUE);
                manager.eventListAdd((MainThreadEvent) ignored -> {
                    calls.add("main-thread");
                    return Set.of();
                });
            };

            String text = "a\ud83d\ude80";
            assertAll(
                    () -> assertDoesNotThrow(manager::solveEvents),
                    () -> assertEquals(List.of("char -1", "char 55296", "before", "char 97", "char 1114112",
                            "char 57343", "char 128640", "text " + text, "ordinary", "char 2147483647",
                            "main-thread", "deferred"), calls),
                    () -> {
                        manager.solveEvents();
                        assertEquals("follow-up", calls.get(calls.size() - 1));
                    },
                    () -> assertEquals(text, new TextEvent(0, List.of(new CharEvent(0, 'a'),
                            new CharEvent(0, -1), new CharEvent(0, 0x110000),
                            new CharEvent(0, Character.MIN_SURROGATE), new CharEvent(0, Character.MAX_SURROGATE),
                            new CharEvent(0, 0x1f680))).getContentString()));
        }
    }

    @Test
    void sendsTextToFocusedInputBoxBeforeBackspace() {
        TestGameManager manager = new TestGameManager();
        InputBox inputBox = new InputBox(manager.getGameWindow());
        inputBox.setInFocusNow(true);
        manager.getGameWindowComponentTree().getRoot().newNode(inputBox);
        manager.poll = () -> {
            manager.getCallbackManager().getCharCallback().invoke(0, 'a');
            manager.getCallbackManager().getKeyCallback().invoke(0, GLFW_KEY_BACKSPACE, 0, GLFW_PRESS, 0);
            manager.getCallbackManager().getCharCallback().invoke(0, 'b');
        };

        manager.solveEvents();

        assertEquals("b", inputBox.getContentString());
    }

    @Test
    void inputBoxHitTestsUseRealWindowCoordinates() {
        TestGameManager manager = new TestGameManager();
        GameWindow window = manager.getGameWindow();
        window.setLogicWindowSize(200, 140);
        window.setRealWindowSize(100, 105);
        List<Vector2f> queries = new ArrayList<>();
        var input = new InputBox(window) {
            void pressMouse() {
                onMouseButtonLeftDown(new MouseButtonEvent(0, GLFW_MOUSE_BUTTON_LEFT, GLFW_PRESS, 0, 100, 80));
            }

            @Override
            public int drawTextGivenHeightLeftTopAndGetIndex(float x, float y, boolean draw, Vector2f insertPos) {
                assertFalse(draw);
                queries.add(new Vector2f(x, y));
                if (insertPos != null) {
                    insertPos.set(25, 35);
                }
                return 1;
            }
        };
        input.setSize(200, 140);
        input.setCharHeight(20);
        input.setContentString("text");
        input.setInFocusNow(true);
        manager.getGameWindowComponentTree().getRoot().newNode(input);

        input.pressMouse();
        assertEquals(1, queries.size());
        assertEquals(50, queries.get(0).x, 1e-5);
        assertEquals(60, queries.get(0).y, 1e-5);

        input.process(new KeyboardEvent(0, GLFW_KEY_DOWN, 0, GLFW_PRESS, 0));
        assertEquals(25, queries.get(2).x, 1e-5);
        assertEquals(50, queries.get(2).y, 1e-5);

        input.process(new KeyboardEvent(0, GLFW_KEY_UP, 0, GLFW_PRESS, 0));
        assertEquals(25, queries.get(4).x, 1e-5);
        assertEquals(20, queries.get(4).y, 1e-5);
    }

    @Test
    void anotherComponentsMouseReleaseKeepsTheKeyboardSelection() {
        TestGameManager manager = new TestGameManager();
        InputBox input = attachMouseSelectionInput(manager);
        List<Integer> otherComponentActions = trackMouseActionsBehindInput(manager);
        input.setInFocusNow(true);
        manager.poll = () -> manager.getCallbackManager().getKeyCallback()
                .invoke(0, GLFW_KEY_A, 0, GLFW_PRESS, GLFW_MOD_CONTROL);
        manager.solveEvents();
        assertEquals(0, input.getNowSelectStartPos());
        assertEquals(4, input.getNowSelectEndPos());

        manager.mouseAt(10, GLFW_PRESS);
        manager.mouseAt(10, GLFW_RELEASE);

        assertEquals(0, input.getNowSelectStartPos());
        assertEquals(4, input.getNowSelectEndPos());
        assertEquals(0, input.getNowInsertPos());
        assertEquals(List.of(GLFW_PRESS, GLFW_RELEASE), otherComponentActions);
    }

    @Test
    void finishesItsOwnDragOutsideAndPassesLaterReleasesThrough() {
        TestGameManager manager = new TestGameManager();
        InputBox input = attachMouseSelectionInput(manager);
        List<Integer> otherComponentActions = trackMouseActionsBehindInput(manager);

        manager.mouseAt(40, GLFW_PRESS);
        manager.mouseAt(100, GLFW_RELEASE);

        assertEquals(2, input.getNowSelectStartPos());
        assertEquals(4, input.getNowSelectEndPos());
        assertEquals(4, input.getNowInsertPos());
        assertEquals(List.of(), otherComponentActions);

        manager.mouseAt(10, GLFW_RELEASE);

        assertEquals(2, input.getNowSelectStartPos());
        assertEquals(4, input.getNowSelectEndPos());
        assertEquals(4, input.getNowInsertPos());
        assertEquals(List.of(GLFW_RELEASE), otherComponentActions);
    }

    private static InputBox attachMouseSelectionInput(TestGameManager manager) {
        GameWindow window = manager.getGameWindow();
        window.setLogicWindowSize(200, 100);
        window.setRealWindowSize(200, 100);
        manager.getKeymap().put("GLFW_MOUSE_BUTTON_LEFT", "XENOAMESS_MOUSE_BUTTON_LEFT");
        InputBox input = new InputBox(window) {
            @Override
            public int drawTextGivenHeightLeftTopAndGetIndex(float x, float y, boolean draw, Vector2f insertPos) {
                return Math.max(0, Math.min((int) (x - getLeftTopPosX()) / 10, getContentString().length()));
            }
        };
        input.init(20, 20, 60, 40);
        input.setContentString("abcd");
        input.setZ(1);
        var root = manager.getGameWindowComponentTree().getRoot();
        root.getGameWindowComponent().setCoordinateSystemMode(CoordinateSystemMode.Z_AXIS_MODE);
        root.newNode(input);
        return input;
    }

    private static List<Integer> trackMouseActionsBehindInput(TestGameManager manager) {
        List<Integer> actions = new ArrayList<>();
        TestComponent behind = new TestComponent(manager.getGameWindow());
        behind.registerProcessor(MouseButtonEvent.class, event -> {
            actions.add(event.getAction());
            return null;
        });
        manager.getGameWindowComponentTree().getRoot().newNode(behind);
        return actions;
    }

    @Test
    void escapeStopsInputBoxEditsForTheRestOfTheInputBatch() {
        verifyInputBoxStopsEditingAfterFocusLoss(false);
    }

    @Test
    void clickingOutsideStopsInputBoxEditsForTheRestOfTheInputBatch() {
        verifyInputBoxStopsEditingAfterFocusLoss(true);
    }

    @Test
    void focusCallbacksKeepOpposingRequestsForTheNextTreeUpdate() {
        try (var manager = new TestGameManager()) {
            var input = attachMouseSelectionInput(manager);
            input.setContentString("AB");
            var tree = manager.getGameWindowComponentTree();
            List<String> transitions = new ArrayList<>();
            input.registerOnGainFocusCallback(event -> {
                transitions.add("gain " + input.isInFocusNow());
                if (transitions.size() == 1) {
                    input.loseFocus();
                }
                return null;
            });
            input.registerOnLoseFocusCallback(event -> {
                transitions.add("lose " + input.isInFocusNow());
                if (transitions.size() == 2) {
                    input.gainFocus();
                }
                return null;
            });
            List<String> routed = new ArrayList<>();
            var lower = new TestComponent(manager.getGameWindow());
            lower.registerProcessor(TextEvent.class, event -> {
                routed.add(event.getContentString());
                return null;
            });
            tree.getRoot().newNode(lower);

            manager.mouseAt(30, GLFW_PRESS);
            manager.mouseAt(30, GLFW_RELEASE);
            tree.update();
            boolean afterGain = input.isInFocusNow();
            manager.poll = () -> manager.getCallbackManager().getCharCallback().invoke(0, 'x');
            manager.solveEvents();

            tree.update();
            boolean afterLoss = input.isInFocusNow();
            tree.update();
            boolean afterRegain = input.isInFocusNow();
            tree.update();
            manager.poll = () -> manager.getCallbackManager().getCharCallback().invoke(0, 'y');
            manager.solveEvents();
            manager.mouseAt(150, GLFW_PRESS);
            tree.update();
            tree.update();

            assertAll(
                    () -> assertEquals(List.of("gain true", "lose false", "gain true", "lose false"), transitions),
                    () -> assertTrue(afterGain),
                    () -> assertFalse(afterLoss),
                    () -> assertTrue(afterRegain),
                    () -> assertEquals(List.of("x"), routed),
                    () -> assertEquals("AyB", input.getContentString()),
                    () -> assertFalse(input.isInFocusNow()));
        }
    }

    private static void verifyInputBoxStopsEditingAfterFocusLoss(boolean clickOutside) {
        try (TestGameManager manager = new TestGameManager()) {
            InputBox input = attachMouseSelectionInput(manager);
            input.setContentString("AB");
            input.setNowSelectStartPos(0);
            input.setNowSelectEndPos(1);
            input.setNowInsertPos(1);
            input.gainFocus();
            input.setInFocusNow(true);
            AtomicInteger focusLosses = new AtomicInteger();
            input.registerOnLoseFocusCallback(event -> {
                focusLosses.incrementAndGet();
                return null;
            });

            List<String> routed = new ArrayList<>();
            TestComponent behind = new TestComponent(manager.getGameWindow());
            behind.registerProcessor(TextEvent.class, event -> {
                routed.add(event.getContentString());
                return null;
            });
            behind.registerProcessor(KeyboardEvent.class, event -> {
                routed.add("key " + event.getKeyRaw().getKey());
                return null;
            });
            manager.getGameWindowComponentTree().getRoot().newNode(behind);
            manager.getGameWindow().setMousePosX(150);
            manager.getGameWindow().setMousePosY(30);
            manager.poll = () -> {
                if (clickOutside) {
                    manager.getCallbackManager().getMouseButtonCallback().invoke(0, GLFW_MOUSE_BUTTON_LEFT, GLFW_PRESS, 0);
                } else {
                    manager.getCallbackManager().getKeyCallback().invoke(0, GLFW_KEY_ESCAPE, 0, GLFW_PRESS, 0);
                }
                manager.getCallbackManager().getCharCallback().invoke(0, 'x');
                manager.getCallbackManager().getKeyCallback().invoke(0, GLFW_KEY_DELETE, 0, GLFW_PRESS, 0);
            };
            manager.solveEvents();

            assertEquals("AB", input.getContentString());
            assertInputSelection(input, 0, 1, 1);
            assertEquals(List.of("x", "key " + GLFW_KEY_DELETE), routed);
            assertEquals(0, focusLosses.get());
            manager.getGameWindowComponentTree().update();
            assertFalse(input.isInFocusNow());
            assertEquals(1, focusLosses.get());

            input.gainFocus();
            manager.getGameWindowComponentTree().update();
            manager.poll = () -> manager.getCallbackManager().getCharCallback().invoke(0, 'y');
            manager.solveEvents();
            assertEquals("yB", input.getContentString());
            assertInputSelection(input, -1, -1, 1);
            assertEquals(List.of("x", "key " + GLFW_KEY_DELETE), routed);
            assertEquals(1, focusLosses.get());
        }
    }

    @Test
    void controlSelectAllIgnoresOnlyLockStatesOnKeyPress() {
        TestGameManager manager = new TestGameManager();
        InputBox input = new InputBox(manager.getGameWindow());
        String text = "A\uD842\uDFB7B";
        input.setContentString(text);
        input.setInFocusNow(true);
        manager.getGameWindowComponentTree().getRoot().newNode(input);

        int bothLocks = GLFW_MOD_CAPS_LOCK | GLFW_MOD_NUM_LOCK;
        for (int locks : List.of(0, GLFW_MOD_CAPS_LOCK, GLFW_MOD_NUM_LOCK, bothLocks)) {
            input.setNowInsertPos(1);
            input.setNowSelectStartPos(-1);
            input.setNowSelectEndPos(-1);
            dispatchKey(manager, GLFW_KEY_A, GLFW_PRESS, GLFW_MOD_CONTROL | locks);
            assertInputSelection(input, 0, text.length(), 0);
        }

        input.setNowInsertPos(1);
        input.setNowSelectStartPos(-1);
        input.setNowSelectEndPos(-1);
        for (int held : List.of(GLFW_MOD_SHIFT, GLFW_MOD_ALT, GLFW_MOD_SUPER)) {
            dispatchKey(manager, GLFW_KEY_A, GLFW_PRESS, GLFW_MOD_CONTROL | bothLocks | held);
            assertInputSelection(input, -1, -1, 1);
        }
        dispatchKey(manager, GLFW_KEY_A, GLFW_REPEAT, GLFW_MOD_CONTROL | bothLocks);
        dispatchKey(manager, GLFW_KEY_A, GLFW_RELEASE, GLFW_MOD_CONTROL | bothLocks);
        assertInputSelection(input, -1, -1, 1);
    }

    @Test
    @ResourceLock(Resources.SYSTEM_PROPERTIES)
    void commandSelectAllUsesTheMacEditingShortcut() {
        try (TestGameManager manager = new TestGameManager()) {
            InputBox input = new InputBox(manager.getGameWindow());
            String text = "A\uD842\uDFB7B";
            input.setContentString(text);
            input.setInFocusNow(true);
            input.setNowInsertPos(1);
            manager.getGameWindowComponentTree().getRoot().newNode(input);

            String originalOsName = System.getProperty("os.name");
            try {
                for (String osName : List.of("Windows 11", "Linux")) {
                    System.setProperty("os.name", osName);
                    dispatchKey(manager, GLFW_KEY_A, GLFW_PRESS, GLFW_MOD_SUPER);
                    assertInputSelection(input, -1, -1, 1);
                }

                System.setProperty("os.name", "Mac OS X");
                int locks = GLFW_MOD_CAPS_LOCK | GLFW_MOD_NUM_LOCK;
                for (int held : List.of(GLFW_MOD_SHIFT, GLFW_MOD_ALT, GLFW_MOD_CONTROL)) {
                    dispatchKey(manager, GLFW_KEY_A, GLFW_PRESS, GLFW_MOD_SUPER | locks | held);
                    assertInputSelection(input, -1, -1, 1);
                }
                dispatchKey(manager, GLFW_KEY_A, GLFW_REPEAT, GLFW_MOD_SUPER | locks);
                dispatchKey(manager, GLFW_KEY_A, GLFW_RELEASE, GLFW_MOD_SUPER | locks);
                assertInputSelection(input, -1, -1, 1);

                dispatchKey(manager, GLFW_KEY_A, GLFW_PRESS, GLFW_MOD_SUPER | locks);
                assertInputSelection(input, 0, text.length(), 0);
                manager.poll = () -> manager.getCallbackManager().getCharCallback().invoke(0, 'x');
                manager.solveEvents();
                assertEquals("x", input.getContentString());
                assertInputSelection(input, -1, -1, 1);
            } finally {
                if (originalOsName == null) {
                    System.clearProperty("os.name");
                } else {
                    System.setProperty("os.name", originalOsName);
                }
            }
        }
    }

    @Test
    void unavailableClipboardDoesNotChangeInputOrSelection() {
        assumeTrue(GraphicsEnvironment.isHeadless());
        TestGameManager manager = new TestGameManager();
        InputBox input = new InputBox(manager.getGameWindow());
        input.setInFocusNow(true);
        input.setContentString("keep");
        manager.getGameWindowComponentTree().getRoot().newNode(input);

        for (int key : List.of(GLFW_KEY_C, GLFW_KEY_X, GLFW_KEY_V)) {
            assertDoesNotThrow(() -> input.process(new KeyboardEvent(0, key, 0, GLFW_PRESS, GLFW_MOD_CONTROL)));
        }
        input.setNowSelectStartPos(1);
        input.setNowSelectEndPos(4);
        for (int key : List.of(GLFW_KEY_C, GLFW_KEY_X, GLFW_KEY_V)) {
            assertDoesNotThrow(() -> input.process(new KeyboardEvent(0, key, 0, GLFW_PRESS, GLFW_MOD_CONTROL)));
        }
        assertEquals("keep", input.getContentString());
        assertEquals(1, input.getNowSelectStartPos());
        assertEquals(4, input.getNowSelectEndPos());
    }

    @Test
    void movesAndDeletesSupplementaryCharactersAsWholeCodePoints() {
        TestGameManager manager = new TestGameManager();
        InputBox input = new InputBox(manager.getGameWindow());
        input.setInFocusNow(true);
        manager.getGameWindowComponentTree().getRoot().newNode(input);
        String text = "A\uD83D\uDE80B";

        input.setContentString(text);
        input.setNowInsertPos(1);
        manager.poll = () -> {
            manager.getCallbackManager().getKeyCallback().invoke(0, GLFW_KEY_RIGHT, 0, GLFW_PRESS, 0);
            manager.getCallbackManager().getCharCallback().invoke(0, 'x');
        };
        manager.solveEvents();
        assertEquals("A\uD83D\uDE80xB", input.getContentString());

        input.setContentString(text);
        input.setNowInsertPos(3);
        manager.poll = () -> manager.getCallbackManager().getKeyCallback()
                .invoke(0, GLFW_KEY_BACKSPACE, 0, GLFW_PRESS, 0);
        manager.solveEvents();
        assertEquals("AB", input.getContentString());
        assertEquals(1, input.getNowInsertPos());

        input.setContentString(text);
        manager.poll = () -> manager.getCallbackManager().getKeyCallback()
                .invoke(0, GLFW_KEY_DELETE, 0, GLFW_PRESS, 0);
        manager.solveEvents();
        assertEquals("AB", input.getContentString());
        assertEquals(1, input.getNowInsertPos());

        input.setContentString("A\uD83D\uDE80");
        input.setNowInsertPos(3);
        dispatchKey(manager, GLFW_KEY_BACKSPACE, GLFW_PRESS, 0);
        assertEquals("A", input.getContentString());
        assertInputSelection(input, -1, -1, 1);

        String suffix = "B\uD842\uDFB7";
        input.setContentString("\uD83D\uDE80" + suffix);
        input.setNowInsertPos(0);
        dispatchKey(manager, GLFW_KEY_DELETE, GLFW_PRESS, 0);
        assertEquals(suffix, input.getContentString());
        assertInputSelection(input, -1, -1, 0);

        input.setContentString("A\uD83D\uDE80" + suffix);
        input.setNowSelectStartPos(3);
        input.setNowSelectEndPos(0);
        dispatchKey(manager, GLFW_KEY_DELETE, GLFW_PRESS, 0);
        assertEquals(suffix, input.getContentString());
        assertInputSelection(input, -1, -1, 0);
    }

    @Test
    void allowListKeepsACompleteSupplementaryCodePointOrRejectsIt() {
        TestGameManager manager = new TestGameManager();
        InputBox input = new InputBox(manager.getGameWindow());
        String text = "A\uD842\uDFB7B";
        input.getAllowCharSet().addAll(List.of('A', 'B', '\uD842'));

        input.setContentString(text);

        assertEquals("AB", input.getContentString());
        input.getAllowCharSet().add('\uDFB7');
        input.setContentString(text);
        assertEquals(text, input.getContentString());
    }

    @Test
    void rejectingOneSurrogateKeepsTypedTextBeforeTheExistingSuffix() {
        TestGameManager manager = new TestGameManager();
        InputBox input = new InputBox(manager.getGameWindow());
        input.setInFocusNow(true);
        input.setContentString("ab");
        input.setNowInsertPos(1);
        input.getDisallowCharSet().add('\uDFB7');
        manager.getGameWindowComponentTree().getRoot().newNode(input);

        manager.poll = () -> manager.getCallbackManager().getCharCallback().invoke(0, 0x20BB7);
        manager.solveEvents();

        assertEquals("ab", input.getContentString());
        assertEquals(1, input.getNowInsertPos());

        manager.poll = () -> manager.getCallbackManager().getCharCallback().invoke(0, 'x');
        manager.solveEvents();
        assertEquals("axb", input.getContentString());
        assertEquals(2, input.getNowInsertPos());
    }

    @Test
    void filteredTypingKeepsTheCaretBeforeTheUnchangedSuffix() {
        TestGameManager manager = new TestGameManager();
        InputBox input = new InputBox(manager.getGameWindow());
        input.setContentString("abc");
        input.getAllowCharSet().addAll(List.of('a', 'b', 'c', 'x', 'y', 'z'));
        input.getDisallowCharSet().add('x');
        input.setNowInsertPos(1);
        input.setInFocusNow(true);
        manager.getGameWindowComponentTree().getRoot().newNode(input);

        manager.poll = () -> {
            manager.getCallbackManager().getCharCallback().invoke(0, '!');
            manager.getCallbackManager().getCharCallback().invoke(0, 'x');
            manager.getCallbackManager().getCharCallback().invoke(0, 'y');
        };
        manager.solveEvents();
        assertEquals("aybc", input.getContentString());
        assertEquals(2, input.getNowInsertPos());

        manager.poll = () -> manager.getCallbackManager().getCharCallback().invoke(0, 'z');
        manager.solveEvents();
        assertEquals("ayzbc", input.getContentString());
    }

    @Test
    void rejectedTypingKeepsTheSelectionUntilValidTypingOrDeletion() {
        TestGameManager manager = new TestGameManager();
        InputBox input = new InputBox(manager.getGameWindow());
        input.getAllowCharSet().addAll(List.of('1', '2', '3'));
        input.setContentString("12");
        input.setInFocusNow(true);
        input.setNowSelectStartPos(1);
        input.setNowSelectEndPos(2);
        input.setNowInsertPos(2);
        manager.getGameWindowComponentTree().getRoot().newNode(input);

        manager.poll = () -> manager.getCallbackManager().getCharCallback().invoke(0, 'x');
        manager.solveEvents();
        assertEquals("12", input.getContentString());
        assertInputSelection(input, 1, 2, 2);

        manager.poll = () -> manager.getCallbackManager().getCharCallback().invoke(0, '3');
        manager.solveEvents();
        assertEquals("13", input.getContentString());
        assertInputSelection(input, -1, -1, 2);

        input.setNowSelectStartPos(1);
        input.setNowSelectEndPos(2);
        dispatchKey(manager, GLFW_KEY_DELETE, GLFW_PRESS, 0);
        assertEquals("1", input.getContentString());
        assertInputSelection(input, -1, -1, 1);

        input.setContentString("12");
        input.getDisallowCharSet().add('1');
        input.setNowSelectStartPos(1);
        input.setNowSelectEndPos(2);
        input.setNowInsertPos(2);
        manager.poll = () -> manager.getCallbackManager().getCharCallback().invoke(0, '3');
        manager.solveEvents();
        assertEquals("3", input.getContentString());
        assertInputSelection(input, -1, -1, 1);
    }

    @Test
    void supplementaryInsertionThatCannotFitKeepsTheExistingSuffix() {
        verifyRejectedSupplementaryInsertionKeepsSuffix(false, 3, "ABCx");
    }

    @Test
    void filteredSupplementaryInsertionKeepsTheExistingSuffix() {
        verifyRejectedSupplementaryInsertionKeepsSuffix(true, 1, "AxBC");
    }

    private static void verifyRejectedSupplementaryInsertionKeepsSuffix(boolean filter, int caret, String afterTyping) {
        try (TestGameManager manager = new TestGameManager()) {
            InputBox input = new InputBox(manager.getGameWindow());
            input.setContentString("ABCD");
            input.setContentStringLengthLimit(4);
            input.setNowInsertPos(caret);
            input.setInFocusNow(true);
            if (filter) {
                input.getDisallowCharSet().add('\uDFB7');
            }
            manager.getGameWindowComponentTree().getRoot().newNode(input);

            manager.poll = () -> manager.getCallbackManager().getCharCallback().invoke(0, 0x20BB7);
            manager.solveEvents();
            assertEquals("ABCD", input.getContentString());
            assertInputSelection(input, -1, -1, caret);

            manager.poll = () -> manager.getCallbackManager().getCharCallback().invoke(0, 'x');
            manager.solveEvents();
            assertEquals(afterTyping, input.getContentString());
            assertInputSelection(input, -1, -1, caret + 1);
        }
    }

    @Test
    void filteredSelectionReplacementKeepsTheCaretAfterTheRetainedCodePoint() {
        TestGameManager manager = new TestGameManager();
        InputBox input = new InputBox(manager.getGameWindow());
        input.setAllowMultiLine(false);
        input.setContentString("abcd");
        input.setNowSelectStartPos(3);
        input.setNowSelectEndPos(1);

        input.insertString("x\n\uD83D\uDE80");

        assertEquals("ax\uD83D\uDE80d", input.getContentString());
        assertEquals(4, input.getNowInsertPos());
        assertEquals(-1, input.getNowSelectStartPos());
        assertEquals(-1, input.getNowSelectEndPos());
    }

    @Test
    void tracksTheCaretWhenTheExistingPrefixIsFilteredAfterLimitingLength() {
        TestGameManager manager = new TestGameManager();
        InputBox input = new InputBox(manager.getGameWindow());
        input.setContentString("abcdef");
        input.getAllowCharSet().addAll(List.of('a', 'c', 'd', 'x'));
        input.setNowInsertPos(2);
        input.setContentStringLengthLimit(5);

        input.insertString("x!");

        assertEquals("axc", input.getContentString());
        assertEquals(2, input.getNowInsertPos());
    }

    @Test
    void applyingTheLengthLimitClampsTheCaretAndRetainedReverseSelection() {
        TestGameManager manager = new TestGameManager();
        InputBox input = new InputBox(manager.getGameWindow());
        input.setContentString("A\uD842\uDFB7BC");
        input.setNowInsertPos(5);
        input.setNowSelectStartPos(5);
        input.setNowSelectEndPos(3);
        input.setContentStringLengthLimit(4);

        input.applyContentStringLengthLimit();

        assertAll(
                () -> assertEquals("A\uD842\uDFB7B", input.getContentString()),
                () -> assertEquals(4, input.getNowInsertPos()),
                () -> assertEquals(4, input.getNowSelectStartPos()),
                () -> assertEquals(3, input.getNowSelectEndPos()));
    }

    @Test
    void applyingALengthLimitInsideASupplementaryPairClearsTheRemovedSelection() {
        TestGameManager manager = new TestGameManager();
        InputBox input = new InputBox(manager.getGameWindow());
        input.setContentString("A\uD842\uDFB7B");
        input.setNowInsertPos(3);
        input.setNowSelectStartPos(1);
        input.setNowSelectEndPos(3);
        input.setInFocusNow(true);
        manager.getGameWindowComponentTree().getRoot().newNode(input);
        input.setContentStringLengthLimit(2);

        input.applyContentStringLengthLimit();

        assertAll(
                () -> assertEquals("A", input.getContentString()),
                () -> assertEquals(1, input.getNowInsertPos()),
                () -> assertEquals(-1, input.getNowSelectStartPos()),
                () -> assertEquals(-1, input.getNowSelectEndPos()));

        manager.poll = () -> manager.getCallbackManager().getCharCallback().invoke(0, 'x');
        manager.solveEvents();
        assertEquals("Ax", input.getContentString());
        assertEquals(2, input.getNowInsertPos());
    }

    @Test
    void lengthLimitsDoNotLeaveHalfOfASupplementaryCharacter() {
        TestGameManager manager = new TestGameManager();
        InputBox input = new InputBox(manager.getGameWindow());
        input.setContentStringLengthLimit(2);
        input.setContentString("A\uD83D\uDE80B");
        assertEquals("A", input.getContentString());
    }

    @Test
    void shiftLeftSelectsAndReplacesASupplementaryCodePoint() {
        TestGameManager manager = new TestGameManager();
        InputBox input = new InputBox(manager.getGameWindow());
        input.setInFocusNow(true);
        input.setContentString("A\uD842\uDFB7B");
        input.setNowInsertPos(3);
        manager.getGameWindowComponentTree().getRoot().newNode(input);

        manager.poll = () -> {
            manager.getCallbackManager().getKeyCallback().invoke(0, GLFW_KEY_LEFT, 0, GLFW_PRESS, GLFW_MOD_SHIFT);
            manager.getCallbackManager().getCharCallback().invoke(0, 'x');
        };
        manager.solveEvents();

        assertEquals("AxB", input.getContentString());
        assertInputSelection(input, -1, -1, 2);
    }

    @Test
    void shiftArrowsExtendAndReverseSelectionUsingKeyRepeats() {
        TestGameManager manager = new TestGameManager();
        InputBox input = new InputBox(manager.getGameWindow());
        input.setInFocusNow(true);
        input.setContentString("abc");
        input.setNowInsertPos(1);
        manager.getGameWindowComponentTree().getRoot().newNode(input);

        dispatchKey(manager, GLFW_KEY_RIGHT, GLFW_PRESS, GLFW_MOD_SHIFT);
        assertInputSelection(input, 1, 2, 2);
        dispatchKey(manager, GLFW_KEY_RIGHT, GLFW_REPEAT, GLFW_MOD_SHIFT);
        assertInputSelection(input, 1, 3, 3);
        dispatchKey(manager, GLFW_KEY_LEFT, GLFW_PRESS, GLFW_MOD_SHIFT);
        assertInputSelection(input, 1, 2, 2);
        dispatchKey(manager, GLFW_KEY_LEFT, GLFW_REPEAT, GLFW_MOD_SHIFT);
        assertInputSelection(input, -1, -1, 1);
        dispatchKey(manager, GLFW_KEY_LEFT, GLFW_REPEAT, GLFW_MOD_SHIFT);
        assertInputSelection(input, 0, 1, 0);
    }

    @Test
    void mainAndKeypadEnterUseTheSameInputBoxEditingRules() {
        for (int key : List.of(GLFW_KEY_ENTER, GLFW_KEY_KP_ENTER)) {
            TestGameManager manager = new TestGameManager();
            InputBox input = new InputBox(manager.getGameWindow());
            input.setInFocusNow(true);
            input.setContentString("A\uD842\uDFB7B");
            input.setNowSelectStartPos(1);
            input.setNowSelectEndPos(3);
            input.setNowInsertPos(3);
            manager.getGameWindowComponentTree().getRoot().newNode(input);

            dispatchKey(manager, key, GLFW_PRESS, 0);
            assertEquals("A\nB", input.getContentString(), "Enter key " + key);
            assertInputSelection(input, -1, -1, 2);
            dispatchKey(manager, key, GLFW_REPEAT, 0);
            assertEquals("A\n\nB", input.getContentString());
            assertInputSelection(input, -1, -1, 3);
            dispatchKey(manager, key, GLFW_RELEASE, 0);
            assertEquals("A\n\nB", input.getContentString());
            assertInputSelection(input, -1, -1, 3);

            input.setAllowMultiLine(false);
            input.setContentString("ABC");
            input.setNowSelectStartPos(1);
            input.setNowSelectEndPos(2);
            input.setNowInsertPos(2);
            dispatchKey(manager, key, GLFW_PRESS, 0);
            dispatchKey(manager, key, GLFW_REPEAT, 0);
            dispatchKey(manager, key, GLFW_RELEASE, 0);
            assertEquals("ABC", input.getContentString());
            assertInputSelection(input, 1, 2, 2);
        }
    }

    @Test
    void homeAndEndMoveToLineOrDocumentBoundaries() {
        TestGameManager manager = new TestGameManager();
        InputBox input = new InputBox(manager.getGameWindow());
        input.setInFocusNow(true);
        input.setContentString("A\uD842\uDFB7B\nxy\n\nZ");
        input.setNowInsertPos(6);
        input.setNowSelectStartPos(5);
        input.setNowSelectEndPos(7);
        manager.getGameWindowComponentTree().getRoot().newNode(input);

        dispatchKey(manager, GLFW_KEY_HOME, GLFW_PRESS, 0);
        assertInputSelection(input, -1, -1, 5);
        dispatchKey(manager, GLFW_KEY_END, GLFW_PRESS, 0);
        assertInputSelection(input, -1, -1, 7);
        dispatchKey(manager, GLFW_KEY_HOME, GLFW_PRESS, GLFW_MOD_CONTROL);
        assertInputSelection(input, -1, -1, 0);
        dispatchKey(manager, GLFW_KEY_END, GLFW_PRESS, GLFW_MOD_CONTROL);
        assertInputSelection(input, -1, -1, 10);

        input.setNowInsertPos(8);
        dispatchKey(manager, GLFW_KEY_HOME, GLFW_PRESS, 0);
        assertInputSelection(input, -1, -1, 8);
        dispatchKey(manager, GLFW_KEY_END, GLFW_PRESS, 0);
        assertInputSelection(input, -1, -1, 8);
    }

    @Test
    void shiftEndSelectsTheCurrentLineSuffixForReplacement() {
        TestGameManager manager = new TestGameManager();
        InputBox input = new InputBox(manager.getGameWindow());
        input.setInFocusNow(true);
        input.setContentString("A\uD842\uDFB7B\nZ");
        input.setNowInsertPos(1);
        manager.getGameWindowComponentTree().getRoot().newNode(input);

        manager.poll = () -> {
            manager.getCallbackManager().getKeyCallback().invoke(0, GLFW_KEY_END, 0, GLFW_PRESS, GLFW_MOD_SHIFT);
            manager.getCallbackManager().getCharCallback().invoke(0, 'x');
        };
        manager.solveEvents();

        assertEquals("Ax\nZ", input.getContentString());
        assertInputSelection(input, -1, -1, 2);

        input.setNowInsertPos(input.getContentString().length());
        dispatchKey(manager, GLFW_KEY_HOME, GLFW_PRESS, GLFW_MOD_CONTROL | GLFW_MOD_SHIFT);
        assertInputSelection(input, 0, 4, 0);
    }

    private static void dispatchKey(TestGameManager manager, int key, int action, int mods) {
        manager.poll = () -> manager.getCallbackManager().getKeyCallback()
                .invoke(0, key, 0, action, mods);
        manager.solveEvents();
    }

    private static void assertInputSelection(InputBox input, int start, int end, int caret) {
        assertEquals(start, input.getNowSelectStartPos());
        assertEquals(end, input.getNowSelectEndPos());
        assertEquals(caret, input.getNowInsertPos());
    }

    @Test
    void arrowKeysCollapseTheSelectionBeforeTyping() {
        TestGameManager manager = new TestGameManager();
        InputBox input = new InputBox(manager.getGameWindow());
        input.setInFocusNow(true);
        input.setContentString("abcd");
        manager.getGameWindowComponentTree().getRoot().newNode(input);
        input.setNowSelectStartPos(1);
        input.setNowSelectEndPos(3);
        input.setNowInsertPos(1);

        manager.poll = () -> {
            manager.getCallbackManager().getKeyCallback().invoke(0, GLFW_KEY_RIGHT, 0, GLFW_PRESS, 0);
            manager.getCallbackManager().getCharCallback().invoke(0, 'x');
        };
        manager.solveEvents();
        assertEquals("abcxd", input.getContentString());

        input.setNowSelectStartPos(4);
        input.setNowSelectEndPos(1);
        input.setNowInsertPos(4);
        manager.poll = () -> {
            manager.getCallbackManager().getKeyCallback().invoke(0, GLFW_KEY_LEFT, 0, GLFW_PRESS, 0);
            manager.getCallbackManager().getCharCallback().invoke(0, 'y');
        };
        manager.solveEvents();
        assertEquals("aybcxd", input.getContentString());
    }

    @Test
    void replacingTextClampsThePreviousCursorAndSelection() {
        TestGameManager manager = new TestGameManager();
        InputBox input = new InputBox(manager.getGameWindow());
        input.setInFocusNow(true);
        input.setContentString("long text");
        input.setNowSelectStartPos(4);
        input.setNowSelectEndPos(9);
        input.setNowInsertPos(9);
        manager.getGameWindowComponentTree().getRoot().newNode(input);
        input.setContentString("a");

        manager.poll = () -> manager.getCallbackManager().getCharCallback().invoke(0, 'z');
        manager.solveEvents();

        assertEquals("az", input.getContentString());
        assertEquals(2, input.getNowInsertPos());
        assertEquals(-1, input.getNowSelectStartPos());

        input.setContentString("abc");
        input.setNowInsertPos(3);
        manager.poll = () -> {
            manager.getCallbackManager().getKeyCallback().invoke(0, GLFW_KEY_BACKSPACE, 0, GLFW_PRESS, 0);
            manager.getCallbackManager().getCharCallback().invoke(0, 'x');
        };
        manager.solveEvents();
        assertEquals("abx", input.getContentString());
    }

    @Test
    void preservesEditingOrderOnTheManagerDispatchThread() {
        CompletableFuture.runAsync(this::sendsTextToFocusedInputBoxBeforeBackspace,
                        task -> new Thread(task, "input-dispatch-test").start())
                .orTimeout(2, TimeUnit.SECONDS).join();
    }

    @Test
    void defersAWorkerProcessorToTheOwningBatch() {
        TestGameManager manager = new TestGameManager();
        List<Thread> calls = new ArrayList<>();
        Thread owner = Thread.currentThread();
        var processor = new MainThreadEventProcessor<Event>(manager, event -> {
            calls.add(Thread.currentThread());
            return event;
        });
        manager.eventListAdd(eventManager -> {
            CompletableFuture.runAsync(() -> processor.apply(Event.EMPTY))
                    .orTimeout(2, TimeUnit.SECONDS).join();
            assertEquals(List.of(), calls);
            return Set.of();
        });

        manager.solveEvents();
        manager.solveEvents();

        assertEquals(List.of(owner), calls);
    }

    @Test
    void queuedResizeNotificationsDoNotRestoreOlderWindowDimensions() {
        TestGameManager manager = new TestGameManager();
        GameWindow window = manager.getGameWindow();
        List<Integer> notifications = new ArrayList<>();
        TestComponent component = new TestComponent(window);
        component.registerProcessor(WindowResizeEvent.class, event -> {
            notifications.add(event.getWidth());
            assertEquals(960, window.getRealWindowWidth());
            assertEquals(540, window.getRealWindowHeight());
            return event.getWidth() == 960 ? null : event;
        });
        manager.getGameWindowComponentTree().getRoot().newNode(component);
        manager.poll = () -> {
            var callback = manager.getCallbackManager().wrapWindowSizeCallback();
            callback.invoke(0, 800, 600);
            callback.invoke(0, 960, 540);
        };

        manager.solveEvents();

        assertEquals(List.of(800, 960), notifications);
        assertEquals(960, window.getRealWindowWidth());
        assertEquals(540, window.getRealWindowHeight());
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
    void windowCloseRequestSkipsTheRemainderOfTheUnstartedUpdate() {
        List<String> calls = new ArrayList<>();
        try (var manager = tracedLogicManager(calls, false)) {
            manager.poll = () -> {
                calls.add("window-close");
                manager.getCallbackManager().getWindowCloseCallback().invoke(0);
            };
            manager.setAlive(true);
            manager.runLoop(() -> 0L, ignored -> { });

            assertEquals(List.of("window-close"), calls);
            assertEquals(0, manager.getNowFrameIndex());
            assertFalse(manager.isCanRender());
        }
    }

    @Test
    void closeFromTheBeforeUpdateHookDoesNotUpdateClosedResources() {
        List<String> calls = new ArrayList<>();
        try (var manager = tracedLogicManager(calls, false)) {
            manager.getCodePluginManager().putCodePlugin(rightBeforeUpdate, game -> {
                calls.add("close");
                game.close();
                return null;
            });
            manager.setAlive(true);
            manager.runLoop(() -> 0L, ignored -> { });

            assertEquals(List.of("after-events", "close"), calls);
            assertEquals(0, manager.getNowFrameIndex());
            assertTrue(manager.getScheduledExecutorService().isShutdown());
        }
    }

    @Test
    void anUpdateThatRequestsShutdownStillCompletesTheLogicFrame() {
        List<String> calls = new ArrayList<>();
        try (var manager = tracedLogicManager(calls, true)) {
            manager.setAlive(true);
            manager.runLoop(() -> 0L, ignored -> { });

            assertEquals(List.of("after-events", "update", "after-update", "after-frame"), calls);
            assertEquals(1, manager.getNowFrameIndex());
            assertFalse(manager.isCanRender());
        }
    }

    @Test
    void canStepLogicManuallyBeforeStartingTheGame() {
        List<String> calls = new ArrayList<>();
        try (var manager = tracedLogicManager(calls, false)) {
            assertFalse(manager.isAlive());

            manager.loopOnce();

            assertEquals(List.of("after-events", "update", "after-update", "after-frame"), calls);
            assertEquals(1, manager.getNowFrameIndex());
        }
    }

    private static TestGameManager tracedLogicManager(List<String> calls, boolean stopDuringUpdate) {
        var manager = new TestGameManager() {
            @Override
            protected void update() {
                calls.add("update");
                if (stopDuringUpdate) {
                    shutdown();
                }
            }

            @Override
            protected void draw() {
                calls.add("draw");
            }
        };
        manager.getDataCenter().getGameSettings().setMaxFPS(0);
        var plugins = manager.getCodePluginManager();
        plugins.putCodePlugin(rightAfterSolveEvents, ignored -> {
            calls.add("after-events");
            return null;
        });
        plugins.putCodePlugin(rightAfterUpdate, ignored -> {
            calls.add("after-update");
            return null;
        });
        plugins.putCodePlugin(rightAfterLogicFrame, ignored -> {
            calls.add("after-frame");
            return null;
        });
        return manager;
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

    @Test
    void fixedLogicRateIsIndependentOfThePresentationLimit() {
        for (int drawRate : List.of(30, 60, 144)) {
            AtomicLong time = new AtomicLong();
            AtomicInteger updates = new AtomicInteger();
            AtomicInteger draws = new AtomicInteger();
            try (var manager = new TestGameManager() {
                @Override
                protected void loopOnce() {
                    assertEquals(1.0 / 60, getTimeToLastUpdate());
                    updates.incrementAndGet();
                }

                @Override
                protected void draw() {
                    draws.incrementAndGet();
                }
            }) {
                var settings = manager.getDataCenter().getGameSettings();
                settings.setLogicFPS(60);
                settings.setMaxFPS(drawRate);
                manager.setAlive(true);
                manager.runLoop(time::get, nanos -> {
                    if (time.get() == 1_000_000_000) {
                        manager.shutdown();
                    } else {
                        time.updateAndGet(now -> Math.min(1_000_000_000, now + nanos));
                    }
                });

                assertEquals(60, updates.get(), "simulation steps at " + drawRate + " FPS");
                assertEquals(drawRate, draws.get(), "presentation attempts");
            }
        }
    }

    @Test
    void reportsPresentedFramesWithinEachSample() {
        AtomicLong time = new AtomicLong();
        List<String> messages = new ArrayList<>();
        String loopThread = Thread.currentThread().getName();
        var appender = new AppenderSkeleton() {
            @Override
            protected void append(LoggingEvent event) {
                String message = event.getRenderedMessage();
                if (loopThread.equals(event.getThreadName()) && message.startsWith("FPS : ")) {
                    messages.add(message);
                }
            }

            @Override
            public void close() {
            }

            @Override
            public boolean requiresLayout() {
                return false;
            }
        };
        Logger logger = Logger.getLogger(GameManager.class);
        logger.addAppender(appender);
        try (var manager = new TestGameManager() {
            private int draws;

            @Override
            protected void loopOnce() {
                time.addAndGet(5_000_000_000L);
            }

            @Override
            protected void draw() {
                draws++;
                if (draws == 4 || draws == 5) {
                    recordPresentedFrame();
                } else {
                    super.draw();
                }
                if (draws == 7) {
                    shutdown();
                }
            }
        }) {
            manager.getDataCenter().getGameSettings().setMaxFPS(0);
            manager.setAlive(true);
            manager.runLoop(time::get, ignored -> {
                throw new AssertionError("Uncapped loop should not wait for a frame");
            });
        } finally {
            logger.removeAppender(appender);
        }

        assertEquals(List.of("FPS : 0.0", "FPS : 0.2", "FPS : 0.0"), messages);
    }

    @Test
    void failedUpdateDoesNotPermitAnEarlyDrawOnTheNextLoop() {
        var failure = new IllegalStateException("test update failure");
        List<String> calls = new ArrayList<>();
        try (var manager = new TestGameManager() {
            private boolean failNextUpdate = true;

            @Override
            protected void loopOnce() {
                if (failNextUpdate) {
                    failNextUpdate = false;
                    calls.add("failed update");
                    throw failure;
                }
                calls.add("update");
            }

            @Override
            protected void draw() {
                calls.add("draw");
                shutdown();
            }
        }) {
            manager.getDataCenter().getGameSettings().setMaxFPS(20);
            manager.setAlive(true);
            var time = new AtomicLong();

            assertSame(failure, assertThrows(IllegalStateException.class,
                    () -> manager.runLoop(time::get, time::addAndGet)));
            boolean readyAfterFailure = manager.isCanRender();

            time.set(0);
            manager.runLoop(time::get, nanos -> {
                calls.add("wait");
                time.addAndGet(nanos);
            });

            assertAll(
                    () -> assertFalse(readyAfterFailure),
                    () -> assertEquals(List.of("failed update", "wait", "update", "draw"), calls));
        }
    }

    @Test
    void interruptionEndsTheFrameWaitWithoutAnotherWait() {
        runOnFrameLoopThread(() -> {
            try (var manager = new TestGameManager()) {
                manager.getDataCenter().getGameSettings().setMaxFPS(20);
                manager.setAlive(true);
                var waits = new AtomicInteger();

                manager.runLoop(() -> 0L, nanos -> {
                    if (waits.incrementAndGet() == 1) {
                        Thread.currentThread().interrupt();
                        LockSupport.parkNanos(nanos);
                    } else {
                        manager.shutdown();
                    }
                });

                assertEquals(1, waits.get());
                assertTrue(Thread.currentThread().isInterrupted());
            }
        });
    }

    @Test
    void interruptionDuringCatchUpSkipsRemainingStepsAndDraw() {
        runOnFrameLoopThread(() -> {
            var steps = new AtomicInteger();
            var draws = new AtomicInteger();
            try (var manager = new TestGameManager() {
                @Override
                protected void loopOnce() {
                    if (steps.incrementAndGet() == 1) {
                        Thread.currentThread().interrupt();
                    }
                }

                @Override
                protected void draw() {
                    draws.incrementAndGet();
                }
            }) {
                manager.getDataCenter().getGameSettings().setMaxFPS(20);
                manager.setAlive(true);
                var time = new AtomicLong();

                manager.runLoop(() -> time.getAndSet(250_000_000), ignored -> manager.shutdown());

                assertAll(
                        () -> assertEquals(1, steps.get()),
                        () -> assertEquals(0, draws.get()),
                        () -> assertFalse(manager.isCanRender()),
                        () -> assertTrue(Thread.currentThread().isInterrupted()));
            }
        });
    }

    private static void runOnFrameLoopThread(Runnable test) {
        CompletableFuture.runAsync(test, task -> new Thread(task, "interrupted-frame-loop-test").start())
                .orTimeout(5, TimeUnit.SECONDS).join();
    }

    @Test
    void sameElapsedTimeProducesTheSameStepsWhenSplitAcrossFrames() {
        assertEquals(1, countSteps(20, 50_000_000));
        assertEquals(1, countSteps(20, 5_000_000, 50_000_000));
        assertEquals(3, countSteps(60, 50_000_000));
        assertEquals(3, countSteps(60, 5_000_000, 50_000_000));
    }

    private static int countSteps(int rate, long... frameTimes) {
        AtomicInteger steps = new AtomicInteger();
        GameManager manager = new TestGameManager() {
            @Override
            protected void loopOnce() {
                steps.incrementAndGet();
            }

            @Override
            protected void draw() {
            }
        };
        manager.getDataCenter().getGameSettings().setMaxFPS(rate);
        manager.setAlive(true);
        AtomicLong time = new AtomicLong();
        AtomicInteger next = new AtomicInteger();
        manager.runLoop(time::get, ignored -> {
            int index = next.getAndIncrement();
            if (index == frameTimes.length) {
                manager.shutdown();
            } else {
                time.set(frameTimes[index]);
            }
        });
        return steps.get();
    }

    private static Event event(List<String> calls, String name) {
        return manager -> {
            calls.add(name);
            return Set.of();
        };
    }

    private record PanelInput(boolean consume) implements Event {
        @Override
        public Set<Event> apply(GameManager manager) {
            return manager.getGameWindowComponentTree().process(this);
        }
    }

    private record FollowUpEvent(int hash, Event handler) implements Event {
        @Override
        public int hashCode() {
            return hash;
        }

        @Override
        public Set<Event> apply(GameManager manager) {
            return handler.apply(manager);
        }
    }

    private static final class TrackedRadioButton extends RadioButton {
        private int closes;

        private TrackedRadioButton(RadioButtonsPanel panel) {
            super(panel.getGameWindow(), panel.getRadioButtonGroup(), null, null, null);
        }

        @Override
        public void close() {
            closes++;
            super.close();
        }

        @Override
        public boolean equals(Object other) {
            return other instanceof TrackedRadioButton button && getRadioButtonGroup() == button.getRadioButtonGroup();
        }

        @Override
        public int hashCode() {
            return System.identityHashCode(getRadioButtonGroup());
        }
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
            MouseButtonEvent readMouseButtonEvent(long handle, int button, int action, int mods) {
                return new MouseButtonEvent(handle, button, action, mods, getMousePosX(), getMousePosY());
            }

            @Override
            public void pollEvents() {
                Runnable input = poll;
                poll = () -> { };
                input.run();
            }
        };

        TestGameManager() {
            this(true);
        }

        TestGameManager(boolean installSettings) {
            if (installSettings) {
                getDataCenter().setGameSettings(new GameSettings(null));
            }
            getGameWindowComponentTree().init();
        }

        void mouseAt(float x, int action) {
            window.setMousePosX(x);
            window.setMousePosY(30);
            poll = () -> getCallbackManager().getMouseButtonCallback().invoke(0, GLFW_MOUSE_BUTTON_LEFT, action, 0);
            solveEvents();
        }

        @Override
        public GameWindow getGameWindow() {
            return window;
        }
    }
}
