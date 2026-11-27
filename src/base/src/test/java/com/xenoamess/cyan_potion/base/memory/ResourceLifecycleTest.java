package com.xenoamess.cyan_potion.base.memory;

import com.xenoamess.cyan_potion.base.GameManager;
import org.junit.jupiter.api.Test;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BooleanSupplier;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ResourceLifecycleTest {
    @Test
    void firstUseWaitsForTheRunningPreload() throws Exception {
        GameManager game = new GameManager();
        CountDownLatch started = new CountDownLatch(1);
        CountDownLatch finish = new CountDownLatch(1);
        TestResource resource = new TestResource(game, 64, () -> {
            started.countDown();
            try {
                return finish.await(5, TimeUnit.SECONDS);
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                return false;
            }
        });
        try {
            assertTrue(resource.startLoad());
            assertTrue(started.await(5, TimeUnit.SECONDS));
            var load = CompletableFuture.supplyAsync(resource::load);
            assertThrows(TimeoutException.class, () -> load.get(100, TimeUnit.MILLISECONDS));
            finish.countDown();
            assertTrue(load.get(5, TimeUnit.SECONDS));
            assertEquals(1, resource.loadCount.get());
            assertEquals(64, game.getResourceManager().getTotalMemorySize());
        } finally {
            finish.countDown();
            resource.close();
            game.getScheduledExecutorService().shutdownNow();
        }
        assertEquals(0, game.getResourceManager().getTotalMemorySize());
    }

    @Test
    void synchronousLoadUsesTheCallerAndCanRetryAfterFailure() {
        GameManager game = new GameManager();
        Thread caller = Thread.currentThread();
        AtomicInteger attempts = new AtomicInteger();
        TestResource resource = new TestResource(game, 32, () -> {
            assertSame(caller, Thread.currentThread());
            return attempts.incrementAndGet() == 2;
        });
        assertFalse(resource.load());
        assertTrue(resource.load());
        assertEquals(32, game.getResourceManager().getTotalMemorySize());
        resource.setMemorySize(48);
        game.getResourceManager().load(resource);
        assertEquals(48, game.getResourceManager().getTotalMemorySize());
        resource.close();
        assertEquals(0, game.getResourceManager().getTotalMemorySize());
        assertTrue(game.getResourceManager().getInMemoryResources().isEmpty());
    }

    @Test
    void evictsOnlyTheColdResourceAndTracksInstancesSeparately() {
        GameManager game = new GameManager();
        long size = 4L * 1024 * 1024 * 1024;
        TestResource cold = new TestResource(game, size, () -> true);
        TestResource hot = new TestResource(game, size, () -> true);
        assertTrue(cold.load());
        assertTrue(hot.load());
        assertEquals(size * 2, game.getResourceManager().getTotalMemorySize());
        game.setNowFrameIndex(4000);
        assertTrue(hot.load());
        game.getResourceManager().forceGc();
        assertFalse(cold.isInMemory());
        assertTrue(hot.isInMemory());
        assertEquals(size, game.getResourceManager().getTotalMemorySize());
        hot.close();
    }

    private static final class TestResource extends NormalResource {
        private final long size;
        private final BooleanSupplier loader;
        private final AtomicInteger loadCount = new AtomicInteger();

        TestResource(GameManager game, long size, BooleanSupplier loader) {
            super(game.getResourceManager(), ResourceInfo.of(TestResource.class, "test", "unused"));
            this.size = size;
            this.loader = loader;
        }

        @Override
        protected boolean forceLoad() {
            loadCount.incrementAndGet();
            setMemorySize(size);
            return loader.getAsBoolean();
        }

        @Override
        protected void forceClose() {
            setMemorySize(0);
        }
    }
}
