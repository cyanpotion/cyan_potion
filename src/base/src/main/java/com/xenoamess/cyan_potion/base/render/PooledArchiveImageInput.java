package com.xenoamess.cyan_potion.base.render;

import javax.imageio.stream.ImageInputStreamImpl;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Seekable memory cache for archive validation. The caller owns the entry stream.
 * At most one idle cache is retained, and concurrent readers each own their blocks.
 */
final class PooledArchiveImageInput extends ImageInputStreamImpl implements ImageSourceFailure {
    private static final int BLOCK_SIZE = 8192;
    private static final int CACHED_BLOCKS = 128;
    private static final AtomicReference<ArrayList<byte[]>> IDLE = new AtomicReference<>();

    private final ArrayList<byte[]> blocks;
    private final InputStream source;
    private long cachedLength;
    private boolean endOfInput;
    private boolean closed;
    private IOException failure;

    PooledArchiveImageInput(InputStream source) {
        this.source = source;
        var idle = IDLE.getAndSet(null);
        blocks = idle == null ? new ArrayList<>() : idle;
    }

    @Override
    public int read() throws IOException {
        checkClosed();
        bitOffset = 0;
        if (load(1) == 0) return -1;
        return blocks.get(Math.toIntExact(streamPos / BLOCK_SIZE))[(int) (streamPos++ % BLOCK_SIZE)] & 0xff;
    }

    @Override
    public int read(byte[] bytes, int offset, int length) throws IOException {
        checkClosed();
        Objects.checkFromIndexSize(offset, length, bytes.length);
        bitOffset = 0;
        if (length == 0) return 0;
        int count = load(length);
        if (count == 0) return -1;
        for (int copied = 0; copied < count; ) {
            int blockOffset = (int) (streamPos % BLOCK_SIZE);
            int blockCount = Math.min(count - copied, BLOCK_SIZE - blockOffset);
            System.arraycopy(blocks.get(Math.toIntExact(streamPos / BLOCK_SIZE)), blockOffset,
                    bytes, offset + copied, blockCount);
            streamPos += blockCount;
            copied += blockCount;
        }
        return count;
    }

    private int load(int requested) throws IOException {
        if (failure != null) throw failure;
        if (streamPos > Long.MAX_VALUE - requested) throw new IOException("Image stream position overflows");
        long target = streamPos + requested;
        try {
            while (cachedLength < target && !endOfInput) {
                int index = Math.toIntExact(cachedLength / BLOCK_SIZE);
                int offset = (int) (cachedLength % BLOCK_SIZE);
                if (index == blocks.size()) blocks.add(new byte[BLOCK_SIZE]);
                byte[] block = blocks.get(index);
                int wanted = (int) Math.min(target - cachedLength, BLOCK_SIZE - offset);
                int read = source.read(block, offset, wanted);
                if (read == 0) {
                    int value = source.read();
                    if (value < 0) read = -1;
                    else {
                        block[offset] = (byte) value;
                        read = 1;
                    }
                }
                if (read < 0) endOfInput = true;
                else cachedLength += read;
            }
        } catch (IOException error) {
            // The input may already have consumed bytes before failing.
            failure = error;
            throw error;
        }
        return (int) Math.max(0, Math.min(requested, cachedLength - streamPos));
    }

    @Override
    public boolean isCached() {
        return true;
    }

    @Override
    public boolean isCachedMemory() {
        return true;
    }

    @Override
    public IOException sourceFailure() {
        return failure;
    }

    @Override
    public void close() throws IOException {
        if (closed) return;
        closed = true;
        try {
            super.close();
        } finally {
            if (blocks.size() > CACHED_BLOCKS) {
                blocks.subList(CACHED_BLOCKS, blocks.size()).clear();
            }
            IDLE.compareAndSet(null, blocks);
        }
    }
}
