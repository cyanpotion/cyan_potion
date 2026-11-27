package com.xenoamess.cyan_potion.base.render;

import com.xenoamess.cyan_potion.base.GameManager;
import org.junit.jupiter.api.Test;

import java.nio.ByteBuffer;
import java.nio.IntBuffer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TextureContextTest {
    @Test
    void rejectsHeapPixelsBeforeLookingUpOpenGlCapabilities() {
        var game = new GameManager();
        Texture texture = texture(game);
        ByteBuffer pixels = ByteBuffer.allocate(4);

        assertThrows(IllegalArgumentException.class, () -> texture.bake(1, 1, pixels));

        assertEquals(-1, texture.getGlTexture2DInt());
        assertEquals(0, game.getResourceManager().getTotalMemorySize());
        assertFalse(texture.isInMemory());
    }

    @Test
    void validatesInPlaceUpdatesBeforeLookingUpOpenGlCapabilities() {
        Texture texture = texture(new GameManager());

        assertThrows(IllegalArgumentException.class, () -> texture.updateRgbaPixels(ByteBuffer.allocate(4)));
        assertThrows(IllegalArgumentException.class, () -> texture.updateArgbPixels(IntBuffer.allocate(1)));
        assertEquals("Texture storage must be allocated before updating pixels", assertThrows(
                IllegalStateException.class, () -> texture.updateRgbaPixels(ByteBuffer.allocateDirect(4))).getMessage());
    }

    @Test
    void uploadWithoutOpenGlCapabilitiesLeavesTextureUnallocated() {
        var game = new GameManager();
        Texture texture = texture(game);

        assertThrows(IllegalArgumentException.class, () -> texture.bake(0, 1, (ByteBuffer) null));
        assertThrows(IllegalStateException.class, () -> texture.bake(1, 1, (ByteBuffer) null));

        assertEquals(-1, texture.getGlTexture2DInt());
        assertEquals(0, texture.getWidth());
        assertEquals(0, texture.getHeight());
        assertEquals(0, texture.getMemorySize());
        assertEquals(0, game.getResourceManager().getTotalMemorySize());
        assertFalse(texture.isInMemory());
    }

    @Test
    void bindWithoutOpenGlCapabilitiesDoesNotTouchResidentTexture() {
        var game = new GameManager();
        Texture texture = residentTexture(game);
        game.setNowFrameIndex(5);
        try {
            assertThrows(IllegalStateException.class, texture::bind);

            assertEquals(0, texture.getLastUsedFrameIndex());
            assertEquals(17, texture.getGlTexture2DInt());
            assertTrue(texture.isInMemory());
        } finally {
            texture.setGlTexture2DInt(-1);
            texture.close();
        }
    }

    @Test
    void closeWithoutOpenGlCapabilitiesRetainsHandleAndMemoryAccounting() {
        var game = new GameManager();
        Texture texture = residentTexture(game);
        try {
            assertThrows(IllegalStateException.class, texture::close);

            assertEquals(17, texture.getGlTexture2DInt());
            assertEquals(4, texture.getMemorySize());
            assertEquals(4, game.getResourceManager().getTotalMemorySize());
            assertTrue(texture.isInMemory());
        } finally {
            texture.setGlTexture2DInt(-1);
            texture.close();
        }
    }

    private static Texture residentTexture(GameManager game) {
        Texture texture = texture(game);
        texture.setGlTexture2DInt(17);
        texture.setMemorySize(4);
        game.getResourceManager().load(texture);
        return texture;
    }

    private static Texture texture(GameManager game) {
        return game.getResourceManager().fetchResource(Texture.class, Texture.STRING_PICTURE, "context-test");
    }
}
