package com.xenoamess.cyan_potion.base.steam;

import com.xenoamess.cyan_potion.base.GameManager;
import com.xenoamess.cyan_potion.base.memory.ResourceInfo;
import com.xenoamess.cyan_potion.base.render.Texture;
import org.junit.jupiter.api.Test;
import org.lwjgl.system.Configuration;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;

import java.nio.ByteBuffer;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

class SteamAvatarTextureTest {
    @Test
    void releasesFallbackPixelsWhenUploadThrows() {
        try (var manager = new GameManager()) {
            var stack = MemoryStack.stackGet();
            int pointer = stack.getPointer();
            AtomicLong address = new AtomicLong();
            var failure = new IllegalStateException("avatar upload failure");
            var info = ResourceInfo.of(Texture.class, SteamTextureUtils.STRING_STEAM_AVATAR,
                    "steam-avatar-test", "0", SteamTextureUtils.STRING_SMALL);
            Texture avatar = new Texture(manager.getResourceManager(), info) {
                @Override
                public synchronized void bake(int width, int height, ByteBuffer pixels) {
                    assertEquals(1, width);
                    assertEquals(1, height);
                    assertEquals(4, pixels.remaining());
                    for (int index = pixels.position(); index < pixels.limit(); index++) {
                        assertEquals(255, Byte.toUnsignedInt(pixels.get(index)));
                    }
                    address.set(MemoryUtil.memAddress(pixels));
                    throw failure;
                }
            };

            assertSame(failure, assertThrows(IllegalStateException.class,
                    () -> SteamTextureUtils.loadSteamAvatarTextures(avatar)));
            assertEquals(pointer, stack.getPointer());
            assertFalse(avatar.isInMemory());
            if (Configuration.DEBUG_MEMORY_ALLOCATOR.get(false)) {
                AtomicBoolean live = new AtomicBoolean();
                MemoryUtil.memReport((allocated, size, threadId, threadName, trace) -> {
                    if (allocated == address.get()) {
                        live.set(true);
                    }
                });
                assertFalse(live.get(), "fallback staging allocation after upload failure");
            }
        }
    }
}
