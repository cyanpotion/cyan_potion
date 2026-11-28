package com.xenoamess.cyan_potion.base.io.input.gamepad;

import com.studiohartman.jamepad.ControllerManager;
import com.studiohartman.jamepad.ControllerState;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.concurrent.atomic.AtomicReferenceArray;
import java.util.concurrent.locks.ReentrantLock;

/** Owns SDL initialization, polling, vibration and shutdown on one Windows worker. */
final class AsyncJamepad {
    private static final Logger LOGGER = LoggerFactory.getLogger(AsyncJamepad.class);
    private static final ReentrantLock SDL_OWNER = new ReentrantLock();
    private static final long POLL_INTERVAL_MS = 8;

    private record Vibration(float left, float right, int durationMs) {}

    private final AtomicReferenceArray<Vibration> vibrations;
    private final Thread worker;
    private volatile ControllerState[] latest;
    private volatile boolean closing;
    private volatile GamepadInputManager.Readiness readiness = GamepadInputManager.Readiness.LOADING;

    AsyncJamepad(int slots, GamepadInputManager manager) {
        vibrations = new AtomicReferenceArray<>(slots);
        latest = new ControllerState[slots];
        worker = new Thread(() -> run(manager), "cyan-potion-jamepad");
        worker.setDaemon(true);
    }

    void start() { worker.start(); }

    GamepadInputManager.Readiness readiness() { return readiness; }

    ControllerState state(int slot) { return latest[slot]; }

    void vibrate(int slot, float left, float right, int durationMs) {
        if (!closing) vibrations.set(slot, new Vibration(left, right, durationMs));
    }

    void close() {
        closing = true;
        worker.interrupt();
    }

    private void run(GamepadInputManager manager) {
        try {
            SDL_OWNER.lockInterruptibly();
            try {
                if (!closing) poll(manager, manager.createJamepadControllerManager(vibrations.length()));
            } finally {
                SDL_OWNER.unlock();
            }
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        } catch (RuntimeException | LinkageError failure) {
            if (!closing) {
                readiness = GamepadInputManager.Readiness.FAILED;
                LOGGER.warn("Jamepad input is unavailable", failure);
            }
        }
    }

    private void poll(GamepadInputManager manager, ControllerManager backend) throws InterruptedException {
        long started = System.nanoTime();
        backend.initSDLGamepad();
        try {
            while (!closing) {
                backend.update();
                var sample = new ControllerState[vibrations.length()];
                for (int slot = 0; slot < sample.length; slot++) {
                    boolean connected = manager.isJamepadSlotConnected(backend, slot);
                    sample[slot] = connected ? backend.getState(slot) : backend.getState(-1);
                    var vibration = vibrations.getAndSet(slot, null);
                    if (vibration != null && connected) {
                        backend.doVibration(slot, vibration.left(), vibration.right(), vibration.durationMs());
                    }
                }
                latest = sample;
                if (readiness == GamepadInputManager.Readiness.LOADING) {
                    readiness = GamepadInputManager.Readiness.READY;
                    LOGGER.info("Jamepad input ready after {} ms", (System.nanoTime() - started) / 1_000_000);
                }
                Thread.sleep(POLL_INTERVAL_MS);
            }
        } finally {
            backend.quitSDLGamepad();
        }
    }
}
