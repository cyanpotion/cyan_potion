package com.xenoamess.cyan_potion.mcp;

import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.http.HttpResponse;
import java.nio.ByteBuffer;
import java.util.List;
import java.util.Random;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Flow;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

class PngBuffersTest {
    @Test
    void verifiesPngBoundariesAcrossSmallBuffers() throws Exception {
        var bytes = new ByteArrayOutputStream();
        assertTrue(ImageIO.write(new BufferedImage(1, 1, BufferedImage.TYPE_INT_ARGB), "png", bytes));
        byte[] png = bytes.toByteArray();
        PngBuffers body = collect(png, 5);
        assertTrue(body.hasPngBoundaries());
        assertArrayEquals(png, serializedBytes(body));
        assertTrue(body.hasPngBoundaries());

        byte[] invalid = png.clone();
        invalid[invalid.length - 1] ^= 1;
        assertFalse(collect(invalid, 5).hasPngBoundaries());
    }

    @Test
    void encodesLargePayloadsWithEachBase64Remainder() throws Exception {
        var random = new Random(25);
        for (int remainder = 0; remainder < 3; remainder++) {
            byte[] bytes = new byte[30 * 1024 + remainder];
            random.nextBytes(bytes);
            PngBuffers body = collect(bytes, 3823);
            assertArrayEquals(bytes, serializedBytes(body));
            assertArrayEquals(bytes, serializedBytes(body));
        }
    }

    @Test
    void discardsPartialBuffersOnTransportFailure() {
        var subscriber = startedSubscriber();
        subscriber.onNext(List.of(ByteBuffer.wrap(new byte[8]).asReadOnlyBuffer()));
        var failure = new IOException("Incomplete response body");
        subscriber.onError(failure);
        var rejected = assertThrows(ExecutionException.class,
                () -> subscriber.getBody().toCompletableFuture().get(5, TimeUnit.SECONDS));
        assertSame(failure, rejected.getCause());
    }

    private static PngBuffers collect(byte[] bytes, int fragment) throws Exception {
        var subscriber = startedSubscriber();
        for (int offset = 0; offset < bytes.length; offset += fragment) {
            var part = ByteBuffer.wrap(bytes, offset, Math.min(fragment, bytes.length - offset)).asReadOnlyBuffer();
            subscriber.onNext(List.of(part));
        }
        subscriber.onComplete();
        return subscriber.getBody().toCompletableFuture().get(5, TimeUnit.SECONDS);
    }

    private static HttpResponse.BodySubscriber<PngBuffers> startedSubscriber() {
        var subscriber = PngBuffers.subscriber();
        subscriber.onSubscribe(new Flow.Subscription() {
            @Override public void request(long count) { }
            @Override public void cancel() { }
        });
        return subscriber;
    }

    private static byte[] serializedBytes(PngBuffers body) throws IOException {
        return AutomationBridge.JSON.readTree(AutomationBridge.JSON.writeValueAsBytes(body)).binaryValue();
    }
}
