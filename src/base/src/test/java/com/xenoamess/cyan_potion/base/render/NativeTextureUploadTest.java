package com.xenoamess.cyan_potion.base.render;

import com.xenoamess.cyan_potion.base.GameManager;
import com.xenoamess.cyan_potion.base.memory.ResourceInfo;
import com.xenoamess.cyan_potion.base.memory.ResourceManager;
import com.xenoamess.cyan_potion.base.steam.SteamTextureUtils;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.junit.jupiter.api.io.TempDir;
import org.lwjgl.opengl.GL;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;

import javax.imageio.ImageIO;
import java.awt.AlphaComposite;
import java.awt.Color;
import java.awt.Rectangle;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.IntBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;
import static org.lwjgl.glfw.GLFW.*;
import static org.lwjgl.opengl.GL30.*;

@EnabledIfEnvironmentVariable(named = "CYAN_POTION_NATIVE_TESTS", matches = "true")
class NativeTextureUploadTest {
    @Test
    void loadsRgbaAndOpaquePictureFilesWithTheirExactPixels(@TempDir Path directory) throws IOException {
        int[] argb = {0x10203040, 0x50607080, 0x90A0B0C0, 0x00E0F000};
        Path rgbaFile = directory.resolve("rgba.png");
        Path rgbFile = directory.resolve("rgb.png");
        writePicture(rgbaFile, BufferedImage.TYPE_4BYTE_ABGR, argb);
        writePicture(rgbFile, BufferedImage.TYPE_3BYTE_BGR, argb);

        withContext(() -> {
            try (ResourceManager resources = new ResourceManager(null); MemoryStack stack = MemoryStack.stackPush()) {
                resources.putResourceLoader(Texture.class, Texture.STRING_PICTURE, Texture::loadAsPictureTexture);
                for (Path file : new Path[]{rgbaFile, rgbFile}) {
                    try (Texture texture = resources.fetchResource(Texture.class, Texture.STRING_PICTURE,
                            file.toUri().toString())) {
                        ByteBuffer rgba = stack.malloc(16);
                        for (int pixel : argb) {
                            rgba.put((byte) (pixel >>> 16)).put((byte) (pixel >>> 8)).put((byte) pixel)
                                    .put((byte) (file.equals(rgbaFile) ? pixel >>> 24 : 255));
                        }
                        assertTrue(texture.load());
                        assertEquals(16L, resources.getTotalMemorySize());
                        assertTexturePixels(2, 2, rgba.flip(), stack);
                    }
                    assertEquals(0L, resources.getTotalMemorySize());
                }
            }
        });
    }

    @Test
    void loadsArchivePicturesWithTheirExactPixelsAndReleasesStreams(@TempDir Path directory) throws IOException {
        int[] argb = {0x10203040, 0x50607080, 0x90A0B0C0, 0x00E0F000};
        Path rgbaFile = directory.resolve("rgba.png");
        writePicture(rgbaFile, BufferedImage.TYPE_4BYTE_ABGR, argb);
        Path archive = directory.resolve("texture assets.jar");
        try (var output = new ZipOutputStream(Files.newOutputStream(archive))) {
            output.putNextEntry(new ZipEntry("pictures/rgba.png"));
            Files.copy(rgbaFile, output);
            byte[] padding = new byte[64 * 1024];
            // Pad after IEND to exercise the disk cache with a small GPU texture.
            for (int i = 0; i < 64; i++) output.write(padding);
            output.closeEntry();
        }

        withContext(() -> assertDoesNotThrow(() -> {
            try (ResourceManager resources = new ResourceManager(null); MemoryStack stack = MemoryStack.stackPush()) {
                resources.putResourceLoader(Texture.class, Texture.STRING_PICTURE, Texture::loadAsPictureTexture);
                ByteBuffer rgba = stack.malloc(16);
                for (int pixel : argb) {
                    rgba.put((byte) (pixel >>> 16)).put((byte) (pixel >>> 8)).put((byte) pixel)
                            .put((byte) (pixel >>> 24));
                }
                rgba.flip();
                for (String scheme : List.of("zip", "jar")) {
                    String uri = scheme + ":" + archive.toUri() + "!/pictures/rgba.png";
                    var file = ResourceManager.resolveFile(uri);
                    assertNotNull(file);
                    try (file; Texture texture = resources.fetchResource(Texture.class, Texture.STRING_PICTURE, uri)) {
                        assertTrue(texture.load());
                        assertEquals(16L, resources.getTotalMemorySize());
                        assertTexturePixels(2, 2, rgba, stack);
                        assertFalse(file.getContent().isOpen());
                    } finally {
                        ResourceManager.getFILE_SYSTEM_MANAGER().closeFileSystem(file.getFileSystem());
                    }
                    assertEquals(0L, resources.getTotalMemorySize());
                }
            }
        }));
    }

    private static void writePicture(Path path, int type, int[] argb) throws IOException {
        BufferedImage image = new BufferedImage(2, 2, type);
        image.setRGB(0, 0, 2, 2, argb, 0, 2);
        assertTrue(ImageIO.write(image, "png", path.toFile()));
        assertEquals(type, ImageIO.read(path.toFile()).getType());
    }

    @Test
    void uploadsAnOpaqueWhitePixelForTheSteamAvatarFallback() {
        withContext(() -> {
            try (GameManager manager = new GameManager(); MemoryStack stack = MemoryStack.stackPush()) {
                SteamTextureUtils.PUT_TEXTURE_LOADER_STEAM_AVATAR.apply(manager);
                var resources = manager.getResourceManager();
                Texture avatar = resources.fetchResource(Texture.class, SteamTextureUtils.STRING_STEAM_AVATAR,
                        "steam-avatar-test", "0", SteamTextureUtils.STRING_SMALL);

                assertTrue(avatar.load());

                assertTrue(avatar.isInMemory());
                assertEquals(4L, resources.getTotalMemorySize());
                assertTexturePixels(1, 1, stack.bytes((byte) 255, (byte) 255, (byte) 255, (byte) 255), stack);
            }
        });
    }

    @Test
    void uploadsPackedPixelsAndRestoresTheCallersUnpackState() {
        withContext(() -> {
            int unpackBuffer = glGenBuffers();
            try (Texture texture = texture(); MemoryStack stack = MemoryStack.stackPush()) {
                setUnpackState(unpackBuffer);
                ByteBuffer pixels = stack.bytes((byte) 13, (byte) 255, (byte) 0, (byte) 0, (byte) 255,
                        (byte) 0, (byte) 255, (byte) 0, (byte) 255,
                        (byte) 0, (byte) 0, (byte) 255, (byte) 255,
                        (byte) 255, (byte) 255, (byte) 255, (byte) 255).position(1);

                texture.bake(2, 2, pixels);

                assertEquals(GL_NO_ERROR, glGetError());
                assertUnpackState(unpackBuffer);
                assertEquals(texture.getGlTexture2DInt(), glGetInteger(GL_TEXTURE_BINDING_2D));
                assertEquals(1, pixels.position());
                assertTexturePixels(2, 2, pixels, stack);
                assertTrue(texture.isInMemory());
                assertEquals(16L, texture.getResourceManager().getTotalMemorySize());
            } finally {
                glDeleteBuffers(unpackBuffer);
            }
        });
    }

    @Test
    void batchedRgbaUploadsRestoreStateAndRecaptureAfterACustomBake() {
        withContext(GLFW_OPENGL_COMPAT_PROFILE, () -> {
            int unpackBuffer = glGenBuffers();
            try (Texture first = texture(); Texture second = texture(); MemoryStack stack = MemoryStack.stackPush()) {
                var custom = new Texture(first.getResourceManager(), first.getResourceInfo()) {
                    @Override
                    public synchronized void bake(int width, int height, ByteBuffer pixels) {
                        assertEquals(1, width);
                        assertEquals(1, height);
                        assertUnpackState(unpackBuffer);
                        assertEquals(0.5f, glGetFloat(GL_RED_SCALE));
                        glPixelStorei(GL_UNPACK_ROW_LENGTH, 17);
                        glPixelTransferf(GL_RED_SCALE, 0.75f);
                    }
                };
                setUnpackState(unpackBuffer);
                glPixelTransferf(GL_RED_SCALE, 0.5f);
                ByteBuffer red = stack.bytes((byte) 127, (byte) 0, (byte) 0, (byte) 255);
                ByteBuffer green = stack.bytes((byte) 0, (byte) 100, (byte) 0, (byte) 255);
                var uploads = Texture.RgbaUploadBatch.consecutive(1, 1);
                try (uploads) {
                    uploads.bake(first, red);
                    uploads.bake(second, green);
                    assertEquals(second.getGlTexture2DInt(), glGetInteger(GL_TEXTURE_BINDING_2D));
                    uploads.bake(custom, red);
                    uploads.bake(second, green);
                    assertEquals(17, glGetInteger(GL_UNPACK_ROW_LENGTH));
                    assertEquals(0.75f, glGetFloat(GL_RED_SCALE));
                    assertEquals(unpackBuffer, glGetInteger(GL_PIXEL_UNPACK_BUFFER_BINDING));
                }
                assertThrows(IllegalStateException.class, () -> uploads.bake(first, red));

                glPixelTransferf(GL_RED_SCALE, 1f);
                first.bind();
                assertTexturePixels(1, 1, red, stack);
                second.bind();
                assertTexturePixels(1, 1, green, stack);
                assertEquals(4L, first.getResourceManager().getTotalMemorySize());
                assertEquals(4L, second.getResourceManager().getTotalMemorySize());
            } finally {
                glDeleteBuffers(unpackBuffer);
            }
        });
    }

    @Test
    void allocatesTextureStorageWithoutPixelsWhileAnUnpackBufferIsBound() {
        withContext(() -> {
            int unpackBuffer = glGenBuffers();
            try (Texture texture = texture()) {
                setUnpackState(unpackBuffer);

                texture.bake(2, 3, null);

                assertEquals(GL_NO_ERROR, glGetError());
                assertUnpackState(unpackBuffer);
                assertEquals(texture.getGlTexture2DInt(), glGetInteger(GL_TEXTURE_BINDING_2D));
                assertEquals(2, glGetTexLevelParameteri(GL_TEXTURE_2D, 0, GL_TEXTURE_WIDTH));
                assertEquals(3, glGetTexLevelParameteri(GL_TEXTURE_2D, 0, GL_TEXTURE_HEIGHT));
                assertTrue(texture.isInMemory());
                assertEquals(24L, texture.getResourceManager().getTotalMemorySize());
            } finally {
                glDeleteBuffers(unpackBuffer);
            }
        });
    }

    @Test
    void updatesExistingRgbaAndArgbPixelsAndRestoresCallerBindings() {
        withContext(() -> {
            glActiveTexture(GL_TEXTURE3);
            int callerTexture = glGenTextures();
            int unpackBuffer = glGenBuffers();
            try (Texture texture = texture(); MemoryStack stack = MemoryStack.stackPush()) {
                texture.bake(1, 1, null);
                int allocatedTexture = texture.getGlTexture2DInt();
                glBindTexture(GL_TEXTURE_2D, callerTexture);
                setUnpackState(unpackBuffer);
                assertThrows(IllegalArgumentException.class, () -> texture.updateRgbaPixels(stack.malloc(3)));
                assertThrows(IllegalArgumentException.class, () -> texture.updateArgbPixels(stack.mallocInt(0)));

                ByteBuffer rgba = stack.bytes((byte) 13, (byte) 17, (byte) 34, (byte) 51, (byte) 255).position(1);
                texture.updateRgbaPixels(rgba);

                assertUnpackState(unpackBuffer);
                assertEquals(callerTexture, glGetInteger(GL_TEXTURE_BINDING_2D));
                assertEquals(1, rgba.position());
                glBindTexture(GL_TEXTURE_2D, allocatedTexture);
                assertTexturePixels(1, 1, rgba, stack);

                for (ByteOrder order : new ByteOrder[]{ByteOrder.LITTLE_ENDIAN, ByteOrder.BIG_ENDIAN}) {
                    int argb = order == ByteOrder.LITTLE_ENDIAN ? 0x7F224466 : 0x80533517;
                    IntBuffer pixels = stack.malloc(2 * Integer.BYTES).order(order).asIntBuffer();
                    pixels.put(0).put(argb).flip().position(1);
                    glBindTexture(GL_TEXTURE_2D, callerTexture);
                    texture.updateArgbPixels(pixels);

                    assertUnpackState(unpackBuffer);
                    assertEquals(callerTexture, glGetInteger(GL_TEXTURE_BINDING_2D));
                    assertEquals(1, pixels.position());
                    glBindTexture(GL_TEXTURE_2D, allocatedTexture);
                    ByteBuffer expected = stack.bytes((byte) (argb >>> 16), (byte) (argb >>> 8), (byte) argb,
                            (byte) (argb >>> 24));
                    assertTexturePixels(1, 1, expected, stack);
                }
                assertEquals(GL_TEXTURE3, glGetInteger(GL_ACTIVE_TEXTURE));
                assertEquals(allocatedTexture, texture.getGlTexture2DInt());
                assertEquals(4L, texture.getResourceManager().getTotalMemorySize());
            } finally {
                glDeleteBuffers(unpackBuffer);
                glDeleteTextures(callerTexture);
            }
        });
    }

    @Test
    void uploadsRawColorsAndRestoresLegacyColorTransfer() {
        withContext(GLFW_OPENGL_COMPAT_PROFILE, () -> {
            try (Texture texture = texture(); MemoryStack stack = MemoryStack.stackPush()) {
                ByteBuffer rgba = stack.bytes((byte) 64, (byte) 128, (byte) 32, (byte) 128);
                var canvas = new ArgbCanvas(1, 1);
                canvas.draw(graphics -> {
                    graphics.setComposite(AlphaComposite.Src);
                    graphics.setColor(new Color(0x80408020, true));
                    graphics.fillRect(0, 0, 1, 1);
                });
                assertAll(
                        () -> assertRawUpload(texture, rgba, stack, false, () -> texture.bake(1, 1, rgba)),
                        () -> assertRawUpload(texture, rgba, stack, false, () -> texture.updateRgbaPixels(rgba)),
                        () -> assertRawUpload(texture, rgba, stack, false,
                                () -> texture.updateArgbPixels(0, 0, 1, 1, stack.ints(0x80408020))),
                        () -> assertRawUpload(texture, rgba, stack, true, () -> assertEquals(4, canvas.uploadTo(texture))));
            }
        });
    }

    private static void assertRawUpload(Texture texture, ByteBuffer expected, MemoryStack stack,
                                        boolean mapColor, Runnable upload) {
        glPixelTransferf(GL_RED_SCALE, 0.5f);
        glPixelTransferf(GL_BLUE_BIAS, 0.25f);
        glPixelTransferf(GL_ALPHA_SCALE, 0.5f);
        glPixelTransferi(GL_MAP_COLOR, mapColor ? GL_TRUE : GL_FALSE);
        try {
            upload.run();
            assertEquals(0.5f, glGetFloat(GL_RED_SCALE));
            assertEquals(0.25f, glGetFloat(GL_BLUE_BIAS));
            assertEquals(0.5f, glGetFloat(GL_ALPHA_SCALE));
            assertEquals(mapColor, glGetBoolean(GL_MAP_COLOR));
        } finally {
            glPixelTransferf(GL_RED_SCALE, 1f);
            glPixelTransferf(GL_BLUE_BIAS, 0f);
            glPixelTransferf(GL_ALPHA_SCALE, 1f);
            glPixelTransferi(GL_MAP_COLOR, GL_FALSE);
        }
        texture.bind();
        assertTexturePixels(1, 1, expected, stack);
    }

    @Test
    void uploadsTightlyPackedRowsAtDifferentCallerAlignments() {
        withContext(() -> {
            try (Texture texture = texture(); MemoryStack stack = MemoryStack.stackPush()) {
                for (int alignment : new int[]{1, 2, 4, 8}) {
                    for (int width : new int[]{3, 4}) {
                        int pixelCount = width * 2;
                        // Leave room for one extra pixel if a broken upload skips bytes between rows.
                        ByteBuffer rgba = stack.calloc((pixelCount + 1) * 4);
                        for (int i = 0; i < pixelCount; i++) {
                            rgba.put((byte) (i + 1)).put((byte) 31).put((byte) 63).put((byte) 127);
                        }
                        rgba.flip();
                        glPixelStorei(GL_UNPACK_ALIGNMENT, alignment);
                        texture.bake(width, 2, rgba);
                        assertEquals(alignment, glGetInteger(GL_UNPACK_ALIGNMENT));
                        assertTexturePixels(width, 2, rgba, stack);

                        rgba.put(width * 4, (byte) 74);
                        texture.updateRgbaPixels(rgba);
                        assertEquals(alignment, glGetInteger(GL_UNPACK_ALIGNMENT));
                        assertTexturePixels(width, 2, rgba, stack);

                        IntBuffer argb = stack.callocInt(pixelCount + 1);
                        for (int i = 0; i < pixelCount; i++) {
                            argb.put(0xFF503000 | i);
                            rgba.put(i * 4, (byte) 0x50).put(i * 4 + 1, (byte) 0x30)
                                    .put(i * 4 + 2, (byte) i).put(i * 4 + 3, (byte) 0xFF);
                        }
                        texture.updateArgbPixels(argb.flip());
                        assertEquals(alignment, glGetInteger(GL_UNPACK_ALIGNMENT));
                        assertTexturePixels(width, 2, rgba, stack);
                    }
                }
            }
        });
    }

    @Test
    void updatesOddWidthRegionsFromAnOffsetAndRestoresUnpackState() {
        withContext(() -> {
            int callerTexture = glGenTextures();
            int unpackBuffer = glGenBuffers();
            try (Texture texture = texture(); MemoryStack stack = MemoryStack.stackPush()) {
                texture.bake(6, 4, stack.calloc(6 * 4 * Integer.BYTES));
                glBindTexture(GL_TEXTURE_2D, callerTexture);
                setUnpackState(unpackBuffer);
                ByteOrder foreignOrder = ByteOrder.nativeOrder() == ByteOrder.BIG_ENDIAN
                        ? ByteOrder.LITTLE_ENDIAN : ByteOrder.BIG_ENDIAN;
                IntBuffer source = stack.malloc(7 * Integer.BYTES).order(foreignOrder).asIntBuffer();
                source.put(0xFFFFFFFF);
                ByteBuffer expected = stack.calloc(6 * 4 * Integer.BYTES);
                for (int y = 0; y < 2; y++) {
                    for (int x = 0; x < 3; x++) {
                        int index = y * 3 + x;
                        source.put(0x70302010 | index);
                        int offset = ((y + 1) * 6 + x + 2) * Integer.BYTES;
                        expected.put(offset, (byte) 0x30).put(offset + 1, (byte) 0x20)
                                .put(offset + 2, (byte) (0x10 | index)).put(offset + 3, (byte) 0x70);
                    }
                }
                source.flip().position(1);

                assertThrows(IllegalArgumentException.class, () -> texture.updateArgbPixels(4, 1, 3, 2, source));
                assertThrows(IllegalArgumentException.class, () -> texture.updateArgbPixels(0, 0, 3, 3, source));
                texture.updateArgbPixels(2, 1, 3, 2, source);
                assertUnpackState(unpackBuffer);
                assertEquals(callerTexture, glGetInteger(GL_TEXTURE_BINDING_2D));
                assertEquals(1, source.position());
                assertEquals(7, source.limit());
                assertEquals(96, texture.getResourceManager().getTotalMemorySize());
                texture.bind();
                assertTexturePixels(6, 4, expected, stack);
            } finally {
                glDeleteBuffers(unpackBuffer);
                glDeleteTextures(callerTexture);
            }
        });
    }

    @Test
    void retainedCanvasClipsAndBatchesChangesThenRepublishesAfterTextureReplacement() {
        withContext(() -> {
            try (Texture texture = texture(); MemoryStack stack = MemoryStack.stackPush()) {
                var canvas = new ArgbCanvas(4, 4);
                assertEquals(64, canvas.uploadTo(texture));
                assertEquals(0, canvas.uploadTo(texture));
                canvas.draw(new Rectangle(4, 0, 1, 1), g -> fail("Outside a clipped canvas"));
                assertEquals(0, canvas.uploadTo(texture));
                canvas.draw(new Rectangle(-1, 1, 3, 1), g -> {
                    g.setClip(null);
                    g.setComposite(AlphaComposite.Src);
                    g.setColor(new Color(0x73443322, true));
                    g.fillRect(0, 0, 4, 4);
                });
                canvas.draw(new Rectangle(1, 2, 1, 1), g -> {
                    g.setColor(Color.RED);
                    g.fillRect(1, 2, 1, 1);
                });
                assertEquals(12, canvas.uploadTo(texture));
                assertEquals(0, canvas.uploadTo(texture));
                ByteBuffer expected = stack.calloc(64);
                for (int x = 0; x < 2; x++) {
                    int offset = 16 + x * Integer.BYTES;
                    expected.put(offset, (byte) 0x44).put(offset + 1, (byte) 0x33)
                            .put(offset + 2, (byte) 0x22).put(offset + 3, (byte) 0x73);
                }
                expected.put(36, (byte) 255).put(39, (byte) 255);
                texture.bind();
                assertTexturePixels(4, 4, expected, stack);

                texture.bake(4, 4, null);
                assertEquals(64, canvas.uploadTo(texture));
                texture.bind();
                assertTexturePixels(4, 4, expected, stack);
                texture.updateArgbPixels(1, 2, 1, 1, stack.ints(0x80112233));
                assertEquals(64, canvas.uploadTo(texture));
                assertTexturePixels(4, 4, expected, stack);
                assertEquals(0, canvas.uploadTo(texture));
            }
        });
    }

    @Test
    void repeatedNativeTextureCleanupCanReleaseTransientKeys() {
        withContext(() -> {
            int iterations = 256;
            for (boolean unregister : new boolean[]{false, true}) {
                try (var manager = new ResourceManager(null); var stack = MemoryStack.stackPush()) {
                    IntBuffer pixel = stack.ints(0xAA224466);
                    for (int i = 0; i < iterations; i++) {
                        var key = ResourceInfo.of(Texture.class, Texture.STRING_PURE_COLOR, "transient-texture-" + i);
                        Texture texture = manager.fetchResource(key);
                        int handle;
                        try (texture) {
                            texture.bake(256, 128, null);
                            texture.updateArgbPixels(0, 0, 1, 1, pixel);
                            handle = texture.getGlTexture2DInt();
                            assertTrue(glIsTexture(handle));
                            assertEquals(131072, manager.usage().residentBytes());
                        }
                        assertFalse(glIsTexture(handle));
                        assertEquals(0, manager.usage().residentResources());
                        if (unregister) {
                            assertTrue(manager.unregisterIfUnused(key, texture));
                        }
                    }
                    var usage = manager.usage();
                    assertEquals(new ResourceManager.Usage(0, 0, unregister ? 0 : iterations), usage);
                    System.out.println("Texture churn " + (unregister ? "unregister" : "close")
                            + " after " + iterations + " cycles: " + usage);
                }
            }
            assertEquals(GL_NO_ERROR, glGetError());
        });
    }

    @Test
    void canvasUploadsSeparatedRegionsFromOddRowsAndRestoresCallerState() {
        withContext(() -> {
            int callerTexture = glGenTextures();
            int unpackBuffer = glGenBuffers();
            try (Texture texture = texture(); MemoryStack stack = MemoryStack.stackPush()) {
                var canvas = new ArgbCanvas(9, 5);
                assertEquals(180, canvas.uploadTo(texture));
                canvas.draw(new Rectangle(1, 1, 1, 1), graphics -> {
                    graphics.setColor(Color.RED);
                    graphics.fillRect(1, 1, 1, 1);
                });
                canvas.draw(new Rectangle(7, 3, 1, 1), graphics -> {
                    graphics.setColor(Color.BLUE);
                    graphics.fillRect(7, 3, 1, 1);
                });
                glBindTexture(GL_TEXTURE_2D, callerTexture);
                setUnpackState(unpackBuffer);

                assertEquals(8, canvas.uploadTo(texture));
                assertUnpackState(unpackBuffer);
                assertEquals(callerTexture, glGetInteger(GL_TEXTURE_BINDING_2D));
                assertEquals(0, canvas.uploadTo(texture));
                ByteBuffer expected = stack.calloc(180);
                int red = (9 + 1) * Integer.BYTES;
                int blue = (3 * 9 + 7) * Integer.BYTES;
                expected.put(red, (byte) 255).put(red + 3, (byte) 255);
                expected.put(blue + 2, (byte) 255).put(blue + 3, (byte) 255);
                texture.bind();
                assertTexturePixels(9, 5, expected, stack);
            } finally {
                glDeleteBuffers(unpackBuffer);
                glDeleteTextures(callerTexture);
            }
        });
    }

    @Test
    void canvasKeepsOverlappingRegionsSeparateWhenTheirBoundsWouldUploadExtraPixels() {
        withContext(() -> {
            try (Texture texture = texture(); MemoryStack stack = MemoryStack.stackPush()) {
                int width = 16;
                int height = 12;
                var canvas = new ArgbCanvas(width, height);
                canvas.uploadTo(texture);
                var vertical = new Rectangle(2, 0, 2, height);
                var horizontal = new Rectangle(0, 8, width, 2);
                canvas.draw(vertical, graphics -> {
                    graphics.setColor(Color.RED);
                    graphics.fill(vertical);
                });
                canvas.draw(horizontal, graphics -> {
                    graphics.setColor(Color.BLUE);
                    graphics.fill(horizontal);
                });

                assertEquals((2 * height + width * 2) * Integer.BYTES, canvas.uploadTo(texture));
                assertEquals(0, canvas.uploadTo(texture));
                ByteBuffer expected = stack.calloc(width * height * Integer.BYTES);
                for (int y = 0; y < height; y++) {
                    for (int x = 0; x < width; x++) {
                        int pixel = (y * width + x) * Integer.BYTES;
                        if (y == 8 || y == 9) {
                            expected.put(pixel + 2, (byte) 255).put(pixel + 3, (byte) 255);
                        } else if (x == 2 || x == 3) {
                            expected.put(pixel, (byte) 255).put(pixel + 3, (byte) 255);
                        }
                    }
                }
                texture.bind();
                assertTexturePixels(width, height, expected, stack);
            }
        });
    }

    @Test
    void canvasFallsBackToABoundingRectangleWhenTheDirtyRegionLimitIsExceeded() {
        withContext(() -> {
            try (Texture texture = texture(); MemoryStack stack = MemoryStack.stackPush()) {
                int width = 21;
                var canvas = new ArgbCanvas(width, 1);
                assertEquals(width * Integer.BYTES, canvas.uploadTo(texture));
                ByteBuffer expected = stack.calloc(width * Integer.BYTES);
                for (int x = 1; x <= 17; x += 2) {
                    Rectangle region = new Rectangle(x, 0, 1, 1);
                    canvas.draw(region, graphics -> {
                        graphics.setColor(Color.RED);
                        graphics.fill(region);
                    });
                    expected.put(x * Integer.BYTES, (byte) 255).put(x * Integer.BYTES + 3, (byte) 255);
                }
                assertEquals(17 * Integer.BYTES, canvas.uploadTo(texture));
                assertEquals(0, canvas.uploadTo(texture));
                texture.bind();
                assertTexturePixels(width, 1, expected, stack);
            }
        });
    }

    @Test
    void rejectsForeignContextTextureOperationsBeforeTouchingEitherTexture() {
        withContext(GLFW_OPENGL_CORE_PROFILE, () -> {
            long owner = glfwGetCurrentContext();
            var ownerCapabilities = GL.getCapabilities();
            try (Texture texture = texture();
                 var uploads = Texture.RgbaUploadBatch.consecutive(1, 1);
                 MemoryStack stack = MemoryStack.stackPush()) {
                ByteBuffer red = stack.bytes((byte) 255, (byte) 0, (byte) 0, (byte) 255);
                ByteBuffer green = stack.bytes((byte) 0, (byte) 255, (byte) 0, (byte) 255);
                uploads.bake(texture, red);
                int handle = texture.getGlTexture2DInt();

                long foreign = glfwCreateWindow(32, 32, "Unshared texture context", 0, 0);
                assertNotEquals(0, foreign);
                try {
                    glfwMakeContextCurrent(foreign);
                    GL.createCapabilities();
                    try (Texture other = texture()) {
                        uploads.bake(other, green);
                        int otherHandle = other.getGlTexture2DInt();
                        assertAll("texture names " + handle + " and " + otherHandle,
                                () -> assertThrows(IllegalStateException.class, texture::bind),
                                () -> assertThrows(IllegalStateException.class, () -> texture.updateRgbaPixels(red)),
                                () -> {
                                    ByteBuffer actual = stack.malloc(4);
                                    glGetTexImage(GL_TEXTURE_2D, 0, GL_RGBA, GL_UNSIGNED_BYTE, actual);
                                    assertEquals(0, Byte.toUnsignedInt(actual.get(0)), "foreign red channel");
                                    assertEquals(green, actual);
                                },
                                () -> assertThrows(IllegalStateException.class, () -> texture.bake(1, 1, red)),
                                () -> assertThrows(IllegalStateException.class, () -> uploads.bake(texture, red)),
                                () -> assertThrows(IllegalStateException.class, texture::close),
                                () -> assertTrue(glIsTexture(otherHandle)),
                                () -> assertEquals(handle, texture.getGlTexture2DInt()),
                                () -> assertEquals(4, texture.getResourceManager().getTotalMemorySize()));
                    }
                } finally {
                    glfwMakeContextCurrent(owner);
                    GL.setCapabilities(ownerCapabilities);
                    glfwDestroyWindow(foreign);
                }

                GL.createCapabilities();
                texture.bind();
                assertTexturePixels(1, 1, red, stack);
                texture.updateArgbPixels(stack.ints(0xFF00FF00));
                assertTexturePixels(1, 1, green, stack);
                assertTrue(glIsTexture(handle));
            }
        });
    }

    @Test
    void rejectedReplacementKeepsThePublishedTextureAndItsAccounting() {
        withContext(GLFW_OPENGL_CORE_PROFILE, NativeTextureUploadTest::assertRejectedTextureReplacement);
    }

    @Test
    void rejectedReplacementAlsoKeepsStateInACompatibilityContext() {
        withContext(GLFW_OPENGL_COMPAT_PROFILE, NativeTextureUploadTest::assertRejectedTextureReplacement);
    }

    private static void assertRejectedTextureReplacement() {
        int callerTexture = glGenTextures();
        int unpackBuffer = glGenBuffers();
        try (Texture texture = texture(); MemoryStack stack = MemoryStack.stackPush()) {
            ByteBuffer pixels = stack.bytes((byte) 17, (byte) 34, (byte) 51, (byte) 255);
            glPixelStorei(GL_UNPACK_ALIGNMENT, 3);
            texture.bake(1, 1, pixels);
            assertEquals(GL_INVALID_VALUE, glGetError(), "Successful upload preserves an earlier GL error");
            int previousTexture = texture.getGlTexture2DInt();
            glBindTexture(GL_TEXTURE_2D, callerTexture);
            setUnpackState(unpackBuffer);

            int oversizedDimension = glGetInteger(GL_MAX_TEXTURE_SIZE) + 1;
            ByteBuffer oversized = MemoryUtil.memAlloc(oversizedDimension * 4);
            try {
                for (boolean oversizedHeight : new boolean[]{false, true}) {
                    int width = oversizedHeight ? 1 : oversizedDimension;
                    int height = oversizedHeight ? oversizedDimension : 1;
                    assertThrows(IllegalStateException.class, () -> texture.bake(width, height, oversized));
                    assertEquals(GL_INVALID_VALUE, glGetError());
                    try (var uploads = Texture.RgbaUploadBatch.consecutive(width, height)) {
                        assertThrows(IllegalStateException.class, () -> uploads.bake(texture, oversized));
                    }
                    assertEquals(GL_INVALID_VALUE, glGetError());
                    assertUnpackState(unpackBuffer);
                    assertEquals(callerTexture, glGetInteger(GL_TEXTURE_BINDING_2D));
                    assertEquals(previousTexture, texture.getGlTexture2DInt());
                    assertTrue(glIsTexture(previousTexture));
                    assertTrue(texture.isInMemory());
                    assertEquals(1, texture.getWidth());
                    assertEquals(1, texture.getHeight());
                    assertEquals(4L, texture.getResourceManager().getTotalMemorySize());
                }
            } finally {
                MemoryUtil.memFree(oversized);
            }
            glBindTexture(GL_TEXTURE_2D, previousTexture);
            assertTexturePixels(1, 1, pixels, stack);
        } finally {
            glDeleteBuffers(unpackBuffer);
            glDeleteTextures(callerTexture);
        }
    }

    private static Texture texture() {
        return new GameManager().getResourceManager().fetchResource(Texture.class,
                Texture.STRING_PURE_COLOR, "texture-upload-test", "1,0,0,1");
    }

    private static void setUnpackState(int unpackBuffer) {
        glBindBuffer(GL_PIXEL_UNPACK_BUFFER, unpackBuffer);
        glBufferData(GL_PIXEL_UNPACK_BUFFER, 256L, GL_STATIC_DRAW);
        glPixelStorei(GL_UNPACK_ALIGNMENT, 8);
        glPixelStorei(GL_UNPACK_ROW_LENGTH, 13);
        glPixelStorei(GL_UNPACK_SKIP_ROWS, 1);
        glPixelStorei(GL_UNPACK_SKIP_PIXELS, 2);
        glPixelStorei(GL_UNPACK_SWAP_BYTES, GL_TRUE);
    }

    private static void assertUnpackState(int unpackBuffer) {
        assertEquals(unpackBuffer, glGetInteger(GL_PIXEL_UNPACK_BUFFER_BINDING));
        assertEquals(8, glGetInteger(GL_UNPACK_ALIGNMENT));
        assertEquals(13, glGetInteger(GL_UNPACK_ROW_LENGTH));
        assertEquals(1, glGetInteger(GL_UNPACK_SKIP_ROWS));
        assertEquals(2, glGetInteger(GL_UNPACK_SKIP_PIXELS));
        assertEquals(GL_TRUE, glGetInteger(GL_UNPACK_SWAP_BYTES));
    }

    private static void assertTexturePixels(int width, int height, ByteBuffer expected, MemoryStack stack) {
        assertEquals(width, glGetTexLevelParameteri(GL_TEXTURE_2D, 0, GL_TEXTURE_WIDTH));
        assertEquals(height, glGetTexLevelParameteri(GL_TEXTURE_2D, 0, GL_TEXTURE_HEIGHT));
        ByteBuffer actual = stack.malloc(expected.remaining());
        glGetTexImage(GL_TEXTURE_2D, 0, GL_RGBA, GL_UNSIGNED_BYTE, actual);
        assertEquals(GL_NO_ERROR, glGetError());
        assertEquals(expected, actual);
    }

    private static void withContext(Runnable test) {
        withContext(GLFW_OPENGL_ANY_PROFILE, test);
    }

    private static void withContext(int profile, Runnable test) {
        assertTrue(glfwInit());
        long window = 0;
        try {
            glfwDefaultWindowHints();
            glfwWindowHint(GLFW_VISIBLE, GLFW_FALSE);
            glfwWindowHint(GLFW_CONTEXT_VERSION_MAJOR, 3);
            glfwWindowHint(GLFW_CONTEXT_VERSION_MINOR, 3);
            glfwWindowHint(GLFW_OPENGL_PROFILE, profile);
            window = glfwCreateWindow(64, 64, "2D texture upload test", 0, 0);
            if (profile == GLFW_OPENGL_COMPAT_PROFILE) {
                assumeTrue(window != 0, "Compatibility OpenGL contexts are unavailable");
            }
            assertNotEquals(0, window);
            glfwMakeContextCurrent(window);
            GL.createCapabilities();
            test.run();
        } finally {
            if (window != 0) {
                glfwMakeContextCurrent(0);
                GL.setCapabilities(null);
                glfwDestroyWindow(window);
            }
            glfwTerminate();
        }
    }
}
