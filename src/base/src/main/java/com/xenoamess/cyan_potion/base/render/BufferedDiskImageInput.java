package com.xenoamess.cyan_potion.base.render;

import javax.imageio.stream.ImageInputStreamImpl;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.StandardOpenOption;
import java.util.Objects;

/** A seekable, disk-backed view of an archive entry. The caller owns the source stream. */
final class BufferedDiskImageInput extends ImageInputStreamImpl implements ImageSourceFailure {
    private static final int BLOCK_BYTES = 64 * 1024;

    private final InputStream source;
    private final FileChannel cache;
    private final byte[] block = new byte[BLOCK_BYTES];
    private final ByteBuffer cacheBuffer = ByteBuffer.wrap(block);
    private long cachedLength;
    private long blockStart;
    private int blockLength;
    private boolean sourceExhausted;
    private boolean closed;
    private IOException readFailure;

    BufferedDiskImageInput(InputStream source, File directory) throws IOException {
        this.source = source;
        var temporary = directory == null ? Files.createTempFile("imageio-block-", ".tmp")
                : Files.createTempFile(directory.toPath(), "imageio-block-", ".tmp");
        try {
            cache = FileChannel.open(temporary, StandardOpenOption.READ, StandardOpenOption.WRITE,
                    StandardOpenOption.DELETE_ON_CLOSE);
        } catch (IOException | RuntimeException failure) {
            try {
                Files.deleteIfExists(temporary);
            } catch (IOException | RuntimeException cleanup) {
                failure.addSuppressed(cleanup);
            }
            throw failure;
        }
    }

    @Override
    public int read() throws IOException {
        checkClosed();
        bitOffset = 0;
        if (bufferedBytes() == 0) return -1;
        return block[(int) (streamPos++ - blockStart)] & 0xff;
    }

    @Override
    public int read(byte[] bytes, int offset, int length) throws IOException {
        checkClosed();
        Objects.checkFromIndexSize(offset, length, bytes.length);
        bitOffset = 0;
        if (length == 0) return 0;
        int count = Math.min(length, bufferedBytes());
        if (count == 0) return -1;
        System.arraycopy(block, (int) (streamPos - blockStart), bytes, offset, count);
        streamPos += count;
        return count;
    }

    private int bufferedBytes() throws IOException {
        if (readFailure != null) throw readFailure;
        if (sourceExhausted && streamPos >= cachedLength) return 0;
        if (streamPos < blockStart || streamPos - blockStart >= blockLength) {
            blockStart = streamPos - streamPos % BLOCK_BYTES;
            try {
                blockLength = loadBlock();
            } catch (IOException failure) {
                // The source may already have consumed bytes. Fail subsequent reads on this view.
                readFailure = failure;
                throw failure;
            }
        }
        return Math.max(0, blockLength - (int) (streamPos - blockStart));
    }

    private int loadBlock() throws IOException {
        if (blockStart < cachedLength) {
            int count = (int) Math.min(cachedLength - blockStart, BLOCK_BYTES);
            cacheBuffer.clear().limit(count);
            while (cacheBuffer.hasRemaining()) {
                if (cache.read(cacheBuffer, blockStart + cacheBuffer.position()) <= 0) {
                    throw new IOException("Could not read a cached image block");
                }
            }
            return count;
        }

        while (!sourceExhausted && cachedLength <= blockStart) {
            int count = source.readNBytes(block, 0, BLOCK_BYTES);
            cacheBuffer.clear().limit(count);
            while (cacheBuffer.hasRemaining()) {
                if (cache.write(cacheBuffer, cachedLength + cacheBuffer.position()) <= 0) {
                    throw new IOException("Could not write a cached image block");
                }
            }
            long start = cachedLength;
            cachedLength += count;
            sourceExhausted = count < BLOCK_BYTES;
            if (start == blockStart) return count;
        }
        return 0;
    }

    @Override
    public boolean isCached() { return true; }

    @Override
    public boolean isCachedFile() { return true; }

    @Override
    public IOException sourceFailure() {
        return readFailure;
    }

    @Override
    public void close() throws IOException {
        if (closed) return;
        closed = true;
        try (cache) {
            super.close();
        }
    }
}
