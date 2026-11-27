package com.xenoamess.cyan_potion.base.visual;

import com.xenoamess.cyan_potion.base.memory.ResourceInfo;
import com.xenoamess.cyan_potion.base.memory.ResourceManager;
import com.xenoamess.cyan_potion.base.render.Texture;
import org.joml.Vector4f;
import org.junit.jupiter.api.Test;

import java.nio.ByteBuffer;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ColorsTest {
    @Test
    void emptyPresetDescribesTransparentBlackAndUsesItsOwnTexture() {
        assertEquals(new Vector4f(0, 0, 0, 0), Colors.EMPTY);
        assertSame(Colors.empty, Colors.EMPTY);
        assertEquals("0.0,0.0,0.0,0.0", Colors.COLOR_STRING_EMPTY);
        assertEquals(Colors.getPureColorTextureResourceInfo(Colors.EMPTY), Colors.RESOURCE_INFO_EMPTY);

        try (var resources = new ResourceManager(null)) {
            Texture empty = resources.fetchResource(Colors.RESOURCE_INFO_EMPTY);
            Texture white = resources.fetchResource(Colors.RESOURCE_INFO_WHITE);

            assertNotSame(empty, white);
            assertSame(empty, resources.fetchResource(Colors.RESOURCE_INFO_EMPTY));
        }
    }

    @Test
    void pureColorLoaderProvidesTransparentBlackAndOpaqueWhitePixels() {
        try (var resources = new ResourceManager(null)) {
            var empty = new PixelCapture(resources, Colors.RESOURCE_INFO_EMPTY);
            var white = new PixelCapture(resources, Colors.RESOURCE_INFO_WHITE);

            assertTrue(Texture.loadAsPureColorTexture(empty));
            assertArrayEquals(new byte[]{0, 0, 0, 0}, empty.pixel);
            assertTrue(Texture.loadAsPureColorTexture(white));
            assertArrayEquals(new byte[]{(byte) 255, (byte) 255, (byte) 255, (byte) 255}, white.pixel);
        }
    }

    private static final class PixelCapture extends Texture {
        private byte[] pixel;

        private PixelCapture(ResourceManager resources, ResourceInfo<Texture> info) {
            super(resources, info);
        }

        @Override
        public synchronized void bake(int width, int height, ByteBuffer pixels) {
            assertEquals(1, width);
            assertEquals(1, height);
            pixel = new byte[pixels.remaining()];
            pixels.get(pixel);
        }
    }
}
