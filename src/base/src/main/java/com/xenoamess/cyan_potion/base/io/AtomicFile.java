package com.xenoamess.cyan_potion.base.io;

import com.xenoamess.cyan_potion.base.GamePerformanceProbe;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.channels.Channels;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.FileAttribute;
import java.nio.file.attribute.PosixFilePermissions;
import java.security.SecureRandom;
import java.util.Set;

/** Publishes a completed local file through a same-directory atomic move. */
public final class AtomicFile {
    private static final SecureRandom TEMP_NAMES = new SecureRandom();
    private static final Set<StandardOpenOption> CREATE_OPTIONS =
            Set.of(StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE);
    private static final FileAttribute<?>[] OWNER_ONLY = {
            PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rw-------"))
    };
    private static final FileAttribute<?>[] DEFAULT_ATTRIBUTES = {};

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
        StagedOutput staged;
        try {
            try {
                staged = openTemporary(directory);
            } catch (NoSuchFileException missingParent) {
                Files.createDirectories(directory);
                staged = openTemporary(directory);
            }
        } finally {
            GamePerformanceProbe.endWork(GamePerformanceProbe.Work.ATOMIC_FILE_PREPARE, prepareStarted);
        }
        try {
            long writeStarted = GamePerformanceProbe.beginWork();
            try (OutputStream output = staged.stream()) {
                writer.write(output);
            } finally {
                GamePerformanceProbe.endWork(GamePerformanceProbe.Work.ATOMIC_FILE_WRITE, writeStarted);
            }
            long moveStarted = GamePerformanceProbe.beginWork();
            try {
                Files.move(staged.path(), target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } finally {
                GamePerformanceProbe.endWork(GamePerformanceProbe.Work.ATOMIC_FILE_MOVE, moveStarted);
            }
        } catch (IOException | RuntimeException | Error failure) {
            try {
                Files.deleteIfExists(staged.path());
            } catch (IOException cleanupFailure) {
                failure.addSuppressed(cleanupFailure);
            }
            throw failure;
        }
    }

    /**
     * Creates and opens a temporary file in an existing directory.
     * The caller closes the returned stream and publishes or removes the file.
     *
     * @param directory the directory for the temporary file
     * @return the temporary file path and its open stream
     * @throws IOException if the file cannot be created and opened
     */
    public static StagedOutput openTemporary(Path directory) throws IOException {
        var fileSystem = directory.getFileSystem();
        // Match the default JDK temporary-file permissions on POSIX systems.
        FileAttribute<?>[] attributes = fileSystem == FileSystems.getDefault()
                && fileSystem.supportedFileAttributeViews().contains("posix") ? OWNER_ONLY : DEFAULT_ATTRIBUTES;
        while (true) {
            var temporary = directory.resolve(".cyan-potion-" + Long.toUnsignedString(TEMP_NAMES.nextLong()) + ".tmp");
            try {
                var channel = Files.newByteChannel(temporary, CREATE_OPTIONS, attributes);
                return new StagedOutput(temporary, Channels.newOutputStream(channel));
            } catch (FileAlreadyExistsException collision) {
                // A concurrent publisher already reserved this name.
            }
        }
    }

    /** The path and open stream of a newly created temporary file. */
    public record StagedOutput(Path path, OutputStream stream) {
    }
}
