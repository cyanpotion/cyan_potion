package com.xenoamess.cyan_potion.base.render;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayInputStream;
import java.io.FilterInputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

class BufferedDiskImageInputTest {
    private static final int BLOCK = 64 * 1024;

    @Test
    void seeksInBothDirectionsAcrossBlocksAndPastEof(@TempDir Path directory) throws IOException {
        byte[] data = new byte[3 * BLOCK + 23];
        new Random(417278).nextBytes(data);

        try (var input = new BufferedDiskImageInput(new ByteArrayInputStream(data), directory.toFile())) {
            input.seek(2 * BLOCK + 14);
            assertEquals(Byte.toUnsignedInt(data[2 * BLOCK + 14]), input.readUnsignedByte());

            input.seek(BLOCK - 7);
            byte[] acrossBoundary = new byte[21];
            input.readFully(acrossBoundary);
            assertArrayEquals(Arrays.copyOfRange(data, BLOCK - 7, BLOCK + 14), acrossBoundary);

            input.seek(data.length + BLOCK);
            assertEquals(-1, input.read());
            input.seek(data.length - 1);
            assertEquals(Byte.toUnsignedInt(data[data.length - 1]), input.readUnsignedByte());
            assertEquals(-1, input.read());

            input.flushBefore(BLOCK);
            assertThrows(IndexOutOfBoundsException.class, () -> input.seek(BLOCK - 1));
        }
        assertCacheReleased(directory);
    }

    @Test
    void readFailureAfterAPartialBlockIsStickyAndCacheIsReleased(@TempDir Path directory) throws IOException {
        var truncated = new IOException("Archive read failed");
        try (var source = new FilterInputStream(new ByteArrayInputStream(new byte[BLOCK + 19])) {
            @Override public int read(byte[] bytes, int offset, int length) throws IOException {
                int count = super.read(bytes, offset, length);
                if (count == -1) throw truncated;
                return count;
            }
        }; var input = new BufferedDiskImageInput(source, directory.toFile())) {
            assertEquals(0, input.readUnsignedByte());
            input.seek(BLOCK);
            assertSame(truncated, assertThrows(IOException.class, input::read));
            assertEquals(BLOCK, input.getStreamPosition());
            input.seek(0);
            assertSame(truncated, assertThrows(IOException.class, input::read));
        }
        assertCacheReleased(directory);
    }

    private static void assertCacheReleased(Path directory) throws IOException {
        try (var files = Files.list(directory)) {
            assertEquals(0, files.count());
        }
    }
}
