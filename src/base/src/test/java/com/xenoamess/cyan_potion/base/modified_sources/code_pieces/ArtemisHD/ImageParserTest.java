package com.xenoamess.cyan_potion.base.modified_sources.code_pieces.ArtemisHD;

import org.apache.commons.vfs2.FileObject;
import org.apache.commons.vfs2.VFS;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.lwjgl.glfw.GLFWImage;
import org.lwjgl.system.MemoryUtil;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ImageParserTest {
    private static final byte[] RGBA = {(byte) 0xAB, 0x1D, 0x7E, (byte) 0x80, 0x23, (byte) 0xB6, (byte) 0xF0, (byte) 0xFF};

    @TempDir
    Path directory;

    @Test
    void decodesRgbaAndClosesAfterReadingPixels() throws IOException {
        try (FileObject file = writePng(); ImageParser image = ImageParser.loadImage(file)) {
            assertEquals(2, image.getWidth());
            assertEquals(1, image.getHeight());
            assertPixels(image.getImage());
            image.close();
            assertNull(image.getImage());
        }
    }

    @Test
    void standaloneGlfwImageOwnsItsPixelBytes() throws IOException {
        try (FileObject file = writePng(); GLFWImage image = ImageParser.getGLFWImage(file)) {
            assertEquals(2, image.width());
            assertEquals(1, image.height());
            ByteBuffer pixels = image.pixels(RGBA.length);
            assertEquals(image.address() + GLFWImage.SIZEOF, MemoryUtil.memAddress(pixels));
            assertPixels(pixels);
        }
    }

    @Test
    void rejectsInvalidImageBeforeCreatingNativeStruct() throws IOException {
        Path path = Files.writeString(directory.resolve("invalid.png"), "invalid image data");
        try (FileObject file = VFS.getManager().resolveFile(path.toUri())) {
            IllegalArgumentException failure = assertThrows(IllegalArgumentException.class,
                    () -> ImageParser.getGLFWImage(file));
            assertTrue(failure.getMessage().contains("invalid.png"));
        }
    }

    private FileObject writePng() throws IOException {
        Path path = directory.resolve("icon.png");
        BufferedImage image = new BufferedImage(2, 1, BufferedImage.TYPE_INT_ARGB);
        image.setRGB(0, 0, 0x80AB1D7E);
        image.setRGB(1, 0, 0xFF23B6F0);
        assertTrue(ImageIO.write(image, "png", path.toFile()));
        return VFS.getManager().resolveFile(path.toUri());
    }

    private static void assertPixels(ByteBuffer pixels) {
        byte[] actual = new byte[RGBA.length];
        pixels.get(actual);
        assertArrayEquals(RGBA, actual);
    }
}
