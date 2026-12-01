package com.xenoamess.cyan_potion.base.io;

import com.xenoamess.cyan_potion.base.GamePerformanceProbe;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

/** Publishes a completed local file through a same-directory atomic move. */
public final class AtomicFile {
    private AtomicFile() {
    }

    @FunctionalInterface
    public interface Writer {
        void write(OutputStream output) throws IOException;
    }

    /**
     * Replaces the destination after all content has been written and closed.
     *
     * @param destination file to replace
     * @param writer producer of the new content
     * @throws IOException when writing or publishing the replacement fails
     */
    public static void replace(Path destination, Writer writer) throws IOException {
        Path target = destination.toAbsolutePath();
        Path directory = target.getParent();
        long prepareStarted = GamePerformanceProbe.beginWork();
        Path temporary;
        try {
            Files.createDirectories(directory);
            temporary = Files.createTempFile(directory, ".cyan-potion-", ".tmp");
        } finally {
            GamePerformanceProbe.endWork(GamePerformanceProbe.Work.ATOMIC_FILE_PREPARE, prepareStarted);
        }
        try {
            long writeStarted = GamePerformanceProbe.beginWork();
            try (OutputStream output = Files.newOutputStream(temporary)) {
                writer.write(output);
            } finally {
                GamePerformanceProbe.endWork(GamePerformanceProbe.Work.ATOMIC_FILE_WRITE, writeStarted);
            }
            long moveStarted = GamePerformanceProbe.beginWork();
            try {
                Files.move(temporary, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } finally {
                GamePerformanceProbe.endWork(GamePerformanceProbe.Work.ATOMIC_FILE_MOVE, moveStarted);
            }
        } catch (IOException | RuntimeException | Error failure) {
            try {
                Files.deleteIfExists(temporary);
            } catch (IOException cleanupFailure) {
                failure.addSuppressed(cleanupFailure);
            }
            throw failure;
        }
    }
}
