package com.xenoamess.cyan_potion.mcp;

import com.fasterxml.jackson.core.Base64Variants;
import com.fasterxml.jackson.core.JsonGenerator;
import com.fasterxml.jackson.core.JsonToken;
import com.fasterxml.jackson.databind.JsonSerializable;
import com.fasterxml.jackson.databind.SerializerProvider;
import com.fasterxml.jackson.databind.jsontype.TypeSerializer;

import java.io.IOException;
import java.io.InputStream;
import java.io.Reader;
import java.net.http.HttpResponse;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.Iterator;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.Flow;

/** A complete PNG held in detached buffers. */
final class PngBuffers extends JsonSerializable.Base {
    private final List<ByteBuffer> buffers;
    private final int length;

    private PngBuffers(List<ByteBuffer> buffers, int length) {
        this.buffers = buffers;
        this.length = length;
    }

    static PngBuffers wrap(byte[] png) {
        return new PngBuffers(List.of(ByteBuffer.wrap(png).asReadOnlyBuffer()), png.length);
    }

    static HttpResponse.BodySubscriber<PngBuffers> subscriber() {
        return HttpResponse.BodySubscribers.fromSubscriber(new Collector(),
                collector -> new PngBuffers(collector.buffers, Math.toIntExact(collector.length)));
    }

    boolean hasPngBoundaries() throws IOException {
        return AutomationBridge.hasPngBoundaries(new BufferInput(buffers.iterator()), length);
    }

    @Override
    public void serialize(JsonGenerator generator, SerializerProvider provider) throws IOException {
        var variant = provider.getConfig().getBase64Variant();
        var input = new BufferInput(buffers.iterator());
        if (length >= Base64Reader.RAW_SIZE && variant == Base64Variants.getDefaultVariant()) {
            generator.writeString(new Base64Reader(input), -1);
        } else {
            generator.writeBinary(variant, input, length);
        }
    }

    @Override
    public void serializeWithType(JsonGenerator generator, SerializerProvider provider, TypeSerializer types)
            throws IOException {
        var id = types.writeTypePrefix(generator, types.typeId(this, JsonToken.VALUE_STRING));
        serialize(generator, provider);
        types.writeTypeSuffix(generator, id);
    }

    private static final class Collector implements Flow.Subscriber<List<ByteBuffer>> {
        private final List<ByteBuffer> buffers = new ArrayList<>();
        private long length;

        @Override public void onSubscribe(Flow.Subscription subscription) {
            subscription.request(Long.MAX_VALUE);
        }

        @Override public void onNext(List<ByteBuffer> items) {
            // HttpClient transfers ownership of these read-only buffers to the subscriber.
            for (ByteBuffer buffer : items) {
                buffers.add(buffer);
                length += buffer.remaining();
            }
        }

        @Override public void onError(Throwable failure) {
            buffers.clear();
        }

        @Override public void onComplete() { }
    }

    private static final class Base64Reader extends Reader {
        // Encode complete triples independently so only the last chunk can add padding.
        private static final int RAW_SIZE = 12 * 1024;
        private final InputStream input;
        private final byte[] raw = new byte[RAW_SIZE];
        private final byte[] encoded = new byte[RAW_SIZE / 3 * 4];
        private int offset;
        private int length;

        Base64Reader(InputStream input) {
            this.input = input;
        }

        @Override public int read(char[] target, int start, int size) throws IOException {
            Objects.checkFromIndexSize(start, size, target.length);
            if (size == 0) return 0;
            int copied = 0;
            while (copied < size) {
                if (offset == length) {
                    int count = input.readNBytes(raw, 0, raw.length);
                    if (count == 0) break;
                    byte[] complete = count == raw.length ? raw : Arrays.copyOf(raw, count);
                    length = Base64.getEncoder().encode(complete, encoded);
                    offset = 0;
                }
                int chunk = Math.min(size - copied, length - offset);
                for (int i = 0; i < chunk; i++) {
                    target[start + copied + i] = (char) encoded[offset + i];
                }
                offset += chunk;
                copied += chunk;
            }
            return copied == 0 ? -1 : copied;
        }

        @Override public void close() throws IOException {
            input.close();
        }
    }
    private static final class BufferInput extends InputStream {
        private final Iterator<ByteBuffer> buffers;
        private ByteBuffer current;
        private int position;

        BufferInput(Iterator<ByteBuffer> buffers) {
            this.buffers = buffers;
        }

        private boolean advance() {
            while (current == null || position == current.limit()) {
                if (!buffers.hasNext()) return false;
                current = buffers.next();
                position = current.position();
            }
            return true;
        }

        @Override public int read() {
            return advance() ? Byte.toUnsignedInt(current.get(position++)) : -1;
        }

        @Override public int read(byte[] bytes, int offset, int count) {
            Objects.checkFromIndexSize(offset, count, bytes.length);
            if (count == 0) return 0;
            int copied = 0;
            while (copied < count && advance()) {
                int chunk = Math.min(count - copied, current.limit() - position);
                current.get(position, bytes, offset + copied, chunk);
                position += chunk;
                copied += chunk;
            }
            return copied == 0 ? -1 : copied;
        }

        @Override public long skip(long count) {
            long skipped = 0;
            while (skipped < count && advance()) {
                int step = (int) Math.min(count - skipped, current.limit() - position);
                position += step;
                skipped += step;
            }
            return skipped;
        }
    }
}
