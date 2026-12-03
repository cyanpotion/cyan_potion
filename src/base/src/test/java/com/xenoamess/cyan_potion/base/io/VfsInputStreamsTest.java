package com.xenoamess.cyan_potion.base.io;

import org.apache.commons.vfs2.FileName;
import org.apache.commons.vfs2.FileObject;
import org.apache.commons.vfs2.FileSystem;
import org.apache.commons.vfs2.FileSystemException;
import org.apache.commons.vfs2.FileSystemOptions;
import org.apache.commons.vfs2.FileType;
import org.apache.commons.vfs2.impl.StandardFileSystemManager;
import org.apache.commons.vfs2.provider.AbstractFileName;
import org.apache.commons.vfs2.provider.LayeredFileName;
import org.apache.commons.vfs2.provider.zip.ZipFileObject;
import org.apache.commons.vfs2.provider.zip.ZipFileProvider;
import org.apache.commons.vfs2.provider.zip.ZipFileSystem;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.io.InputStream;
import java.lang.management.ManagementFactory;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.locks.LockSupport;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

class VfsInputStreamsTest {
    private static final byte[] PAYLOAD = {12, 24, 48};

    @Test
    void entryBecomesOpenBeforeTheOtherFileCanDetach(@TempDir Path directory) throws Exception {
        Path zip = directory.resolve("assets.zip");
        try (var output = new ZipOutputStream(Files.newOutputStream(zip))) {
            output.putNextEntry(new ZipEntry("reading.bin"));
            output.write(PAYLOAD);
            output.closeEntry();
            output.putNextEntry(new ZipEntry("idle.bin"));
            output.write(1);
            output.closeEntry();
        }

        var rawOpened = new CountDownLatch(1);
        var allowOpen = new CountDownLatch(1);
        var detached = new CountDownLatch(1);
        try (var vfs = new StandardFileSystemManager()) {
            vfs.init();
            vfs.addProvider("testzip", new PausingZipProvider(rawOpened, allowOpen));
            var executor = Executors.newFixedThreadPool(2);
            try (var reading = vfs.resolveFile("testzip:" + zip.toUri() + "!/reading.bin");
                 var idle = vfs.resolveFile("testzip:" + zip.toUri() + "!/idle.bin")) {
                idle.getContent(); // A file must be attached to exercise the ZIP detach.
                try {
                    var bytes = executor.submit(() -> {
                        try (var input = VfsInputStreams.open(reading)) {
                            assertTrue(detached.await(10, TimeUnit.SECONDS));
                            return input.readAllBytes();
                        }
                    });
                    assertTrue(rawOpened.await(10, TimeUnit.SECONDS));
                    var closeThread = new AtomicReference<Thread>();
                    var close = executor.submit(() -> {
                        try {
                            closeThread.set(Thread.currentThread());
                            idle.close();
                        } finally {
                            detached.countDown();
                        }
                        return null;
                    });
                    awaitDetachOrBlocked(close, closeThread, reading.getFileSystem());
                    allowOpen.countDown();
                    close.get(10, TimeUnit.SECONDS);
                    assertArrayEquals(PAYLOAD, bytes.get(10, TimeUnit.SECONDS));
                } finally {
                    allowOpen.countDown();
                    detached.countDown();
                }
            } finally {
                executor.shutdownNow();
                assertTrue(executor.awaitTermination(10, TimeUnit.SECONDS));
            }
        }
    }

    private static void awaitDetachOrBlocked(Future<?> close, AtomicReference<Thread> closeThread,
                                              FileSystem fileSystem) {
        var threads = ManagementFactory.getThreadMXBean();
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
        while (!close.isDone()) {
            var thread = closeThread.get();
            if (thread != null) {
                var info = threads.getThreadInfo(thread.getId());
                if (info != null && info.getThreadState() == Thread.State.BLOCKED
                        && info.getLockInfo() != null
                        && info.getLockInfo().getIdentityHashCode() == System.identityHashCode(fileSystem)) {
                    return;
                }
            }
            if (System.nanoTime() - deadline >= 0) fail("Detach neither finished nor waited for the archive monitor");
            LockSupport.parkNanos(TimeUnit.MILLISECONDS.toNanos(1));
        }
    }

    private static final class PausingZipProvider extends ZipFileProvider {
        private final CountDownLatch rawOpened;
        private final CountDownLatch allowOpen;

        private PausingZipProvider(CountDownLatch rawOpened, CountDownLatch allowOpen) {
            this.rawOpened = rawOpened;
            this.allowOpen = allowOpen;
        }

        @Override
        protected FileSystem doCreateFileSystem(String scheme, FileObject parent, FileSystemOptions options)
                throws FileSystemException {
            var root = new LayeredFileName(scheme, parent.getName(), FileName.ROOT_PATH, FileType.FOLDER);
            return new ZipFileSystem(root, parent, options) {
                @Override
                protected ZipFileObject createZipFileObject(AbstractFileName name, ZipEntry entry) {
                    return new ZipFileObject(name, entry, this, true) {
                        @Override
                        protected InputStream doGetInputStream(int bufferSize) throws Exception {
                            var source = super.doGetInputStream(bufferSize);
                            if (entry == null || !entry.getName().equals("reading.bin")) return source;
                            // Pause after obtaining the raw ZIP stream and before FileContent counts it as open.
                            rawOpened.countDown();
                            try {
                                if (allowOpen.await(10, TimeUnit.SECONDS)) return source;
                                throw new IOException("Timed out waiting to finish opening the ZIP entry");
                            } catch (Exception failure) {
                                try {
                                    source.close();
                                } catch (IOException cleanup) {
                                    failure.addSuppressed(cleanup);
                                }
                                throw failure;
                            }
                        }
                    };
                }
            };
        }
    }
}
