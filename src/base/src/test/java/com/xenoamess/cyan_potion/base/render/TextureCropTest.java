package com.xenoamess.cyan_potion.base.render;

import com.xenoamess.cyan_potion.base.memory.ResourceInfo;
import com.xenoamess.cyan_potion.base.memory.ResourceManager;
import org.junit.jupiter.api.Test;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class TextureCropTest {
    @Test
    void rejectsCropsThatWouldWrapIntoTheNextRow() {
        Texture texture = texture();
        assertThrows(IllegalArgumentException.class, () -> texture.bake(2, 1, 3, 2, 2, 0, new int[6]));
        assertThrows(IllegalArgumentException.class, () -> texture.bake(1, 1, 3, 2, -1, 0, new int[6]));
    }

    @Test
    void rejectsPixelsOutsideTheDeclaredSourceHeightEvenIfAllocated() {
        Texture texture = texture();
        assertThrows(IllegalArgumentException.class, () -> texture.bake(1, 1, 3, 1, 0, 1, new int[6]));
    }

    @Test
    void rejectsSourceDimensionsThatHaveNoCompleteRaster() {
        Texture texture = texture();
        assertThrows(IllegalArgumentException.class, () -> texture.bake(1, 1, Integer.MAX_VALUE, 2, 0, 0,
                new int[1]));
        assertThrows(IllegalArgumentException.class, () -> texture.bake(1, 1, 3, 2, 0, 0, new int[4]));
    }

    @Test
    void passesPackedRgbaForARegionTouchingTheRightAndBottomEdges() {
        CapturingTexture texture = new CapturingTexture();
        int[] source = {0, 0, 0, 0, 0x10203040, 0x50607080, 0, 0x90A0B0C0, 0xD0E0F000, 0};

        texture.bake(2, 2, 3, 3, 1, 1, source);

        assertEquals(2, texture.width);
        assertEquals(2, texture.height);
        assertEquals(ByteOrder.nativeOrder(), texture.order);
        assertArrayEquals(new byte[]{
                0x20, 0x30, 0x40, 0x10,
                0x60, 0x70, (byte) 0x80, 0x50,
                (byte) 0xA0, (byte) 0xB0, (byte) 0xC0, (byte) 0x90,
                (byte) 0xE0, (byte) 0xF0, 0, (byte) 0xD0
        }, texture.pixels);
    }

    private static Texture texture() {
        return new Texture(new ResourceManager(null), resourceInfo());
    }

    private static ResourceInfo<Texture> resourceInfo() {
        return ResourceInfo.of(Texture.class, Texture.STRING_PICTURE, "crop-test");
    }

    private static final class CapturingTexture extends Texture {
        private int width;
        private int height;
        private ByteOrder order;
        private byte[] pixels;

        private CapturingTexture() {
            super(new ResourceManager(null), resourceInfo());
        }

        @Override
        public synchronized void bake(int width, int height, ByteBuffer rgba) {
            this.width = width;
            this.height = height;
            order = rgba.order();
            pixels = new byte[rgba.remaining()];
            rgba.get(pixels);
        }
    }
}
