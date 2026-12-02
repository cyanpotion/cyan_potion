package com.xenoamess.cyan_potion.base.render;

import com.xenoamess.cyan_potion.base.memory.ResourceInfo;
import com.xenoamess.cyan_potion.base.memory.ResourceManager;
import org.apache.commons.vfs2.VFS;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PictureTextureTest {
    @Test
    void copiesRgbaInOrderFromAChildRasterWithPaddedRows() {
        var image = new BufferedImage(5, 4, BufferedImage.TYPE_4BYTE_ABGR);
        int[] argb = {0x10203040, 0x50607080, 0x90A0B0C0, 0xD0E0F000};
        image.setRGB(1, 1, 2, 2, argb, 0, 2);
        BufferedImage child = image.getSubimage(1, 1, 2, 2);
        ByteBuffer pixels = ByteBuffer.allocate(17).position(1);

        Texture.copyAbgrImageAsRgba(child, pixels);

        assertEquals(17, pixels.position());
        assertArrayEquals(new byte[]{0,
                0x20, 0x30, 0x40, 0x10,
                0x60, 0x70, (byte) 0x80, 0x50,
                (byte) 0xA0, (byte) 0xB0, (byte) 0xC0, (byte) 0x90,
                (byte) 0xE0, (byte) 0xF0, 0, (byte) 0xD0
        }, pixels.array());
    }

    @Test
    void pictureSubclassesStillReceiveThePublicArgbUpload(@TempDir Path directory) throws IOException {
        Path png = directory.resolve("picture.png");
        int[] argb = writePicture(png);
        assertEquals(BufferedImage.TYPE_4BYTE_ABGR, ImageIO.read(png.toFile()).getType());

        try (var resources = new ResourceManager(null)) {
            var texture = new CapturingTexture(resources, png);
            assertTrue(Texture.loadAsPictureTexture(texture));
            assertArrayEquals(argb, texture.argb);
        }
    }

    @Test
    void reportsUnreadableAndUnsupportedPicturesWithoutPublishingAResource(@TempDir Path directory) throws IOException {
        Path unsupported = Files.writeString(directory.resolve("unknown picture.png"), "not an image");
        Path missing = directory.resolve("missing picture.png");

        try (var resources = new ResourceManager(null)) {
            resources.putResourceLoader(Texture.class, Texture.STRING_PICTURE, Texture::loadAsPictureTexture);
            for (Path picture : List.of(unsupported, missing)) {
                Texture texture = resources.fetchResource(Texture.class, Texture.STRING_PICTURE, picture.toUri().toString());
                assertFalse(texture.load());
                assertFalse(texture.isInMemory());
                assertEquals(-1, texture.getGlTexture2DInt());
            }
            assertTrue(resources.getInMemoryResources().isEmpty());
        }
    }

    @Test
    void canLoadTheSameResourceAfterReplacingATruncatedPng(@TempDir Path directory) throws IOException {
        Path png = directory.resolve("truncated picture.png");
        Files.write(png, new byte[]{(byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1a, '\n',
                0, 0, 0, 13, 'I', 'H', 'D', 'R'});

        try (var resources = new ResourceManager(null)) {
            resources.putResourceLoader(Texture.class, Texture.STRING_PICTURE, Texture::loadAsPictureTexture);
            var texture = new CapturingTexture(resources, png);
            assertFalse(texture.load());
            assertFalse(texture.isInMemory());

            int[] argb = writePicture(png);
            assertTrue(texture.load());
            assertTrue(texture.isInMemory());
            assertArrayEquals(argb, texture.argb);
        }
    }

    @Test
    void localPicturesDecodeAcrossBufferBoundariesAndReleaseTheFile(@TempDir Path directory) throws IOException {
        int width = 384;
        int height = 384;
        var random = new Random(42);
        int[] pixels = random.ints(width * height).toArray();
        for (String format : List.of("png", "jpeg")) {
            var source = new BufferedImage(width, height, format.equals("png")
                    ? BufferedImage.TYPE_4BYTE_ABGR : BufferedImage.TYPE_3BYTE_BGR);
            source.setRGB(0, 0, width, height, pixels, 0, width);
            Path file = directory.resolve("many pages." + format);
            assertTrue(ImageIO.write(source, format, file.toFile()));
            assertTrue(Files.size(file) > 2 * 32 * 1024);
            var expected = ImageIO.read(file.toFile());

            try (var resource = VFS.getManager().resolveFile(file.toUri().toString())) {
                var content = resource.getContent();
                var actual = ImageDecoding.read(content);
                assertEquals(width, actual.getWidth());
                assertEquals(height, actual.getHeight());
                assertArrayEquals(expected.getRGB(0, 0, width, height, null, 0, width),
                        actual.getRGB(0, 0, width, height, null, 0, width));
                assertFalse(content.isOpen());
                Files.move(file, directory.resolve("released." + format));
            }
        }
    }

    @Test
    void batchDecodesClasspathImagesInOrderAndCanBeRetriedAfterFailure(@TempDir Path directory) throws Exception {
        Class<?> source = ClasspathAnchor.class;
        String packagePath = "/" + source.getPackageName().replace('.', '/') + "/";
        Path packageDirectory = Files.createDirectories(directory.resolve(packagePath.substring(1)));
        String classFile = source.getName().substring(source.getPackageName().length() + 1) + ".class";
        try (var bytes = source.getResourceAsStream(classFile)) {
            Files.copy(bytes, packageDirectory.resolve(classFile));
        }
        int[] pixels = writePicture(packageDirectory.resolve("first.png"));
        writePicture(packageDirectory.resolve("second.png"));
        Files.writeString(packageDirectory.resolve("unknown.png"), "not an image");

        try (var loader = new URLClassLoader(new URL[]{directory.toUri().toURL()}, ClassLoader.getPlatformClassLoader())) {
            Class<?> anchor = loader.loadClass(source.getName());
            String absolute = packagePath + "second.png";
            assertThrows(FileNotFoundException.class,
                    () -> ImageDecoding.readResources(anchor, List.of("first.png", "missing.png")));
            var unsupported = assertThrows(IOException.class,
                    () -> ImageDecoding.readResources(anchor, List.of(absolute, "unknown.png")));
            assertTrue(unsupported.getMessage().contains("unknown.png"));

            var images = ImageDecoding.readResources(anchor, List.of(absolute, "first.png", absolute));
            assertEquals(List.of(absolute, "first.png"), List.copyOf(images.keySet()));
            for (BufferedImage image : images.values()) {
                assertArrayEquals(pixels, image.getRGB(0, 0, 2, 1, null, 0, 2));
            }
        }
    }

    private static final class ClasspathAnchor { }

    private static int[] writePicture(Path png) throws IOException {
        var image = new BufferedImage(2, 1, BufferedImage.TYPE_4BYTE_ABGR);
        int[] argb = {0x10203040, 0xC0A09080};
        image.setRGB(0, 0, 2, 1, argb, 0, 2);
        assertTrue(ImageIO.write(image, "png", png.toFile()));
        return argb;
    }

    private static final class CapturingTexture extends Texture {
        private int[] argb;

        private CapturingTexture(ResourceManager resources, Path path) {
            super(resources, ResourceInfo.of(Texture.class, STRING_PICTURE, path.toUri().toString()));
        }

        @Override
        public synchronized void bake(int width, int height, int sourceWidth, int sourceHeight, int x, int y,
                                      int[] pixels) {
            assertEquals(2, width);
            assertEquals(1, height);
            assertEquals(width, sourceWidth);
            assertEquals(height, sourceHeight);
            assertEquals(0, x);
            assertEquals(0, y);
            argb = pixels;
        }
    }
}
