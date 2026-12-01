package com.xenoamess.cyan_potion.base.io;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class AtomicFileTest {
    @Test
    void createsMissingParentsAndReplacesTheDestination(@TempDir Path directory) throws IOException {
        Path destination = directory.resolve("missing/deep/state.json");
        AtomicFile.replace(destination, output -> output.write(new byte[]{1, 2}));
        assertArrayEquals(new byte[]{1, 2}, Files.readAllBytes(destination));

        AtomicFile.replace(destination, output -> output.write(new byte[]{3}));
        assertArrayEquals(new byte[]{3}, Files.readAllBytes(destination));
    }

    @Test
    void writerFailureKeepsTheDestinationAndRemovesStagingFile(@TempDir Path directory) throws IOException {
        Path destination = Files.write(directory.resolve("state.json"), new byte[]{1, 2});
        var writingFailure = new IOException("Injected write failure");
        assertSame(writingFailure, assertThrows(IOException.class, () -> AtomicFile.replace(destination, output -> {
            output.write(3);
            throw writingFailure;
        })));
        assertArrayEquals(new byte[]{1, 2}, Files.readAllBytes(destination));
        try (var entries = Files.list(directory)) {
            assertEquals(List.of(destination), entries.toList());
        }

        AtomicFile.replace(destination, output -> output.write(4));
        assertArrayEquals(new byte[]{4}, Files.readAllBytes(destination));
    }

    @Test
    void publishesWithOwnerOnlyPermissionsOnPosix(@TempDir Path directory) throws IOException {
        assumeTrue(directory.getFileSystem().supportedFileAttributeViews().contains("posix"));
        Path destination = directory.resolve("state.json");
        AtomicFile.replace(destination, output -> output.write(1));

        assertEquals(PosixFilePermissions.fromString("rw-------"), Files.getPosixFilePermissions(destination));
    }
}
