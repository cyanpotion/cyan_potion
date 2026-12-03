package com.xenoamess.cyan_potion.mcp;

import com.fasterxml.jackson.databind.JsonNode;

import java.io.File;
import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.channels.FileLockInterruptionException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.util.Arrays;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.LockSupport;
import java.util.concurrent.locks.ReentrantLock;

/** Coordinates publication and ownership checks across bridges using the same directory. */
final class SessionDescriptor {
    private static final String LOCK_NAME = ".cyan-potion-sessions.lock";
    private static final ReentrantLock[] DIRECTORY_MONITORS = new ReentrantLock[64];
    private static final long WINDOWS_FAST_WAIT_NANOS = TimeUnit.MILLISECONDS.toNanos(64);
    private static final long WINDOWS_FAST_RETRY_NANOS = TimeUnit.MILLISECONDS.toNanos(1);
    private static final long WINDOWS_SLOW_RETRY_NANOS = TimeUnit.MILLISECONDS.toNanos(8);

    static {
        Arrays.setAll(DIRECTORY_MONITORS, ignored -> new ReentrantLock(true));
    }

    private final Path directory;
    private final Path file;
    private volatile boolean published;

    SessionDescriptor(Path configuredPath) throws IOException {
        Path absolute = validatePath(configuredPath);
        directory = Files.createDirectories(absolute.getParent()).toRealPath();
        file = directory.resolve(absolute.getFileName());
    }

    static Path validatePath(Path configuredPath) throws IOException {
        Path absolute = configuredPath.toAbsolutePath().normalize();
        Path parent = absolute.getParent();
        if (parent == null) {
            throw new IOException("Session must name a file");
        }
        if (absolute.equals(parent.resolve(LOCK_NAME))) {
            throw new IOException("Session filename is reserved for the directory lock: " + absolute);
        }
        if (Files.isDirectory(absolute, LinkOption.NOFOLLOW_LINKS)) {
            throw new IOException("Session path must name a file: " + absolute);
        }
        for (Path ancestor = parent; ancestor != null; ancestor = ancestor.getParent()) {
            if (Files.isDirectory(ancestor)) {
                break;
            }
            if (Files.exists(ancestor, LinkOption.NOFOLLOW_LINKS)) {
                throw new IOException("Session parent must be a directory: " + ancestor);
            }
        }
        return absolute;
    }

    void publish(Map<String, ?> contents) throws IOException {
        withDirectoryLock(() -> {
            Path temporary = Files.createTempFile(directory, ".cyan-potion-session-", ".tmp");
            try {
                AutomationBridge.JSON.writeValue(temporary.toFile(), contents);
                Files.move(temporary, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
                published = true;
            } catch (IOException | RuntimeException | Error failure) {
                try {
                    Files.deleteIfExists(temporary);
                } catch (IOException cleanupFailure) {
                    failure.addSuppressed(cleanupFailure);
                }
                throw failure;
            }
        });
    }

    void removeIfOwned(String token) throws IOException {
        // Startup can fail before publishing. Its cleanup has no descriptor to remove.
        if (!published) return;
        withDirectoryLock(() -> {
            if (!Files.exists(file)) {
                return;
            }
            JsonNode published = AutomationBridge.JSON.readTree(file.toFile());
            if (published != null && token.equals(published.path("token").asText())) {
                Files.deleteIfExists(file);
            }
        });
    }

    private void withDirectoryLock(FileOperation operation) throws IOException {
        // FileChannel does not wait for overlapping locks from the same JVM.
        var monitor = DIRECTORY_MONITORS[Math.floorMod(directory.hashCode(), DIRECTORY_MONITORS.length)];
        try {
            monitor.lockInterruptibly();
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            var failure = new FileLockInterruptionException();
            failure.initCause(interrupted);
            throw failure;
        }
        try (FileChannel channel = FileChannel.open(directory.resolve(LOCK_NAME),
                StandardOpenOption.CREATE, StandardOpenOption.WRITE);
             var ignored = lockDirectoryFile(channel)) {
            operation.run();
        } finally {
            monitor.unlock();
        }
    }

    private static FileLock lockDirectoryFile(FileChannel channel) throws IOException {
        if (File.separatorChar != '\\') {
            return channel.lock();
        }
        // On Windows a pending blocking file lock can also block the caller of Thread.interrupt().
        long started = System.nanoTime();
        while (!Thread.currentThread().isInterrupted()) {
            FileLock access = channel.tryLock();
            if (access != null) {
                if (!Thread.currentThread().isInterrupted()) return access;
                // The enclosing resource releases the lock with its channel.
                break;
            }
            LockSupport.parkNanos(System.nanoTime() - started < WINDOWS_FAST_WAIT_NANOS
                    ? WINDOWS_FAST_RETRY_NANOS : WINDOWS_SLOW_RETRY_NANOS);
        }
        throw new FileLockInterruptionException();
    }

    @FunctionalInterface
    private interface FileOperation {
        void run() throws IOException;
    }
}
