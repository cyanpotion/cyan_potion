package com.xenoamess.cyan_potion.coordinate;

import com.xenoamess.cyan_potion.base.GameManager;
import com.xenoamess.cyan_potion.base.GameWindow;
import com.xenoamess.cyan_potion.coordinate.entity.AbstractDynamicEntity;
import com.xenoamess.cyan_potion.coordinate.entity.StaticEntity;
import com.xenoamess.cyan_potion.coordinate.physic.shapes.HorizontalRectangle;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

import java.lang.management.ManagementFactory;
import java.util.Set;
import java.util.concurrent.Callable;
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
            var scene = scene(manager);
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

    @Test
    void waitingSourceUnregistrationLeavesTheDestinationRegistrationIntact() throws Exception {
        try (var manager = new GameManager()) {
            var source = scene(manager);
            var destination = scene(manager);
            var mover = rectangle(source, 64);
            var originalOwner = mover.getEntity();
            var destinationOwner = new StaticEntity(destination, 64, 64, 24, 24, 0, null, null);
            var obstacle = rectangle(destination, 64);
            var removal = new FutureTask<Void>(mover::unregister, null);
            var worker = new Thread(removal, "shape-unregistration-test");
            worker.setDaemon(true);

            synchronized (source) {
                worker.start();
                awaitSceneMonitor(worker, source);
                originalOwner.setShape(null);
                destinationOwner.setShape(mover);
                destinationOwner.registerShape();
                assertTrue(source.getBoxToShapeMap().isEmpty());
                assertTrue(mover.isRegistered());
                assertEquals(Set.of(obstacle), destination.getShapeCollisionSet().get(mover));
                assertEquals(Set.of(mover), destination.getShapeCollisionSet().get(obstacle));
            }

            removal.get(5, TimeUnit.SECONDS);
            boolean destinationRegistered = mover.isRegistered();
            mover.unregister();

            assertAll(
                    () -> assertTrue(destinationRegistered),
                    () -> assertEquals(obstacle.getBoxes(), destination.getBoxToShapeMap().keySet()),
                    () -> assertTrue(destination.getBoxToShapeMap().values().stream()
                            .allMatch(shapes -> shapes.size() == 1 && shapes.contains(obstacle))),
                    () -> assertTrue(destination.getShapeCollisionSet().isEmpty()),
                    () -> assertTrue(source.getShapeCollisionSet().isEmpty())
            );
        }
    }

    @Test
    void waitingForcedMovementUpdatesTheSceneThatNowOwnsTheShape() throws Exception {
        try (var manager = new GameManager()) {
            var source = scene(manager);
            var destination = scene(manager);
            var mover = rectangle(source, 64);
            var obstacle = rectangle(destination, 320);
            var destinationOwner = new StaticEntity(destination, 64, 64, 24, 24, 0, null, null);
            var movement = new FutureTask<Void>(() -> mover.forceMove(256, 0), null);
            var worker = new Thread(movement, "transferred-shape-movement-test");
            worker.setDaemon(true);

            synchronized (source) {
                worker.start();
                awaitSceneMonitor(worker, source);
                mover.getEntity().setShape(null);
                destinationOwner.setShape(mover);
                destinationOwner.registerShape();
                assertTrue(source.getBoxToShapeMap().isEmpty());
                assertTrue(mover.isRegistered());
                assertTrue(destination.getShapeCollisionSet().isEmpty());
            }

            movement.get(5, TimeUnit.SECONDS);
            assertAll(
                    () -> assertEquals(320f, mover.getCenterPosX()),
                    () -> assertEquals(obstacle.getBoxes(), destination.getBoxToShapeMap().keySet()),
                    () -> assertTrue(destination.getBoxToShapeMap().values().stream()
                            .allMatch(shapes -> shapes.contains(mover) && shapes.contains(obstacle))),
                    () -> assertEquals(Set.of(obstacle), destination.getShapeCollisionSet().get(mover)),
                    () -> assertEquals(Set.of(mover), destination.getShapeCollisionSet().get(obstacle)),
                    () -> assertTrue(source.getBoxToShapeMap().isEmpty())
            );

            mover.unregister();
            assertTrue(destination.getShapeCollisionSet().isEmpty());
            assertEquals(obstacle.getBoxes(), destination.getBoxToShapeMap().keySet());
        }
    }

    @Test
    void waitingMovementQueryDoesNotUseTheSourceSceneAfterTransfer() throws Exception {
        try (var manager = new GameManager()) {
            var source = scene(manager);
            var destination = scene(manager);
            var mover = rectangle(source, 64);
            var originalOwner = mover.getEntity();
            var obstacle = rectangle(destination, 320);
            var destinationOwner = new StaticEntity(destination, 64, 64, 24, 24, 0, null, null);

            assertFalse(checkWhileChangingOwner(source, () -> mover.canMove(256, 0), () -> {
                originalOwner.setShape(null);
                destinationOwner.setShape(mover);
                destinationOwner.registerShape();
            }));

            assertFalse(mover.canMove(256, 0));
            assertFalse(mover.tryMove(256, 0));
            assertTrue(mover.canMove(128, 0));
            assertEquals(64f, mover.getCenterPosX());
            assertTrue(destination.getBoxToShapeMap().get(mover.getBoxes().iterator().next()).contains(mover));
            assertTrue(destination.getBoxToShapeMap().get(obstacle.getBoxes().iterator().next()).contains(obstacle));
            assertTrue(destination.getShapeCollisionSet().isEmpty());
            assertTrue(source.getBoxToShapeMap().isEmpty());
        }
    }

    @Test
    void waitingEntityMovementDoesNotMoveTheOldOwnerOrItsTransferredShape() throws Exception {
        try (var manager = new GameManager()) {
            var source = scene(manager);
            var destination = scene(manager);
            var mover = rectangle(64);
            var originalOwner = movingEntity(source, mover);
            var destinationOwner = movingEntity(destination, null);
            originalOwner.registerShape();

            assertFalse(checkWhileChangingOwner(source, () -> originalOwner.tryMove(256, 0), () -> {
                originalOwner.setShape(null);
                destinationOwner.setShape(mover);
                destinationOwner.registerShape();
            }));

            assertEquals(64f, originalOwner.getCenterPosX());
            assertEquals(64f, originalOwner.getPicture().getCenterPosX());
            assertEquals(64f, mover.getCenterPosX());
            assertTrue(source.getBoxToShapeMap().isEmpty());
            assertEquals(mover.getBoxes(), destination.getBoxToShapeMap().keySet());
            assertTrue(destination.getShapeCollisionSet().isEmpty());

            assertTrue(destinationOwner.tryMove(256, 0));
            assertEquals(320f, destinationOwner.getCenterPosX());
            assertEquals(320f, destinationOwner.getPicture().getCenterPosX());
            assertEquals(320f, mover.getCenterPosX());
            assertEquals(mover.getBoxes(), destination.getBoxToShapeMap().keySet());
            assertEquals(64f, originalOwner.getCenterPosX());
        }
    }

    @Test
    void detachedShapeRejectsWaitingAndNewCheckedMoves() throws Exception {
        try (var manager = new GameManager()) {
            var source = scene(manager);
            var mover = rectangle(source, 64);
            var owner = mover.getEntity();

            assertFalse(checkWhileChangingOwner(source, () -> mover.tryMove(256, 0),
                    () -> owner.setShape(null)));

            assertFalse(mover.canMove(256, 0));
            assertFalse(mover.tryMove(256, 0));
            assertEquals(64f, mover.getCenterPosX());
            assertFalse(mover.isRegistered());
            assertTrue(source.getBoxToShapeMap().isEmpty());
            assertTrue(source.getShapeCollisionSet().isEmpty());
        }
    }

    private static boolean checkWhileChangingOwner(AbstractEntityScene source, Callable<Boolean> move,
                                                   Runnable changeOwner) throws Exception {
        var movement = new FutureTask<>(move);
        var worker = new Thread(movement, "checked-shape-movement-test");
        worker.setDaemon(true);

        synchronized (source) {
            worker.start();
            awaitSceneMonitor(worker, source);
            changeOwner.run();
        }
        return movement.get(5, TimeUnit.SECONDS);
    }

    private static AbstractDynamicEntity movingEntity(AbstractEntityScene scene, HorizontalRectangle shape) {
        return new AbstractDynamicEntity(scene, 64, 64, 24, 24, 0, null, shape) {
            @Override
            public void update() {
            }
        };
    }

    private static AbstractEntityScene scene(GameManager manager) {
        return new AbstractEntityScene(new GameWindow(manager)) {
            @Override
            protected void initProcessors() {
            }
        };
    }

    private static HorizontalRectangle rectangle(AbstractEntityScene scene, float x) {
        var shape = rectangle(x);
        new StaticEntity(scene, x, 64, 24, 24, 0, null, shape).registerShape();
        return shape;
    }

    private static HorizontalRectangle rectangle(float x) {
        return new HorizontalRectangle(null, new Vector3f(x, 64, 0), new Vector3f(24, 24, 0));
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
        fail("Shape operation did not wait for the scene monitor");
    }
}
