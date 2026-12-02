package com.xenoamess.cyan_potion.base.runtime;

import com.xenoamess.cyan_potion.base.GamePerformanceProbe;

import java.io.IOException;
import java.io.OutputStream;
import java.util.Arrays;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicReference;

/** Batches generation writes and keeps one spare buffer for the next save. */
final class SaveGenerationOutput extends OutputStream {
    private static final int BUFFER_BYTES = 128 * 1024;
    private static final AtomicReference<byte[]> SPARE_BUFFER = new AtomicReference<>();

    private final OutputStream output;
    private final GamePerformanceProbe probe;
    private byte[] buffer;
    private int count;

    SaveGenerationOutput(OutputStream output) {
        this.output = output;
        probe = GamePerformanceProbe.current();
        byte[] spare = SPARE_BUFFER.getAndSet(null);
        buffer = spare == null ? new byte[BUFFER_BYTES] : spare;
    }

    @Override
    public void write(int value) throws IOException {
        checkOpen();
        if (count == buffer.length) flushBuffer();
        buffer[count++] = (byte) value;
    }

    @Override
    public void write(byte[] bytes, int offset, int length) throws IOException {
        checkOpen();
        Objects.checkFromIndexSize(offset, length, bytes.length);
        if (length >= buffer.length) {
            flushBuffer();
            writeToFile(bytes, offset, length);
            return;
        }
        if (length > buffer.length - count) flushBuffer();
        System.arraycopy(bytes, offset, buffer, count, length);
        count += length;
    }

    private void flushBuffer() throws IOException {
        if (count > 0) {
            writeToFile(buffer, 0, count);
            count = 0;
        }
    }

    private void writeToFile(byte[] bytes, int offset, int length) throws IOException {
        long started = probe == null ? 0 : System.nanoTime();
        try {
            output.write(bytes, offset, length);
        } finally {
            if (probe != null) probe.recordWork(GamePerformanceProbe.Work.SAVE_STAGE_FILE_WRITE, started);
        }
    }

    @Override
    public void flush() throws IOException {
        checkOpen();
        flushBuffer();
        output.flush();
    }

    private void checkOpen() throws IOException {
        if (buffer == null) throw new IOException("Save generation stream is closed");
    }

    @Override
    public void close() throws IOException {
        if (buffer == null) return;
        try (output) {
            flush();
        } finally {
            byte[] released = buffer;
            buffer = null;
            Arrays.fill(released, (byte) 0);
            SPARE_BUFFER.compareAndSet(null, released);
        }
    }
}
