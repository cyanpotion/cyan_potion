package com.xenoamess.cyan_potion.base.memory;

import com.xenoamess.cyan_potion.base.GameManager;
import com.xenoamess.cyan_potion.base.visual.Font;
import org.junit.jupiter.api.Test;

import java.lang.management.ManagementFactory;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.FutureTask;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BooleanSupplier;

import static org.junit.jupiter.api.Assertions.assertAll;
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
    void closingOrSynchronouslyLoadingAResourceRemovesItsQueuedPreload() throws Exception {
        try (var game = new GameManager()) {
            var workers = (ScheduledThreadPoolExecutor) game.getScheduledExecutorService();
            workers.setCorePoolSize(1);
            var started = new CountDownLatch(1);
            var release = new CountDownLatch(1);
            var occupied = workers.submit(() -> {
                started.countDown();
                return release.await(10, TimeUnit.SECONDS);
            });
            var closed = new TestResource(game, 32, () -> true);
            var loaded = new TestResource(game, 64, () -> true);
            var manager = game.getResourceManager();
            var closedKey = ResourceInfo.of(TestResource.class, "test", "transient-close");
            var loadedKey = ResourceInfo.of(TestResource.class, "test", "transient-load");
            manager.putResource(closedKey, closed);
            manager.putResource(loadedKey, loaded);
            try {
                assertTrue(started.await(5, TimeUnit.SECONDS));
                assertTrue(closed.startLoad());
                assertTrue(loaded.startLoad());
                assertEquals(2, workers.getQueue().size());
                assertFalse(manager.unregisterIfUnused(closedKey, closed));

                closed.close();
                assertTrue(manager.unregisterIfUnused(closedKey, closed));
                int queuedAfterClose = workers.getQueue().size();
                assertTrue(loaded.load());
                assertFalse(manager.unregisterIfUnused(loadedKey, loaded));
                int queuedAfterLoad = workers.getQueue().size();
                release.countDown();
                assertTrue(occupied.get(5, TimeUnit.SECONDS));
                workers.submit(() -> { }).get(5, TimeUnit.SECONDS);

                assertAll(
                        () -> assertEquals(1, queuedAfterClose),
                        () -> assertEquals(0, queuedAfterLoad),
                        () -> assertEquals(0, closed.loadCount.get()),
                        () -> assertEquals(1, loaded.loadCount.get()),
                        () -> assertEquals(64, game.getResourceManager().getTotalMemorySize()));
            } finally {
                release.countDown();
            }
        }
    }

    @Test
    void retiringARegistrationDoesNotRemoveAnotherInstanceOrManager() {
        try (var game = new GameManager(); var other = new GameManager()) {
            var manager = game.getResourceManager();
            var key = ResourceInfo.of(TestResource.class, "test", "transient");
            var old = new TestResource(game, 32, () -> true);
            var replacement = new TestResource(game, 64, () -> true);
            var foreign = new TestResource(other, 32, () -> true);
            manager.putResource(key, old);
            manager.putResource(key, replacement);

            assertFalse(manager.unregisterIfUnused(key, old));
            assertThrows(IllegalArgumentException.class, () -> manager.unregisterIfUnused(key, foreign));
            assertSame(replacement, manager.getResource(key));
            assertTrue(manager.unregisterIfUnused(key, replacement));
            assertFalse(manager.unregisterIfUnused(key, replacement));
            assertEquals(new ResourceManager.Usage(0, 0, 0), manager.usage());
        }
    }

    @Test
    void closesQueuedFontPreloadsEvenWhenTheirCacheEntryWasReplaced() throws Exception {
        try (var game = new GameManager()) {
            Font.PUT_FONT_LOADER_TTF_FILE.apply(game);
            var manager = game.getResourceManager();
            var workers = (ScheduledThreadPoolExecutor) game.getScheduledExecutorService();
            workers.setCorePoolSize(1);
            var started = new CountDownLatch(1);
            var release = new CountDownLatch(1);
            var occupied = workers.submit(() -> {
                started.countDown();
                return release.await(10, TimeUnit.SECONDS);
            });
            try {
                assertTrue(started.await(5, TimeUnit.SECONDS));
                var descriptor = ResourceInfo.of(Font.class, Font.STRING_TTF_FILE, sourceHanSansUri());
                Font original = manager.fetchResource(descriptor);
                assertTrue(original.startLoad());
                Font replacement = new Font(manager, descriptor);
                manager.putResource(descriptor, replacement);
                assertTrue(replacement.startLoad());
                assertEquals(2, workers.getQueue().size());

                manager.close();
                int queuedAfterClose = workers.getQueue().size();
                release.countDown();
                assertTrue(occupied.get(5, TimeUnit.SECONDS));
                workers.submit(() -> { }).get(10, TimeUnit.SECONDS);

                assertAll(
                        () -> assertEquals(0, queuedAfterClose),
                        () -> assertFalse(original.isInMemory()),
                        () -> assertFalse(replacement.isInMemory()),
                        () -> assertEquals(0, original.getMemorySize()),
                        () -> assertEquals(0, manager.getTotalMemorySize()),
                        () -> assertSame(replacement, manager.fetchResource(descriptor)));
            } finally {
                release.countDown();
            }
        }
    }

    @Test
    void closingWaitsForAnUncachedPreloadThatHasStarted() throws Exception {
        try (var game = new GameManager()) {
            var manager = game.getResourceManager();
            var started = new CountDownLatch(1);
            var release = new CountDownLatch(1);
            var closing = new CountDownLatch(1);
            var resource = new TestResource(game, 32, () -> {
                started.countDown();
                try {
                    return release.await(10, TimeUnit.SECONDS);
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    return false;
                }
            });
            assertTrue(resource.startLoad());
            assertTrue(started.await(5, TimeUnit.SECONDS));
            var close = CompletableFuture.runAsync(() -> {
                closing.countDown();
                manager.close();
            });
            try {
                assertTrue(closing.await(5, TimeUnit.SECONDS));
                assertThrows(TimeoutException.class, () -> close.get(100, TimeUnit.MILLISECONDS));
            } finally {
                release.countDown();
                close.get(5, TimeUnit.SECONDS);
            }
            assertEquals(1, resource.loadCount.get());
            assertEquals(1, resource.closeCount.get());
            assertFalse(resource.isInMemory());
            assertEquals(0, manager.getTotalMemorySize());
        }
    }

    @Test
    void completedOrRejectedPreloadFailuresAreRemovedFromTheCloseSnapshot() throws Exception {
        try (var game = new GameManager()) {
            var manager = game.getResourceManager();
            var workers = (ScheduledThreadPoolExecutor) game.getScheduledExecutorService();
            workers.setCorePoolSize(1);
            var failed = new TestResource(game, 32, () -> false);
            assertTrue(failed.startLoad());
            workers.submit(() -> { }).get(5, TimeUnit.SECONDS);
            assertEquals(1, failed.loadCount.get());
            workers.shutdown();
            var rejected = new TestResource(game, 32, () -> true);
            assertThrows(RejectedExecutionException.class, rejected::startLoad);

            manager.close();
            assertEquals(0, failed.closeCount.get());
            assertEquals(0, rejected.closeCount.get());
            assertEquals(0, manager.getTotalMemorySize());
        }
    }

    @Test
    void standaloneManagerAccountsForAndClosesARealFont() {
        var descriptor = ResourceInfo.of(Font.class, Font.STRING_TTF_FILE, sourceHanSansUri());
        try (var manager = new ResourceManager(null)) {
            Font font = manager.fetchResource(descriptor);
            try {
                assertTrue(font.loadBitmap(descriptor.getFileObject()));
                assertTrue(font.isInMemory());
                assertEquals(List.of(font), manager.getInMemoryResources());
                long size = manager.getTotalMemorySize();
                assertTrue(size > 0);
                assertEquals(new ResourceManager.Usage(size, 1, 1), manager.usage());
                assertEquals(font.getMemorySize(), size);
                assertTrue(font.measureText("H", 0).width() > 0);

                font.setLastUsedFrameIndex(42);
                assertTrue(font.load());
                assertEquals(0L, font.getLastUsedFrameIndex());
                manager.suggestGc();
                manager.forceGc();
                assertTrue(font.isInMemory());
                assertEquals(size, manager.getTotalMemorySize());

                manager.close();
                assertFalse(font.isInMemory());
                assertEquals(0L, font.getMemorySize());
                assertEquals(0L, manager.getTotalMemorySize());
                assertTrue(manager.getInMemoryResources().isEmpty());
                assertEquals(new ResourceManager.Usage(0, 0, 1), manager.usage());
            } finally {
                if (!font.isInMemory() && font.getMemorySize() != 0) {
                    font.forceClose();
                }
            }
        }
    }

    @Test
    void closingAnotherResourceManagerLeavesTheOwnersFontResident() {
        var descriptor = ResourceInfo.of(Font.class, Font.STRING_TTF_FILE, sourceHanSansUri());
        try (var owner = new ResourceManager(null); var other = new ResourceManager(null)) {
            Font font = owner.fetchResource(descriptor);
            assertTrue(font.loadBitmap(descriptor.getFileObject()));
            long originalSize = owner.getTotalMemorySize();

            assertAll(
                    () -> assertThrows(IllegalArgumentException.class, () -> other.putResource(descriptor, font)),
                    () -> assertFalse(other.ifExistResource(descriptor)),
                    other::close,
                    () -> assertTrue(font.isInMemory()),
                    () -> assertEquals(originalSize, owner.getTotalMemorySize()));
        }
    }

    @Test
    void anotherResourceManagerCannotChangeForeignResidency() {
        var descriptor = ResourceInfo.of(Font.class, Font.STRING_TTF_FILE, sourceHanSansUri());
        try (var owner = new ResourceManager(null); var other = new ResourceManager(null)) {
            Font font = owner.fetchResource(descriptor);
            assertTrue(font.loadBitmap(descriptor.getFileObject()));
            long originalSize = owner.getTotalMemorySize();

            try {
                assertAll(
                        () -> assertThrows(IllegalArgumentException.class, () -> other.load(font)),
                        () -> assertEquals(0L, other.getTotalMemorySize()),
                        () -> assertThrows(IllegalArgumentException.class, () -> other.close(font)),
                        () -> assertTrue(font.isInMemory()),
                        () -> assertEquals(originalSize, owner.getTotalMemorySize()),
                        () -> assertEquals(List.of(font), owner.getInMemoryResources()));
            } finally {
                // Recover the owner's resident state if the foreign close marked it unloaded.
                if (!font.isInMemory()) {
                    owner.load(font);
                }
            }
        }
    }

    @Test
    void standalonePreloadFinishesBeforeReturning() {
        var descriptor = ResourceInfo.of(Font.class, Font.STRING_TTF_FILE, sourceHanSansUri());
        try (var manager = new ResourceManager(null)) {
            manager.putResourceLoader(Font.class, Font.STRING_TTF_FILE,
                    font -> font.loadBitmap(descriptor.getFileObject()));
            Font font = manager.fetchResource(descriptor);

            assertTrue(font.startLoad());
            assertTrue(font.isInMemory());
            assertTrue(font.measureText("H", 0).width() > 0);
            assertEquals(font.getMemorySize(), manager.getTotalMemorySize());
            assertTrue(manager.getTotalMemorySize() > 0);
            assertFalse(font.startLoad());

            manager.close();
            assertFalse(font.isInMemory());
            assertEquals(0L, manager.getTotalMemorySize());
        }
    }

    @Test
    void preloadsAndReloadsRegisteredFontSubclassThroughDeclaredLoader() throws Exception {
        try (var game = new GameManager()) {
            Font.PUT_FONT_LOADER_TTF_FILE.apply(game);
            var manager = game.getResourceManager();
            var descriptor = ResourceInfo.of(Font.class, Font.STRING_TTF_FILE, sourceHanSansUri());
            var variant = new Font(manager, descriptor) { };
            manager.putResource(descriptor, variant);

            Font cached = manager.fetchResource(descriptor);
            assertSame(variant, cached);
            var workers = (ScheduledThreadPoolExecutor) game.getScheduledExecutorService();
            workers.setCorePoolSize(1);
            assertTrue(cached.startLoad());
            workers.submit(() -> { }).get(10, TimeUnit.SECONDS);

            assertTrue(cached.isInMemory());
            assertTrue(cached.measureText("H", 0).width() > 0);
            long size = manager.getTotalMemorySize();
            assertTrue(size > 0);
            assertEquals(cached.getMemorySize(), size);
            cached.close();
            assertEquals(0L, manager.getTotalMemorySize());
            assertTrue(cached.load());
            assertEquals(size, manager.getTotalMemorySize());
        }
    }

    @Test
    void prefersSubclassLoaderEvenWhenItDeclinesToLoad() {
        try (var game = new GameManager()) {
            var manager = game.getResourceManager();
            String type = "test-subclass-loader";
            var descriptor = ResourceInfo.of(Font.class, type, "unused.ttf");
            var variant = new Font(manager, descriptor) { };
            manager.putResource(descriptor, variant);

            var subclassCalls = new AtomicInteger();
            manager.putResourceLoader(Font.class, type, font -> {
                throw new AssertionError("Subclass loader should take precedence");
            });
            manager.putResourceLoader(variant.getClass(), type, font -> {
                assertSame(variant, font);
                subclassCalls.incrementAndGet();
                return false;
            });

            assertFalse(manager.fetchResource(descriptor).load());
            assertEquals(1, subclassCalls.get());
            assertFalse(variant.isInMemory());
            assertEquals(0L, manager.getTotalMemorySize());
        }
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

    @Test
    void evictionSkipsTheLockedRecentResourceAndRechecksThePressureThreshold() throws Exception {
        try (var game = new GameManager()) {
            var manager = game.getResourceManager();
            long gibibyte = 1024L * 1024 * 1024;
            var oldest = new TestResource(game, 3 * gibibyte, () -> true);
            var warm = new TestResource(game, 3 * gibibyte, () -> true);
            var recent = new TestResource(game, 4 * gibibyte, () -> true);
            assertTrue(oldest.load());
            game.setNowFrameIndex(2950);
            assertTrue(warm.load());
            game.setNowFrameIndex(2951);
            assertTrue(recent.load());
            game.setNowFrameIndex(3000);

            var startEviction = new CompletableFuture<Void>();
            var eviction = startEviction.thenRunAsync(manager::forceGc);
            try {
                synchronized (recent) {
                    startEviction.complete(null);
                    eviction.get(5, TimeUnit.SECONDS);
                }
            } finally {
                eviction.get(5, TimeUnit.SECONDS);
            }
            assertFalse(oldest.isInMemory());
            assertTrue(warm.isInMemory());
            assertTrue(recent.isInMemory());
            assertEquals(7 * gibibyte, manager.getTotalMemorySize());

            var pressure = new TestResource(game, 2 * gibibyte, () -> true);
            assertTrue(pressure.load());
            manager.forceGc();
            assertFalse(warm.isInMemory());
            assertTrue(recent.isInMemory());
            assertEquals(6 * gibibyte, manager.getTotalMemorySize());
        }
    }

    @Test
    void evictionKeepsAnOldResourceIfPressureEndsWhileWaitingForItsLock() throws Exception {
        try (var game = new GameManager()) {
            var manager = game.getResourceManager();
            long gibibyte = 1024L * 1024 * 1024;
            var candidate = new TestResource(game, gibibyte, () -> true);
            var pressure = new TestResource(game, 8 * gibibyte, () -> true);
            assertTrue(candidate.load());
            game.setNowFrameIndex(3000);
            assertTrue(pressure.load());

            var eviction = new FutureTask<Void>(manager::forceGc, null);
            var thread = new Thread(eviction, "resource-eviction-test");
            thread.setDaemon(true);
            synchronized (candidate) {
                thread.start();
                var threads = ManagementFactory.getThreadMXBean();
                long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
                var blocked = threads.getThreadInfo(thread.getId());
                while (blocked != null && blocked.getLockOwnerId() != Thread.currentThread().getId()
                        && System.nanoTime() < deadline) {
                    Thread.sleep(1);
                    blocked = threads.getThreadInfo(thread.getId());
                }
                assertTrue(blocked != null && blocked.getThreadState() == Thread.State.BLOCKED
                        && blocked.getLockInfo().getIdentityHashCode() == System.identityHashCode(candidate));
                pressure.close();
                assertEquals(gibibyte, manager.getTotalMemorySize());
            }
            eviction.get(5, TimeUnit.SECONDS);

            assertTrue(candidate.isInMemory());
            assertEquals(gibibyte, manager.getTotalMemorySize());
        }
    }

    @Test
    void evictionKeepsACandidateUsedAfterTheTimestampSnapshot() {
        try (var game = new GameManager()) {
            var manager = game.getResourceManager();
            long gibibyte = 1024L * 1024 * 1024;
            var oldest = new TestResource(game, 3 * gibibyte, () -> true);
            var touchedDuringEviction = new TestResource(game, 4 * gibibyte, () -> true);
            var recent = new TestResource(game, 6 * gibibyte, () -> true);
            oldest.onRelease = () -> assertTrue(touchedDuringEviction.load());
            assertTrue(oldest.load());
            game.setNowFrameIndex(50);
            assertTrue(touchedDuringEviction.load());
            game.setNowFrameIndex(100);
            assertTrue(recent.load());

            manager.forceGc();

            assertFalse(oldest.isInMemory());
            assertTrue(touchedDuringEviction.isInMemory());
            assertEquals(100L, touchedDuringEviction.getLastUsedFrameIndex());
            assertEquals(10 * gibibyte, manager.getTotalMemorySize());
        }
    }

    @Test
    void attemptsEveryResourceOnceAndRetainsFailedResidencyForRetry() {
        var game = new GameManager();
        var manager = game.getResourceManager();
        var cached = new TestResource(game, 32, () -> true);
        var detached = new TestResource(game, 32, () -> true);
        var healthy = new TestResource(game, 32, () -> true);
        var primary = new IllegalStateException("cached release failed");
        var secondary = new AssertionError("detached release failed");
        cached.onRelease = () -> { throw primary; };
        detached.onRelease = () -> { throw secondary; };
        healthy.onRelease = () -> assertFalse(Thread.holdsLock(manager));
        manager.putResource(ResourceInfo.of(TestResource.class, "test", "cached"), cached);
        manager.putResource(ResourceInfo.of(TestResource.class, "test", "alias"), cached);
        assertTrue(cached.load());
        assertTrue(detached.load());
        assertTrue(healthy.load());
        assertEquals(cached, healthy);

        assertSame(primary, assertThrows(IllegalStateException.class, manager::close));
        assertEquals(List.of(secondary), List.of(primary.getSuppressed()));
        assertEquals(1, cached.closeCount.get());
        assertEquals(1, detached.closeCount.get());
        assertEquals(1, healthy.closeCount.get());
        assertTrue(cached.isInMemory());
        assertTrue(detached.isInMemory());
        assertFalse(healthy.isInMemory());
        assertEquals(64L, manager.getTotalMemorySize());
        assertEquals(2, manager.getInMemoryResources().size());

        cached.onRelease = () -> { };
        detached.onRelease = () -> { };
        manager.close();
        assertEquals(2, cached.closeCount.get());
        assertEquals(2, detached.closeCount.get());
        assertEquals(1, healthy.closeCount.get());
        assertEquals(0L, manager.getTotalMemorySize());
        assertTrue(manager.getInMemoryResources().isEmpty());
    }

    @Test
    void closesUnloadedCacheAliasesAsOneInstance() {
        var game = new GameManager();
        var manager = game.getResourceManager();
        var unopened = new TestResource(game, 16, () -> true);
        manager.putResource(ResourceInfo.of(TestResource.class, "test", "first"), unopened);
        manager.putResource(ResourceInfo.of(TestResource.class, "test", "second"), unopened);

        manager.close();

        assertEquals(1, unopened.closeCount.get());
        assertEquals(0, unopened.loadCount.get());
        assertEquals(0L, manager.getTotalMemorySize());
    }

    @Test
    void aCachedHandleCanLoadAgainAfterConcurrentCloseAndReplacement() throws Exception {
        // The lookup must run while closing is blocked, even on a two-core CI runner.
        var operations = Executors.newFixedThreadPool(2);
        try (var game = new GameManager()) {
            var manager = game.getResourceManager();
            var descriptor = ResourceInfo.of(TestResource.class, "test", "replace-during-close");
            var original = new TestResource(game, 32, () -> true);
            var replacement = new TestResource(game, 64, () -> true);
            manager.putResource(descriptor, original);
            assertTrue(original.load());
            var closing = new CountDownLatch(1);
            var release = new CountDownLatch(1);
            original.onRelease = () -> {
                closing.countDown();
                try {
                    assertTrue(release.await(10, TimeUnit.SECONDS));
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    throw new AssertionError(interrupted);
                }
            };
            var close = CompletableFuture.runAsync(manager::close, operations);
            try {
                assertTrue(closing.await(5, TimeUnit.SECONDS));
                var hit = CompletableFuture.supplyAsync(() -> manager.fetchResource(descriptor), operations);
                TestResource fetched = hit.get(5, TimeUnit.SECONDS);
                assertSame(original, fetched);

                manager.putResource(descriptor, replacement);
                assertSame(replacement, manager.fetchResource(descriptor));
                release.countDown();
                close.get(5, TimeUnit.SECONDS);
                assertFalse(fetched.isInMemory());
                assertEquals(0, manager.getTotalMemorySize());

                assertTrue(fetched.load());
                assertTrue(manager.fetchResource(descriptor).load());
                assertEquals(96, manager.getTotalMemorySize());
                assertSame(replacement, manager.fetchResource(descriptor));
                manager.close();
                assertFalse(fetched.isInMemory());
                assertFalse(replacement.isInMemory());
                assertEquals(0, manager.getTotalMemorySize());
            } finally {
                release.countDown();
                close.get(5, TimeUnit.SECONDS);
            }
        } finally {
            operations.shutdownNow();
        }
    }

    @Test
    void reportsUnexpectedFailuresDuringEviction() {
        var game = new GameManager();
        var resource = new TestResource(game, 4L * 1024 * 1024 * 1024, () -> true);
        var manager = game.getResourceManager();
        var failure = new IllegalStateException("unexpected release failure");
        resource.onRelease = () -> { throw failure; };
        assertTrue(resource.load());
        game.setNowFrameIndex(4_000);

        try {
            assertSame(failure, assertThrows(IllegalStateException.class, manager::forceGc));
            assertTrue(resource.isInMemory());
        } finally {
            resource.onRelease = () -> { };
            resource.close();
        }
    }

    private static String sourceHanSansUri() {
        Path asset = Path.of("resources/www/fonts/SourceHanSans-Normal.ttc");
        if (!Files.isRegularFile(asset)) {
            asset = Path.of("../..").resolve(asset).normalize();
        }
        assertTrue(Files.isRegularFile(asset), asset.toString());
        return asset.toUri().toString();
    }

    private static final class TestResource extends NormalResource {
        private final long size;
        private final BooleanSupplier loader;
        private final AtomicInteger loadCount = new AtomicInteger();
        private final AtomicInteger closeCount = new AtomicInteger();
        private Runnable onRelease = () -> { };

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
        public synchronized void close() {
            closeCount.incrementAndGet();
            super.close();
        }

        @Override
        protected void forceClose() {
            onRelease.run();
            setMemorySize(0);
        }
    }
}
