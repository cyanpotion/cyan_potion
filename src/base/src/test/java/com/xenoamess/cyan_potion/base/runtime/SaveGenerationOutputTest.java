package com.xenoamess.cyan_potion.base.runtime;

import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

class SaveGenerationOutputTest {
    @Test
    void preservesByteOrderAcrossBufferedFlushesAndDirectWrites() throws IOException {
        int bufferBytes = 128 * 1024;
        byte[] data = new byte[bufferBytes + 18];
        new Random(12785).nextBytes(data);
        var batches = new ArrayList<Integer>();
        var storage = new ByteArrayOutputStream() {
            @Override
            public void write(byte[] bytes, int offset, int length) {
                batches.add(length);
                super.write(bytes, offset, length);
            }
        };

        try (var output = new SaveGenerationOutput(storage)) {
            output.write(data, 0, 7);
            output.write(data[7]);
            output.write(data, 8, bufferBytes);
            output.write(data, bufferBytes + 8, 10);
            output.flush();
        }

        assertArrayEquals(data, storage.toByteArray());
        assertEquals(List.of(8, bufferBytes, 10), batches);
    }

    @Test
    void closePreservesTheFailureOfAPartialWrite() {
        var storage = new ByteArrayOutputStream();
        var writeFailure = new IOException("Injected partial write");
        var failing = new OutputStream() {
            @Override
            public void write(int value) throws IOException {
                storage.write(value);
                throw writeFailure;
            }
        };

        var result = assertThrows(IOException.class, () -> {
            try (var output = new SaveGenerationOutput(failing)) {
                output.write(new byte[]{10, 11});
                output.flush();
            }
        });

        assertSame(writeFailure, result);
        assertArrayEquals(new byte[]{10}, storage.toByteArray());
    }

    @Test
    void rejectsFurtherIoAfterAnUnderlyingFlushFails() throws IOException {
        var storage = new ByteArrayOutputStream();
        var flushes = new AtomicInteger();
        var flushFailure = new IOException("Injected flush failure");
        var failing = new OutputStream() {
            @Override
            public void write(int value) {
                storage.write(value);
            }

            @Override
            public void flush() throws IOException {
                flushes.incrementAndGet();
                throw flushFailure;
            }
        };

        try (var output = new SaveGenerationOutput(failing)) {
            output.write(10);
            assertSame(flushFailure, assertThrows(IOException.class, output::flush));
            assertThrows(IOException.class, () -> output.write(11));
            assertThrows(IOException.class, output::flush);
        }

        assertArrayEquals(new byte[]{10}, storage.toByteArray());
        assertEquals(1, flushes.get());
    }

    @Test
    void failedNestedWriteReleasesItsBufferAndLeavesTheOuterWriteIntact() throws IOException {
        var outerBytes = new ByteArrayOutputStream();
        var subsequentBytes = new ByteArrayOutputStream();
        var writeFailure = new IOException("Injected generation write failure");
        var failing = new OutputStream() {
            @Override
            public void write(int value) throws IOException {
                throw writeFailure;
            }
        };

        try (var outer = new SaveGenerationOutput(outerBytes)) {
            outer.write(10);
            var nested = new SaveGenerationOutput(failing);
            nested.write(90);
            assertSame(writeFailure, assertThrows(IOException.class, nested::close));
            nested.close();

            try (var subsequent = new SaveGenerationOutput(subsequentBytes)) {
                subsequent.write(25);
            }
            outer.write(11);
        }

        assertArrayEquals(new byte[]{10, 11}, outerBytes.toByteArray());
        assertArrayEquals(new byte[]{25}, subsequentBytes.toByteArray());
    }
}
