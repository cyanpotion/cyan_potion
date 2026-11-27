package com.xenoamess.cyan_potion.mcp;

import com.fasterxml.jackson.databind.JsonNode;

import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.util.Arrays;
import java.util.Map;

/** Coordinates publication and ownership checks across bridges using the same directory. */
final class SessionDescriptor {
    private static final String LOCK_NAME = ".cyan-potion-sessions.lock";
    private static final Object[] DIRECTORY_MONITORS = new Object[64];

    static {
        Arrays.setAll(DIRECTORY_MONITORS, ignored -> new Object());
    }

    private final Path directory;
    private final Path file;

    SessionDescriptor(Path configuredPath) throws IOException {
        Path absolute = configuredPath.toAbsolutePath().normalize();
        if (absolute.getParent() == null) {
            throw new IOException("Session must name a file");
        }
        directory = Files.createDirectories(absolute.getParent()).toRealPath();
        file = directory.resolve(absolute.getFileName());
        if (file.equals(directory.resolve(LOCK_NAME))) {
            throw new IOException("Session filename is reserved for the directory lock: " + file);
        }
    }

    void publish(Map<String, ?> contents) throws IOException {
        withDirectoryLock(() -> {
            Path temporary = Files.createTempFile(directory, ".cyan-potion-session-", ".tmp");
            try {
                AutomationBridge.JSON.writeValue(temporary.toFile(), contents);
                Files.move(temporary, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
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
        Object monitor = DIRECTORY_MONITORS[Math.floorMod(directory.hashCode(), DIRECTORY_MONITORS.length)];
        synchronized (monitor) {
            try (FileChannel channel = FileChannel.open(directory.resolve(LOCK_NAME),
                    StandardOpenOption.CREATE, StandardOpenOption.WRITE);
                 var ignored = channel.lock()) {
                operation.run();
            }
        }
    }

    @FunctionalInterface
    private interface FileOperation {
        void run() throws IOException;
    }
}
