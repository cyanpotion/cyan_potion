package com.xenoamess.cyan_potion.base.io.input.gamepad;

import com.studiohartman.jamepad.ControllerManager;
import com.studiohartman.jamepad.ControllerState;
import com.xenoamess.cyan_potion.base.GameManager;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static com.xenoamess.cyan_potion.base.io.input.gamepad.GamepadInputManager.Readiness.LOADING;
import static com.xenoamess.cyan_potion.base.io.input.gamepad.GamepadInputManager.Readiness.READY;
import static com.xenoamess.cyan_potion.base.io.input.gamepad.GamepadInputManager.Readiness.UNAVAILABLE;
import static org.junit.jupiter.api.Assertions.*;

class AsyncJamepadTest {
    @Test
    void adoptsTheBackendOnceOnTheGameThreadAndKeepsNativeCallsOnTheWorker() throws InterruptedException {
        try (var game = new GameManager()) {
            var backend = new BlockedBackend();
            var caller = Thread.currentThread();
            var notification = new AtomicReference<Thread>();
            var notifications = new AtomicInteger();
            try (var input = input(game, backend)) {
                assertTimeoutPreemptively(Duration.ofSeconds(2), () -> input.startAsyncJamepad(() -> {
                    notification.set(Thread.currentThread());
                    notifications.incrementAndGet();
                }));
                assertTrue(backend.started.await(2, TimeUnit.SECONDS));
                input.update();
                assertEquals(LOADING, input.readiness());
                assertTrue(input.getGamepadDatas().isEmpty());
                backend.release.release();
                for (int attempts = 0; attempts < 200 && input.readiness() == LOADING; attempts++) {
                    Thread.sleep(10);
                    input.update();
                }
                assertEquals(READY, input.readiness());
                assertSame(caller, notification.get());
                assertNotSame(caller, backend.owner.get());
                assertEquals(4, input.getGamepadDatas().size());
                input.update();
                assertEquals(1, notifications.get());
            } finally {
                backend.release.release();
            }
            assertTrue(backend.closed.await(2, TimeUnit.SECONDS));
            assertSame(backend.owner.get(), backend.closer.get());
        }
    }

    @Test
    void shutdownDoesNotWaitForUninterruptibleInitializationOrPublishLateReady() throws InterruptedException {
        try (var game = new GameManager()) {
            var backend = new BlockedBackend();
            var notifications = new AtomicInteger();
            try (var input = input(game, backend)) {
                input.startAsyncJamepad(notifications::incrementAndGet);
                assertTrue(backend.started.await(2, TimeUnit.SECONDS));
                assertTimeoutPreemptively(Duration.ofSeconds(2), input::close);
                assertEquals(UNAVAILABLE, input.readiness());
                backend.release.release();
                assertTrue(backend.closed.await(2, TimeUnit.SECONDS));
                assertSame(backend.owner.get(), backend.closer.get());
                input.update();
                assertTrue(input.getGamepadDatas().isEmpty());
                assertEquals(0, notifications.get());
            } finally {
                backend.release.release();
            }
        }
    }

    private static GamepadInputManager input(GameManager game, ControllerManager backend) {
        return new GamepadInputManager(game) {
            @Override
            ControllerManager createJamepadControllerManager(int slots) { return backend; }

            @Override
            boolean isJamepadSlotConnected(ControllerManager controllerManager, int slot) { return false; }
        };
    }

    private static final class BlockedBackend extends ControllerManager {
        final CountDownLatch started = new CountDownLatch(1);
        final Semaphore release = new Semaphore(0);
        final CountDownLatch closed = new CountDownLatch(1);
        final AtomicReference<Thread> owner = new AtomicReference<>();
        final AtomicReference<Thread> closer = new AtomicReference<>();

        BlockedBackend() {
            super(4);
        }

        @Override
        public void initSDLGamepad() {
            owner.set(Thread.currentThread());
            started.countDown();
            release.acquireUninterruptibly();
        }

        @Override
        public void update() { }

        @Override
        public ControllerState getState(int slot) { return null; }

        @Override
        public void quitSDLGamepad() {
            closer.set(Thread.currentThread());
            closed.countDown();
        }
    }
}
