package com.xenoamess.cyan_potion.base.render;

import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.Arrays;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class PooledArchiveImageInputTest {
    @Test
    void leasesIndependentCachesAndDoesNotExposeAReusedTail() throws IOException {
        byte[] larger = new byte[25_013];
        new Random(71053).nextBytes(larger);
        byte[] smaller = {11, 42, -25};
        try (var second = new PooledArchiveImageInput(new ByteArrayInputStream(smaller))) {
            try (var first = new PooledArchiveImageInput(new ByteArrayInputStream(larger))) {
                first.seek(larger.length - 1);
                assertEquals(Byte.toUnsignedInt(larger[larger.length - 1]), first.readUnsignedByte());
                assertEquals(11, second.readUnsignedByte());
                first.seek(8191);
                byte[] acrossBoundary = new byte[5];
                first.readFully(acrossBoundary);
                assertArrayEquals(Arrays.copyOfRange(larger, 8191, 8196), acrossBoundary);
                first.flushBefore(8191);
                assertThrows(IndexOutOfBoundsException.class, () -> first.seek(8190));
            }

            try (var reused = new PooledArchiveImageInput(new ByteArrayInputStream(smaller))) {
                reused.seek(24000);
                assertEquals(-1, reused.read());
                reused.seek(0);
                byte[] data = new byte[10];
                assertEquals(smaller.length, reused.read(data, 0, data.length));
                assertArrayEquals(smaller, Arrays.copyOf(data, smaller.length));
                assertEquals(-1, reused.read());
            }
            assertEquals(42, second.readUnsignedByte());
        }
    }
}
