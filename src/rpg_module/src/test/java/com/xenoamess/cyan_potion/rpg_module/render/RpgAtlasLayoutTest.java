package com.xenoamess.cyan_potion.rpg_module.render;

import com.xenoamess.cyan_potion.base.GameManager;
import com.xenoamess.cyan_potion.base.memory.ResourceInfo;
import com.xenoamess.cyan_potion.base.memory.ResourceManager;
import com.xenoamess.cyan_potion.base.render.Texture;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.lwjgl.system.Configuration;
import org.lwjgl.system.MemoryUtil;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Path;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Consumer;
import java.util.zip.CRC32;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RpgAtlasLayoutTest {
    static final long A2_RGBA_CHECKSUM = 0x2B5622F8L;

    @Test
    void rejectsIncompleteTileGridsBeforeAnyUpload(@TempDir Path directory) throws IOException {
        try (var manager = new GameManager()) {
            int[][] dimensions = {{8, 8}, {33, 60}, {32, 7}};
            for (int[] size : dimensions) {
                Path file = directory.resolve("tiles-" + size[0] + "-" + size[1] + ".png");
                assertTrue(ImageIO.write(new BufferedImage(size[0], size[1], BufferedImage.TYPE_INT_ARGB),
                        "png", file.toFile()));
                Texture texture = tile(manager, file);

                var failure = assertThrows(IllegalArgumentException.class,
                        () -> TextureUtils.loadAsTilesetTextures8(texture));
                assertTrue(failure.getMessage().contains(file.getFileName().toString()));
                assertTrue(manager.getResourceManager().getInMemoryResources().isEmpty());
            }
        }
    }

    @Test
    void reportsTheSourceOfAnUnreadableAtlas(@TempDir Path directory) {
        try (var manager = new GameManager()) {
            Texture texture = tile(manager, directory.resolve("missing.png"));

            var failure = assertThrows(IllegalStateException.class, () -> TextureUtils.loadAsTilesetTextures8(texture));
            assertTrue(failure.getMessage().contains("missing.png"));
            assertNotNull(failure.getCause());
            assertTrue(manager.getResourceManager().getInMemoryResources().isEmpty());
        }
    }

    @Test
    void reusesOneStagingBufferForTheA2Atlas(@TempDir Path directory) throws IOException {
        Path atlas = writeA2Atlas(directory);
        try (var manager = new GameManager()) {
            var resources = manager.getResourceManager();
            Set<ByteBuffer> staging = Collections.newSetFromMap(new IdentityHashMap<>());
            CRC32 checksum = new CRC32();
            Consumer<ByteBuffer> observe = pixels -> {
                staging.add(pixels);
                assertEquals(ByteOrder.nativeOrder(), pixels.order());
                updateChecksum(checksum, pixels);
                pixels.position(pixels.limit());
            };
            for (int group = 0; group < 32; group++) {
                for (int variant = 0; variant < 48; variant++) {
                    var info = a2Info(atlas, group, variant);
                    resources.putResource(info, new CapturingTexture(resources, info, observe));
                }
            }

            assertTrue(TextureUtils.loadAsTilesetTexturesA2(new Texture(resources, a2Info(atlas, 0, 0))));
            assertEquals(1536, resources.getInMemoryResources().size());
            assertEquals(A2_RGBA_CHECKSUM, checksum.getValue());
            assertEquals(1, staging.size());
        }
    }

    @Test
    void releasesA2StagingWhenAnUploadThrows(@TempDir Path directory) throws IOException {
        Path atlas = writeA2Atlas(directory);
        try (var manager = new GameManager()) {
            var resources = manager.getResourceManager();
            var info = a2Info(atlas, 0, 0);
            var failure = new IllegalStateException("deliberate upload failure");
            AtomicLong staging = new AtomicLong();
            resources.putResource(info, new CapturingTexture(resources, info, pixels -> {
                staging.set(MemoryUtil.memAddress(pixels));
                throw failure;
            }));

            assertSame(failure, assertThrows(IllegalStateException.class,
                    () -> TextureUtils.loadAsTilesetTexturesA2(new Texture(resources, info))));
            assertTrue(resources.getInMemoryResources().isEmpty());
            if (Configuration.DEBUG_MEMORY_ALLOCATOR.get(false)) {
                AtomicBoolean live = new AtomicBoolean();
                MemoryUtil.memReport((address, size, threadId, threadName, stack) -> {
                    if (address == staging.get()) {
                        live.set(true);
                    }
                });
                assertFalse(live.get(), "A2 staging allocation after upload failure");
            }
        }
    }

    static Path writeA2Atlas(Path directory) throws IOException {
        BufferedImage image = new BufferedImage(64, 48, BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < image.getHeight(); y++) {
            for (int x = 0; x < image.getWidth(); x++) {
                int color = ((0x40 + y) << 24) | ((x + 1) << 16) | ((y + 1) << 8) | ((x ^ y) + 1);
                image.setRGB(x, y, color);
            }
        }
        Path atlas = directory.resolve("a2.png");
        assertTrue(ImageIO.write(image, "png", atlas.toFile()));
        return atlas;
    }

    static ResourceInfo<Texture> a2Info(Path atlas, int group, int variant) {
        return ResourceInfo.of(Texture.class, TextureUtils.STRING_A2, atlas.toUri().toString(),
                Integer.toString(group), Integer.toString(variant));
    }

    static void updateChecksum(CRC32 checksum, ByteBuffer pixels) {
        for (int index = pixels.position(); index < pixels.limit(); index++) {
            checksum.update(pixels.get(index));
        }
    }

    private static final class CapturingTexture extends Texture {
        private final Consumer<ByteBuffer> upload;

        CapturingTexture(ResourceManager resources, ResourceInfo<Texture> info, Consumer<ByteBuffer> upload) {
            super(resources, info);
            this.upload = upload;
        }

        @Override
        public synchronized void bake(int width, int height, ByteBuffer pixels) {
            upload.accept(pixels);
            setGlTexture2DInt(1);
            setMemorySize((long) width * height * 4);
            getResourceManager().load(this);
        }

        @Override
        public void forceClose() {
            setGlTexture2DInt(-1);
            setMemorySize(0);
        }
    }

    private static Texture tile(GameManager manager, Path path) {
        return manager.getResourceManager().fetchResource(Texture.class, TextureUtils.STRING_B,
                path.toUri().toString(), "0", "0");
    }
}
