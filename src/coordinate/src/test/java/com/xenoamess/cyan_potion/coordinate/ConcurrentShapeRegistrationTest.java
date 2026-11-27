package com.xenoamess.cyan_potion.coordinate;

import com.xenoamess.cyan_potion.base.GameManager;
import com.xenoamess.cyan_potion.base.GameWindow;
import com.xenoamess.cyan_potion.coordinate.entity.StaticEntity;
import com.xenoamess.cyan_potion.coordinate.physic.shapes.HorizontalRectangle;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

import java.lang.management.ManagementFactory;
import java.util.Set;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

class ConcurrentShapeRegistrationTest {
    @Test
    void waitingRegistrationReadsCellsAfterAnotherThreadMovesTheShape() throws Exception {
        try (var manager = new GameManager()) {
            var scene = new AbstractEntityScene(new GameWindow(manager)) {
                @Override
                protected void initProcessors() {
                }
            };
            var mover = rectangle(scene, 64);
            var obstacle = rectangle(scene, 320);
            var originalCells = mover.getBoxes();
            var registration = new FutureTask<>(mover::register);
            var worker = new Thread(registration, "shape-registration-test");
            worker.setDaemon(true);

            synchronized (scene) {
                worker.start();
                awaitSceneMonitor(worker, scene);
                mover.forceMove(256, 0);
                assertEquals(Set.of(obstacle), scene.getShapeCollisionSet().get(mover));
            }

            boolean collisionFree = registration.get(5, TimeUnit.SECONDS);
            assertAll(
                    () -> assertFalse(collisionFree),
                    () -> assertEquals(320f, mover.getCenterPosX()),
                    () -> assertEquals(obstacle.getBoxes(), scene.getBoxToShapeMap().keySet()),
                    () -> assertTrue(originalCells.stream().noneMatch(scene.getBoxToShapeMap()::containsKey)),
                    () -> assertEquals(Set.of(obstacle), scene.getShapeCollisionSet().get(mover)),
                    () -> assertEquals(Set.of(mover), scene.getShapeCollisionSet().get(obstacle))
            );
            mover.unregister();
            assertTrue(scene.getShapeCollisionSet().isEmpty());
        }
    }

    private static HorizontalRectangle rectangle(AbstractEntityScene scene, float x) {
        var shape = new HorizontalRectangle(null, new Vector3f(x, 64, 0), new Vector3f(24, 24, 0));
        new StaticEntity(scene, x, 64, 24, 24, 0, null, shape).registerShape();
        return shape;
    }

    private static void awaitSceneMonitor(Thread worker, AbstractEntityScene scene) throws InterruptedException {
        var threads = ManagementFactory.getThreadMXBean();
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (worker.isAlive() && System.nanoTime() - deadline < 0) {
            var info = threads.getThreadInfo(worker.getId());
            if (info != null && info.getThreadState() == Thread.State.BLOCKED
                    && info.getLockOwnerId() == Thread.currentThread().getId()
                    && info.getLockInfo().getIdentityHashCode() == System.identityHashCode(scene)) {
                return;
            }
            Thread.sleep(1);
        }
        fail("Registration did not wait for the scene monitor");
    }
}
