package com.xenoamess.cyan_potion.base.render;

import com.xenoamess.cyan_potion.base.memory.ResourceInfo;
import com.xenoamess.cyan_potion.base.memory.ResourceManager;
import org.apache.commons.vfs2.FileContent;
import org.apache.commons.vfs2.VFS;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.imageio.IIOException;
import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageReadParam;
import javax.imageio.ImageReader;
import javax.imageio.ImageTypeSpecifier;
import javax.imageio.ImageWriteParam;
import javax.imageio.metadata.IIOMetadata;
import javax.imageio.spi.IIORegistry;
import javax.imageio.spi.ImageInputStreamSpi;
import javax.imageio.spi.ImageReaderSpi;
import javax.imageio.stream.FileCacheImageInputStream;
import javax.imageio.stream.FileImageInputStream;
import javax.imageio.stream.ImageInputStream;
import javax.imageio.stream.MemoryCacheImageInputStream;
import java.awt.Dimension;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;
import java.io.InterruptedIOException;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.net.URI;
import java.net.URL;
import java.net.URLClassLoader;
import java.net.URLConnection;
import java.net.URLStreamHandler;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Random;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;
import java.util.zip.CRC32;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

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
    void readsDimensionsAfterLargeJpegMetadataAndReleasesTheFile(@TempDir Path directory) throws IOException {
        Path jpeg = directory.resolve("source.jpg");
        assertTrue(ImageIO.write(new BufferedImage(37, 19, BufferedImage.TYPE_INT_RGB), "jpeg", jpeg.toFile()));
        byte[] image = Files.readAllBytes(jpeg);
        byte[] metadata = new byte[48 * 1024];
        Path padded = directory.resolve("padded.jpg");
        try (var output = Files.newOutputStream(padded)) {
            output.write(image, 0, 2);
            // Insert an APP15 segment after the JPEG start marker, before the frame header.
            byte[] marker = ByteBuffer.allocate(4).putShort((short) 0xffef).putShort((short) (metadata.length + 2)).array();
            output.write(marker);
            output.write(metadata);
            output.write(image, 2, image.length - 2);
        }
        try (var file = ResourceManager.resolveFile(padded.toUri().toString())) {
            assertEquals(new Dimension(37, 19), ImageDecoding.readSize(file.getContent()));
            Files.move(padded, directory.resolve("read.jpg"));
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
        int width = 385;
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
                assertEquals(new Dimension(width, height), ImageDecoding.readValidatedSize(content));
                var actual = ImageDecoding.read(content);
                assertEquals(width, actual.getWidth());
                assertEquals(height, actual.getHeight());
                assertEquals(expected.getType(), actual.getType());
                assertEquals(expected.getColorModel(), actual.getColorModel());
                assertArrayEquals(expected.getRGB(0, 0, width, height, null, 0, width),
                        actual.getRGB(0, 0, width, height, null, 0, width));
                var cell = ImageDecoding.readLocalPngCell(content, 5, 7, 4, 6);
                if (format.equals("png")) {
                    int cellWidth = width / 5;
                    int cellHeight = height / 7;
                    assertEquals(cellWidth, cell.getWidth());
                    assertEquals(cellHeight, cell.getHeight());
                    assertArrayEquals(expected.getRGB(4 * cellWidth, 6 * cellHeight, cellWidth, cellHeight,
                                    null, 0, cellWidth), cell.getRGB(0, 0, cellWidth, cellHeight, null, 0, cellWidth));
                } else {
                    assertNull(cell);
                }
                assertFalse(content.isOpen());
                Files.move(file, directory.resolve("released." + format));
            }
        }
    }

    @Test
    void regionalPngReadReleasesInterlacedAndTruncatedInputs(@TempDir Path directory) throws IOException {
        var source = new BufferedImage(40, 36, BufferedImage.TYPE_INT_ARGB);
        int[] pixels = new Random(5089).ints(40 * 36).toArray();
        source.setRGB(0, 0, 40, 36, pixels, 0, 40);
        Path interlaced = directory.resolve("interlaced.png");
        var writer = ImageIO.getImageWritersByFormatName("PNG").next();
        try (var output = ImageIO.createImageOutputStream(interlaced.toFile())) {
            writer.setOutput(output);
            var parameters = writer.getDefaultWriteParam();
            parameters.setProgressiveMode(ImageWriteParam.MODE_DEFAULT);
            writer.write(null, new IIOImage(source, null, null), parameters);
        } finally {
            writer.dispose();
        }
        try (var resource = VFS.getManager().resolveFile(interlaced.toUri().toString())) {
            var content = resource.getContent();
            assertEquals(new Dimension(40, 36), ImageDecoding.readValidatedSize(content));
            assertNull(ImageDecoding.readLocalPngCell(content, 4, 4, 0, 0));
            assertFalse(content.isOpen());
            assertArrayEquals(pixels, ImageDecoding.read(content).getRGB(0, 0, 40, 36, null, 0, 40));
        }

        Path truncated = directory.resolve("truncated.png");
        assertTrue(ImageIO.write(source, "PNG", truncated.toFile()));
        byte[] valid = Files.readAllBytes(truncated);
        Files.write(truncated, Arrays.copyOf(valid, valid.length / 2));
        try (var resource = VFS.getManager().resolveFile(truncated.toUri().toString())) {
            var content = resource.getContent();
            assertThrows(IOException.class, () -> ImageDecoding.readLocalPngCell(content, 4, 4, 0, 0));
            assertFalse(content.isOpen());
        }
    }

    @Test
    void releasesClasspathArchiveAfterReadingAndClosingItsLoader(@TempDir Path directory) throws Exception {
        Path classes = directory.resolve("classes");
        Path packageDirectory = copyClasspathAnchor(classes);
        Path png = packageDirectory.resolve("picture.png");
        int width = 160;
        int height = 144;
        int[] pixels = new Random(183).ints(width * height).toArray();
        var source = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        source.setRGB(0, 0, width, height, pixels, 0, width);
        assertTrue(ImageIO.write(source, "png", png.toFile()));
        assertTrue(Files.size(png) > 64 * 1024);

        for (int method : List.of(ZipEntry.DEFLATED, ZipEntry.STORED)) {
            Path archive = directory.resolve("image resources " + method + ".jar");
            writeClasspathArchive(classes, packageDirectory, archive, method);
            try (var loader = new URLClassLoader(new URL[]{archive.toUri().toURL()},
                    ClassLoader.getPlatformClassLoader())) {
                Class<?> anchor = loader.loadClass(ClasspathAnchor.class.getName());
                assertEquals("jar", anchor.getResource("picture.png").getProtocol());
                BufferedImage image = ImageDecoding.readResource(anchor, "picture.png");
                assertArrayEquals(pixels, image.getRGB(0, 0, width, height, null, 0, width));
            }
            Files.move(archive, directory.resolve("released resources " + method + ".jar"));
        }
    }

    @Test
    void readsLargeArchiveImageAfterTheConfiguredCacheDirectoryMoves(@TempDir Path directory) throws Exception {
        Path classes = directory.resolve("classes");
        Path packageDirectory = copyClasspathAnchor(classes);
        Path png = packageDirectory.resolve("picture.png");
        int size = 1152;
        int[] pixels = new Random(69123301).ints(size * size).toArray();
        var source = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
        source.setRGB(0, 0, size, size, pixels, 0, size);
        assertTrue(ImageIO.write(source, "png", png.toFile()));
        assertTrue(Files.size(png) > 4 * 1024 * 1024);

        Path archive = directory.resolve("large image resources.jar");
        writeClasspathArchive(classes, packageDirectory, archive, ZipEntry.DEFLATED);
        var oldDirectory = ImageIO.getCacheDirectory();
        boolean oldUseCache = ImageIO.getUseCache();
        Path cache = Files.createDirectory(directory.resolve("configured cache"));
        try {
            ImageIO.setUseCache(true);
            ImageIO.setCacheDirectory(cache.toFile());
            Files.move(cache, directory.resolve("moved cache"));
            try (var loader = new URLClassLoader(new URL[]{archive.toUri().toURL()},
                    ClassLoader.getPlatformClassLoader())) {
                Class<?> anchor = loader.loadClass(ClasspathAnchor.class.getName());
                var image = ImageDecoding.readResource(anchor, "picture.png");
                assertArrayEquals(pixels, image.getRGB(0, 0, size, size, null, 0, size));
            }
            assertEquals(cache.toFile(), ImageIO.getCacheDirectory());
        } finally {
            ImageIO.setCacheDirectory(oldDirectory);
            ImageIO.setUseCache(oldUseCache);
        }
        Files.move(archive, directory.resolve("released large image resources.jar"));
    }

    @Test
    void largeArchivesHonorCustomImageIoProviders(@TempDir Path directory) throws Exception {
        Path classes = directory.resolve("classes");
        Path packageDirectory = copyClasspathAnchor(classes);
        Path resource = packageDirectory.resolve("picture.png");
        int[] pixels = writePicture(resource);
        extendBeyondMemoryCache(resource);
        Path archive = directory.resolve("image providers.jar");
        writeClasspathArchive(classes, packageDirectory, archive, ZipEntry.DEFLATED);
        String entry = classes.relativize(resource).toString().replace('\\', '/');
        var registry = IIORegistry.getDefaultInstance();
        boolean previousUseCache = ImageIO.getUseCache();
        try (var loader = new URLClassLoader(new URL[]{archive.toUri().toURL()},
                ClassLoader.getPlatformClassLoader());
             var zipFile = ResourceManager.resolveFile("zip:" + archive.toUri() + "!/" + entry)) {
            Class<?> anchor = loader.loadClass(ClasspathAnchor.class.getName());
            ImageIO.setUseCache(true);
            var result = new BufferedImage(1, 1, BufferedImage.TYPE_INT_RGB);
            var reader = new FileTypeReader(result, FileCacheImageInputStream.class, 0x89);
            var streamOpened = new AtomicBoolean();
            var streams = new ImageInputStreamSpi("test", "1", InputStream.class) {
                @Override public String getDescription(Locale locale) { return "Archive stream fixture"; }

                @Override public ImageInputStream createInputStreamInstance(Object input, boolean useCache,
                                                                            File cacheDir) {
                    streamOpened.set(true);
                    return new MemoryCacheImageInputStream((InputStream) input);
                }
            };
            assertAll(
                    () -> {
                        registerFirstProvider(registry, reader, ImageReaderSpi.class);
                        try {
                            assertAll(
                                    () -> assertSame(result, ImageDecoding.readResource(anchor, "picture.png")),
                                    () -> assertSame(result, ImageDecoding.read(zipFile.getContent())));
                        } finally {
                            registry.deregisterServiceProvider(reader, ImageReaderSpi.class);
                        }
                    },
                    () -> {
                        registerFirstProvider(registry, streams, ImageInputStreamSpi.class);
                        try {
                            var image = ImageDecoding.readResource(anchor, "picture.png");
                            assertArrayEquals(pixels, image.getRGB(0, 0, 2, 1, null, 0, 2));
                            boolean jarUsedProvider = streamOpened.getAndSet(false);
                            image = ImageDecoding.read(zipFile.getContent());
                            assertArrayEquals(pixels, image.getRGB(0, 0, 2, 1, null, 0, 2));
                            assertAll(() -> assertTrue(jarUsedProvider), () -> assertTrue(streamOpened.get()));
                        } finally {
                            registry.deregisterServiceProvider(streams, ImageInputStreamSpi.class);
                        }
                    });
        } finally {
            ImageIO.setUseCache(previousUseCache);
        }
    }

    @Test
    void readsLengthlessPictureAfterTheConfiguredCacheDirectoryMoves(@TempDir Path directory) throws Exception {
        Path classes = directory.resolve("classes");
        copyClasspathAnchor(classes);
        Path png = directory.resolve("source.png");
        int[] pixels = writePicture(png);
        byte[] encoded = Files.readAllBytes(png);
        var closed = new AtomicBoolean();
        URL resource = new URL(null, "picture:stream", new URLStreamHandler() {
            @Override
            protected URLConnection openConnection(URL url) {
                return new URLConnection(url) {
                    @Override public void connect() { }
                    @Override public long getContentLengthLong() { return -1; }
                    @Override public InputStream getInputStream() {
                        return new ByteArrayInputStream(encoded) {
                            @Override public void close() { closed.set(true); }
                        };
                    }
                };
            }
        });

        var oldDirectory = ImageIO.getCacheDirectory();
        boolean oldUseCache = ImageIO.getUseCache();
        Path cache = Files.createDirectory(directory.resolve("configured cache"));
        try (var loader = pictureResourceLoader(classes, resource)) {
            ImageIO.setUseCache(true);
            ImageIO.setCacheDirectory(cache.toFile());
            Files.move(cache, directory.resolve("moved cache"));
            Class<?> anchor = loader.loadClass(ClasspathAnchor.class.getName());
            var image = ImageDecoding.readResource(anchor, "picture.png");
            assertArrayEquals(pixels, image.getRGB(0, 0, 2, 1, null, 0, 2));
            assertTrue(closed.get());
            assertEquals(cache.toFile(), ImageIO.getCacheDirectory());
        } finally {
            ImageIO.setCacheDirectory(oldDirectory);
            ImageIO.setUseCache(oldUseCache);
        }
    }

    @Test
    void readsLargeVirtualFileResourcesFromTheirConnection(@TempDir Path directory) throws Exception {
        Path classes = directory.resolve("classes");
        copyClasspathAnchor(classes);
        Path original = directory.resolve("resource picture.png");
        int[] expected = writePicture(original);
        byte[] virtualImage = Arrays.copyOf(Files.readAllBytes(original), 4 * 1024 * 1024 + 1);
        Path onDisk = directory.resolve("disk picture.png");
        assertTrue(ImageIO.write(new BufferedImage(1, 1, BufferedImage.TYPE_INT_RGB), "png", onDisk.toFile()));

        var closed = new AtomicBoolean();
        URL resource = new URL(null, onDisk.toUri().toString(), new URLStreamHandler() {
            @Override
            protected URLConnection openConnection(URL url) {
                return new URLConnection(url) {
                    @Override public void connect() { }
                    @Override public long getContentLengthLong() { return virtualImage.length; }
                    @Override public InputStream getInputStream() {
                        return new ByteArrayInputStream(virtualImage) {
                            @Override public void close() { closed.set(true); }
                        };
                    }
                };
            }
        });
        try (var loader = pictureResourceLoader(classes, resource)) {
            Class<?> anchor = loader.loadClass(ClasspathAnchor.class.getName());
            BufferedImage image = ImageDecoding.readResource(anchor, "picture.png");
            assertTrue(closed.get());
            assertEquals(2, image.getWidth());
            assertArrayEquals(expected, image.getRGB(0, 0, 2, 1, null, 0, 2));
        }
    }

    private static URLClassLoader pictureResourceLoader(Path classes, URL resource) throws IOException {
        return new URLClassLoader(new URL[]{classes.toUri().toURL()}, ClassLoader.getPlatformClassLoader()) {
            @Override public URL getResource(String name) {
                return name.endsWith("/picture.png") ? resource : super.getResource(name);
            }
        };
    }

    @Test
    void reportsZipReadFailuresDuringFormatDetection(@TempDir Path directory) throws IOException {
        var picture = directory.resolve("picture.png");
        writePicture(picture);
        byte[] image = Files.readAllBytes(picture);
        var zip = directory.resolve("images.zip");
        try (var output = new ZipOutputStream(Files.newOutputStream(zip))) {
            for (int encodedLength : new int[]{image.length, 192 * 1024}) {
                output.putNextEntry(new ZipEntry(encodedLength + ".png"));
                output.write(Arrays.copyOf(image, encodedLength));
                output.closeEntry();
            }
        }

        for (int encodedLength : new int[]{image.length, 192 * 1024}) {
            try (var resource = VFS.getManager().resolveFile("zip:" + zip.toUri() + "!/" + encodedLength + ".png")) {
                var content = resource.getContent();
                for (ProbeOperation operation : List.<ProbeOperation>of(
                        ImageDecoding::read, ImageDecoding::readSize, ImageDecoding::readValidatedSize)) {
                    var failure = new IOException("Unable to read the archive entry");
                    var input = new FailingImageSource(Arrays.copyOf(image, 5), failure);
                    var errored = replaceImageSource(content, input);
                    assertSame(failure, assertThrows(IIOException.class, () -> operation.read(errored)).getCause());
                    assertTrue(input.closed);

                    var unknown = replaceImageSource(content, new ByteArrayInputStream(new byte[]{47}));
                    assertNull(operation.read(unknown));
                }
                assertEquals(new Dimension(2, 1), ImageDecoding.readValidatedSize(content));
                assertFalse(content.isOpen());
            }
        }
    }

    @Test
    void preservesSourceReadFailuresWithConfiguredDiskCaching(@TempDir Path directory) throws Exception {
        Path classes = directory.resolve("classes");
        copyClasspathAnchor(classes);
        Path cache = Files.createDirectory(directory.resolve("cache"));
        boolean oldUseCache = ImageIO.getUseCache();
        var oldCache = ImageIO.getCacheDirectory();
        var failure = new IOException("Unable to read the classpath resource");
        var source = new FailingImageSource(new byte[0], failure);
        URL resource = new URL(null, "picture:unavailable", new URLStreamHandler() {
            @Override
            protected URLConnection openConnection(URL url) {
                return new URLConnection(url) {
                    @Override public void connect() { }
                    @Override public InputStream getInputStream() { return source; }
                };
            }
        });
        try (var loader = pictureResourceLoader(classes, resource)) {
            ImageIO.setUseCache(true);
            ImageIO.setCacheDirectory(cache.toFile());
            Class<?> anchor = loader.loadClass(ClasspathAnchor.class.getName());
            var reported = assertThrows(IIOException.class, () -> ImageDecoding.readResource(anchor, "picture.png"));
            assertSame(failure, reported.getCause().getCause());
            assertTrue(source.closed);
            try (var files = Files.list(cache)) {
                assertEquals(0, files.count());
            }
        } finally {
            ImageIO.setUseCache(oldUseCache);
            ImageIO.setCacheDirectory(oldCache);
        }
    }

    @FunctionalInterface
    private interface ProbeOperation {
        Object read(FileContent content) throws IOException;
    }

    private static FileContent replaceImageSource(FileContent content, InputStream input) {
        return FileContent.class.cast(Proxy.newProxyInstance(FileContent.class.getClassLoader(),
                new Class<?>[]{FileContent.class}, (proxy, method, args) -> {
                    if (method.getName().equals("getInputStream")) return input;
                    try {
                        return method.invoke(content, args);
                    } catch (InvocationTargetException failure) {
                        throw failure.getCause();
                    }
                }));
    }

    private static final class FailingImageSource extends InputStream {
        private final ByteArrayInputStream prefix;
        private final IOException failure;
        private boolean closed;

        FailingImageSource(byte[] prefix, IOException failure) {
            this.prefix = new ByteArrayInputStream(prefix);
            this.failure = failure;
        }

        @Override
        public int read() throws IOException {
            int value = prefix.read();
            if (value < 0) throw failure;
            return value;
        }

        @Override
        public void close() {
            closed = true;
        }
    }

    @Test
    void closesDiskCacheWhenAReaderProbeThrows(@TempDir Path directory) throws Exception {
        Path classes = directory.resolve("classes");
        copyClasspathAnchor(classes);
        Path cache = Files.createDirectory(directory.resolve("cache"));
        var closed = new AtomicBoolean();
        URL resource = new URL(null, "picture:stream", new URLStreamHandler() {
            @Override
            protected URLConnection openConnection(URL url) {
                return new URLConnection(url) {
                    @Override public void connect() { }
                    @Override public long getContentLengthLong() { return -1; }
                    @Override public InputStream getInputStream() {
                        return new ByteArrayInputStream(new byte[]{42}) {
                            @Override public void close() { closed.set(true); }
                        };
                    }
                };
            }
        });
        var probeFailure = new IllegalStateException("Reader probe failed");
        var reader = new FailingProbeReader(probeFailure);
        var registry = IIORegistry.getDefaultInstance();
        var previousDirectory = ImageIO.getCacheDirectory();
        boolean previousUseCache = ImageIO.getUseCache();
        try (var loader = pictureResourceLoader(classes, resource)) {
            registerFirstProvider(registry, reader, ImageReaderSpi.class);
            ImageIO.setCacheDirectory(cache.toFile());
            ImageIO.setUseCache(true);
            Class<?> anchor = loader.loadClass(ClasspathAnchor.class.getName());
            assertSame(probeFailure, assertThrows(IllegalStateException.class,
                    () -> ImageDecoding.readResource(anchor, "picture.png")));
            assertTrue(closed.get());
            try (var files = Files.list(cache)) {
                assertEquals(0, files.count());
            }
        } finally {
            registry.deregisterServiceProvider(reader, ImageReaderSpi.class);
            ImageIO.setCacheDirectory(previousDirectory);
            ImageIO.setUseCache(previousUseCache);
        }
    }

    @Test
    void preservesDecodeErrorsWhenTheReaderAlsoFailsToDispose(@TempDir Path directory) throws Exception {
        Path packageDirectory = copyClasspathAnchor(directory);
        Path picture = packageDirectory.resolve("picture.png");
        Files.write(picture, new byte[]{42});
        Path cache = Files.createDirectory(directory.resolve("cache"));
        var decodingFailure = new IIOException("Fixture pixels cannot be decoded");
        var disposalFailure = new IllegalStateException("Fixture reader disposal failed");
        var reader = new FailingReadReader(decodingFailure, disposalFailure);
        var registry = IIORegistry.getDefaultInstance();
        File previousDirectory = ImageIO.getCacheDirectory();
        boolean previousUseCache = ImageIO.getUseCache();
        try (var loader = new URLClassLoader(new URL[]{directory.toUri().toURL()},
                ClassLoader.getPlatformClassLoader())) {
            registerFirstProvider(registry, reader, ImageReaderSpi.class);
            ImageIO.setCacheDirectory(cache.toFile());
            ImageIO.setUseCache(true);
            Class<?> anchor = loader.loadClass(ClasspathAnchor.class.getName());
            assertAll(
                    () -> assertSame(decodingFailure, assertThrows(IIOException.class,
                            () -> ImageDecoding.readResource(anchor, "picture.png")).getCause()),
                    () -> {
                        extendBeyondMemoryCache(picture);
                        assertSame(decodingFailure, assertThrows(IIOException.class,
                                () -> ImageDecoding.readResource(anchor, "picture.png")).getCause());
                    },
                    () -> {
                        try (var source = VFS.getManager().resolveFile(picture.toUri().toString())) {
                            assertSame(decodingFailure, assertThrows(IIOException.class,
                                    () -> ImageDecoding.readSize(source.getContent())));
                        }
                    },
                    () -> {
                        URL stream = new URL(null, "picture:unknown-length", new URLStreamHandler() {
                            @Override protected URLConnection openConnection(URL url) {
                                return new URLConnection(url) {
                                    @Override public void connect() { }
                                    @Override public InputStream getInputStream() {
                                        return new ByteArrayInputStream(new byte[]{42});
                                    }
                                };
                            }
                        });
                        try (var streamLoader = pictureResourceLoader(directory, stream)) {
                            Class<?> streamAnchor = streamLoader.loadClass(ClasspathAnchor.class.getName());
                            assertSame(decodingFailure, assertThrows(IIOException.class,
                                    () -> ImageDecoding.readResource(streamAnchor, "picture.png")).getCause());
                        }
                    });
            assertArrayEquals(new Throwable[]{disposalFailure, disposalFailure, disposalFailure, disposalFailure},
                    decodingFailure.getSuppressed());
            assertTrue(reader.usedDiskCache);
            try (var files = Files.list(cache)) {
                assertEquals(0, files.count());
            }
        } finally {
            registry.deregisterServiceProvider(reader, ImageReaderSpi.class);
            ImageIO.setCacheDirectory(previousDirectory);
            ImageIO.setUseCache(previousUseCache);
        }
    }

    @Test
    void localResourcesKeepTheOriginalStreamForCustomReaders(@TempDir Path directory) throws Exception {
        verifyCustomReaderInput(directory.resolve("buffered"), 128 * 1024, MemoryCacheImageInputStream.class);
        verifyCustomReaderInput(directory.resolve("large"), 4 * 1024 * 1024 + 1, FileImageInputStream.class);
    }

    @Test
    void letsTheImageInputProviderOpenLargeLocalResources(@TempDir Path directory) throws Exception {
        Path classes = directory.resolve("classes");
        Path resource = copyClasspathAnchor(classes).resolve("picture.png");
        try (var output = Files.newByteChannel(resource, StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE)) {
            output.write(ByteBuffer.wrap(new byte[]{42}));
            output.position(4L * 1024 * 1024);
            output.write(ByteBuffer.wrap(new byte[]{0}));
        }
        Path stagedImage = directory.resolve("provider-picture.png");
        var result = new BufferedImage(1, 1, BufferedImage.TYPE_INT_RGB);
        var reader = new FileTypeReader(result, FileImageInputStream.class);
        var streamOpened = new AtomicBoolean();
        var streams = new ImageInputStreamSpi("test", "1", File.class) {
            @Override public String getDescription(Locale locale) { return "Local file stream fixture"; }

            @Override public ImageInputStream createInputStreamInstance(Object input, boolean useCache, File cacheDir)
                    throws IOException {
                Path source = ((File) input).toPath();
                if (!Files.isSameFile(resource, source)) return new FileImageInputStream(source.toFile());
                // A second read handle must not prevent the provider from moving its own input.
                Files.move(source, stagedImage);
                Files.move(stagedImage, source);
                streamOpened.set(true);
                return new FileImageInputStream(source.toFile());
            }
        };
        var registry = IIORegistry.getDefaultInstance();
        boolean previousUseCache = ImageIO.getUseCache();
        try (var loader = new URLClassLoader(new URL[]{classes.toUri().toURL()},
                ClassLoader.getPlatformClassLoader())) {
            registerFirstProvider(registry, streams, ImageInputStreamSpi.class);
            registerFirstProvider(registry, reader, ImageReaderSpi.class);
            ImageIO.setUseCache(true);
            Class<?> anchor = loader.loadClass(ClasspathAnchor.class.getName());
            assertSame(result, ImageDecoding.readResource(anchor, "picture.png"));
            assertTrue(streamOpened.get());
            Files.move(resource, stagedImage);
        } finally {
            registry.deregisterServiceProvider(reader, ImageReaderSpi.class);
            registry.deregisterServiceProvider(streams, ImageInputStreamSpi.class);
            ImageIO.setUseCache(previousUseCache);
        }
    }

    @Test
    void localImagePathsKeepCustomReaderPrecedence(@TempDir Path directory) throws IOException {
        Path png = directory.resolve("custom-dimensions.png");
        assertTrue(ImageIO.write(new BufferedImage(17, 13, BufferedImage.TYPE_INT_RGB), "png", png.toFile()));
        var customImage = new BufferedImage(1, 1, BufferedImage.TYPE_INT_RGB);
        var decoder = new FileTypeReader(customImage, MemoryCacheImageInputStream.class, 0x89);
        var registry = IIORegistry.getDefaultInstance();
        try (var file = ResourceManager.resolveFile(png.toUri().toString())) {
            var content = file.getContent();
            assertEquals(new Dimension(17, 13), ImageDecoding.readSize(content));
            assertEquals(new Dimension(17, 13), ImageDecoding.readValidatedSize(content));
            assertEquals(17, ImageDecoding.read(content).getWidth());
            assertEquals(17, ImageDecoding.readLocalPngCell(content, 1, 1, 0, 0).getWidth());
            try {
                registerFirstProvider(registry, decoder, ImageReaderSpi.class);
                assertAll(
                        () -> assertEquals(new Dimension(1, 1), ImageDecoding.readSize(content)),
                        () -> assertEquals(new Dimension(1, 1), ImageDecoding.readValidatedSize(content)),
                        () -> assertSame(customImage, ImageDecoding.read(content)),
                        () -> assertNull(ImageDecoding.readLocalPngCell(content, 1, 1, 0, 0)));
            } finally {
                registry.deregisterServiceProvider(decoder, ImageReaderSpi.class);
            }
            assertEquals(new Dimension(17, 13), ImageDecoding.readSize(content));
            assertEquals(17, ImageDecoding.read(content).getWidth());
            assertEquals(17, ImageDecoding.readLocalPngCell(content, 1, 1, 0, 0).getWidth());
        }
    }

    @Test
    void largeLocalVfsImagesHonorCustomStreamProviders(@TempDir Path directory) throws IOException {
        Path png = directory.resolve("local-vfs-provider.png");
        int[] pixels = writePicture(png);
        extendBeyondMemoryCache(png);
        var opened = new AtomicBoolean();
        var streamProvider = new ImageInputStreamSpi("test", "1", InputStream.class) {
            @Override public String getDescription(Locale locale) { return "Local VFS stream fixture"; }

            @Override public ImageInputStream createInputStreamInstance(Object input, boolean useCache, File cacheDir) {
                opened.set(true);
                return new MemoryCacheImageInputStream((InputStream) input);
            }
        };
        var registry = IIORegistry.getDefaultInstance();
        try (var file = ResourceManager.resolveFile(png.toUri().toString())) {
            var content = file.getContent();
            registerFirstProvider(registry, streamProvider, ImageInputStreamSpi.class);
            try {
                assertAll(
                        () -> {
                            var image = ImageDecoding.read(content);
                            assertArrayEquals(pixels, image.getRGB(0, 0, 2, 1, null, 0, 2));
                            assertTrue(opened.get());
                        },
                        () -> assertNull(ImageDecoding.readLocalPngCell(content, 1, 1, 0, 0)));
            } finally {
                registry.deregisterServiceProvider(streamProvider, ImageInputStreamSpi.class);
            }
            var cell = ImageDecoding.readLocalPngCell(content, 1, 1, 0, 0);
            assertArrayEquals(pixels, cell.getRGB(0, 0, 2, 1, null, 0, 2));
        }
    }

    private static void extendBeyondMemoryCache(Path png) throws IOException {
        try (var output = Files.newByteChannel(png, StandardOpenOption.WRITE)) {
            output.position(4L * 1024 * 1024);
            output.write(ByteBuffer.wrap(new byte[]{0}));
        }
    }

    @Test
    void bufferedLocalPngKeepsTheCallersInterruptStatus(@TempDir Path directory) throws Exception {
        Path classes = directory.resolve("classes");
        Path resource = copyClasspathAnchor(classes).resolve("picture.png");
        int side = 256;
        int[] pixels = new Random(1984).ints(side * side).toArray();
        var image = new BufferedImage(side, side, BufferedImage.TYPE_INT_ARGB);
        image.setRGB(0, 0, side, side, pixels, 0, side);
        assertTrue(ImageIO.write(image, "png", resource.toFile()));
        assertTrue(Files.size(resource) >= 128 * 1024);
        try (var loader = new URLClassLoader(new URL[]{classes.toUri().toURL()},
                ClassLoader.getPlatformClassLoader())) {
            Class<?> anchor = loader.loadClass(ClasspathAnchor.class.getName());
            Thread.currentThread().interrupt();
            try {
                var decoded = ImageDecoding.readResource(anchor, "picture.png");
                assertTrue(Thread.currentThread().isInterrupted());
                assertArrayEquals(pixels, decoded.getRGB(0, 0, side, side, null, 0, side));
            } finally {
                Thread.interrupted();
            }
        }
        Files.move(resource, directory.resolve("released.png"));
    }

    private static void verifyCustomReaderInput(Path directory, int size,
                                                Class<? extends ImageInputStream> inputType) throws Exception {
        Path classes = directory.resolve("classes");
        Path resource = copyClasspathAnchor(classes).resolve("picture.png");
        byte[] bytes = new byte[size];
        bytes[0] = 42;
        Files.write(resource, bytes);

        var result = new BufferedImage(1, 1, BufferedImage.TYPE_INT_RGB);
        var reader = new FileTypeReader(result, inputType);
        var registry = IIORegistry.getDefaultInstance();
        boolean previousUseCache = ImageIO.getUseCache();
        try (var loader = new URLClassLoader(new URL[]{classes.toUri().toURL()},
                ClassLoader.getPlatformClassLoader())) {
            registerFirstProvider(registry, reader, ImageReaderSpi.class);
            ImageIO.setUseCache(true);
            Class<?> anchor = loader.loadClass(ClasspathAnchor.class.getName());
            assertSame(result, ImageDecoding.readResource(anchor, "picture.png"));
        } finally {
            registry.deregisterServiceProvider(reader, ImageReaderSpi.class);
            ImageIO.setUseCache(previousUseCache);
        }
        Files.move(resource, directory.resolve("released.png"));
    }

    private static <T> void registerFirstProvider(IIORegistry registry, T provider, Class<T> category) {
        registry.registerServiceProvider(provider, category);
        var providers = registry.getServiceProviders(category, false);
        while (providers.hasNext()) {
            var other = providers.next();
            if (other != provider) registry.setOrdering(category, provider, other);
        }
    }

    private static final class FileTypeReader extends ImageReaderSpi {
        private final BufferedImage result;
        private final Class<? extends ImageInputStream> inputType;
        private final int signature;

        FileTypeReader(BufferedImage result, Class<? extends ImageInputStream> inputType) {
            this(result, inputType, 42);
        }

        FileTypeReader(BufferedImage result, Class<? extends ImageInputStream> inputType, int signature) {
            super("test", "1", new String[]{"fixture"}, null, null, ImageReader.class.getName(),
                    new Class<?>[]{inputType}, null, false, null, null, null, null,
                    false, null, null, null, null);
            this.result = result;
            this.inputType = inputType;
            this.signature = signature;
        }

        @Override public boolean canDecodeInput(Object source) throws IOException {
            return hasExpectedInput(source) && ((ImageInputStream) source).read() == signature;
        }

        private boolean hasExpectedInput(Object source) {
            return inputType.isInstance(source)
                    && (inputType != FileImageInputStream.class || source.getClass() == inputType);
        }

        @Override public ImageReader createReaderInstance(Object extension) {
            return new ImageReader(this) {
                @Override public int getNumImages(boolean allowSearch) { return 1; }
                @Override public int getWidth(int index) { return 1; }
                @Override public int getHeight(int index) { return 1; }
                @Override public Iterator<ImageTypeSpecifier> getImageTypes(int index) {
                    return List.of(ImageTypeSpecifier.createFromRenderedImage(result)).iterator();
                }
                @Override public IIOMetadata getStreamMetadata() { return null; }
                @Override public IIOMetadata getImageMetadata(int index) { return null; }

                @Override public BufferedImage read(int index, ImageReadParam parameters) throws IOException {
                    assertTrue(hasExpectedInput(getInput()));
                    assertEquals(signature, ((ImageInputStream) getInput()).read());
                    return result;
                }
            };
        }

        @Override public String getDescription(Locale locale) {
            return "Concrete file stream reader fixture";
        }
    }

    private static final class FailingReadReader extends ImageReaderSpi {
        private final IOException readFailure;
        private final RuntimeException disposalFailure;
        private boolean usedDiskCache;

        FailingReadReader(IOException readFailure, RuntimeException disposalFailure) {
            super("test", "1", new String[]{"fixture"}, null, null, ImageReader.class.getName(),
                    new Class<?>[]{ImageInputStream.class}, null, false, null, null, null, null,
                    false, null, null, null, null);
            this.readFailure = readFailure;
            this.disposalFailure = disposalFailure;
        }

        @Override public boolean canDecodeInput(Object source) throws IOException {
            return ((ImageInputStream) source).read() == 42;
        }

        @Override public ImageReader createReaderInstance(Object extension) {
            return new ImageReader(this) {
                @Override public int getNumImages(boolean allowSearch) { return 1; }
                @Override public int getWidth(int index) throws IOException { throw readFailure; }
                @Override public int getHeight(int index) { return 1; }
                @Override public Iterator<ImageTypeSpecifier> getImageTypes(int index) {
                    return List.<ImageTypeSpecifier>of().iterator();
                }
                @Override public IIOMetadata getStreamMetadata() { return null; }
                @Override public IIOMetadata getImageMetadata(int index) { return null; }
                @Override public BufferedImage read(int index, ImageReadParam parameters) throws IOException {
                    if (getInput() instanceof FileCacheImageInputStream) usedDiskCache = true;
                    throw readFailure;
                }
                @Override public void dispose() { throw disposalFailure; }
            };
        }

        @Override public String getDescription(Locale locale) {
            return "Simultaneous image read and disposal failure fixture";
        }
    }

    private static final class FailingProbeReader extends ImageReaderSpi {
        private final IllegalStateException failure;

        FailingProbeReader(IllegalStateException failure) {
            super("test", "1", new String[]{"fixture"}, null, null, ImageReader.class.getName(),
                    new Class<?>[]{ImageInputStream.class}, null, false, null, null, null, null,
                    false, null, null, null, null);
            this.failure = failure;
        }

        @Override public boolean canDecodeInput(Object source) throws IOException {
            assertEquals(42, ((ImageInputStream) source).read());
            throw failure;
        }

        @Override public ImageReader createReaderInstance(Object extension) {
            throw new AssertionError("Reader creation must follow format detection");
        }

        @Override public String getDescription(Locale locale) {
            return "Image reader probe failure fixture";
        }
    }

    @Test
    void rejectsAnArchiveRootWithoutKeepingItsFileOpen(@TempDir Path directory) throws Exception {
        Path classes = directory.resolve("classes");
        Path packageDirectory = copyClasspathAnchor(classes);
        Path archive = directory.resolve("root resources.jar");
        writeClasspathArchive(classes, packageDirectory, archive, ZipEntry.DEFLATED);
        URL root = URI.create("jar:" + archive.toUri() + "!/").toURL();

        try (var loader = new URLClassLoader(new URL[]{archive.toUri().toURL()},
                ClassLoader.getPlatformClassLoader()) {
            @Override
            public URL getResource(String name) {
                return name.endsWith("/archive-root.png") ? root : super.getResource(name);
            }
        }) {
            Class<?> anchor = loader.loadClass(ClasspathAnchor.class.getName());
            assertEquals(root, anchor.getResource("archive-root.png"));
            assertThrows(IOException.class, () -> ImageDecoding.readResource(anchor, "archive-root.png"));
        }

        Files.move(archive, directory.resolve("released root resources.jar"));
    }

    private static void writeClasspathArchive(Path classes, Path packageDirectory, Path archive, int method)
            throws IOException {
        try (var output = new JarOutputStream(Files.newOutputStream(archive));
             var contents = Files.list(packageDirectory)) {
            for (Path input : contents.toList()) {
                var entry = new JarEntry(classes.relativize(input).toString().replace('\\', '/'));
                byte[] bytes = Files.readAllBytes(input);
                entry.setMethod(method);
                if (method == ZipEntry.STORED) {
                    var checksum = new CRC32();
                    checksum.update(bytes);
                    entry.setSize(bytes.length);
                    entry.setCrc(checksum.getValue());
                }
                output.putNextEntry(entry);
                output.write(bytes);
                output.closeEntry();
            }
        }
    }

    @Test
    void classpathDecodeReportsTheDamagedImageAndCanRetry(@TempDir Path directory) throws Exception {
        Path packageDirectory = copyClasspathAnchor(directory);
        writePicture(packageDirectory.resolve("first.png"));
        Path damaged = packageDirectory.resolve("damaged.png");
        int[] pixels = writePicture(damaged);
        byte[] encoded = Files.readAllBytes(damaged);
        Files.write(damaged, Arrays.copyOf(encoded, 40));

        try (var loader = new URLClassLoader(new URL[]{directory.toUri().toURL()},
                ClassLoader.getPlatformClassLoader())) {
            var anchor = loader.loadClass(ClasspathAnchor.class.getName());
            var failure = assertThrows(IIOException.class, () -> ImageDecoding.readResource(anchor, "damaged.png"));
            assertTrue(failure.getMessage().contains("damaged.png"));
            var cause = assertInstanceOf(IIOException.class, failure.getCause());
            assertTrue(failure.getMessage().contains(cause.getMessage()));

            var names = List.of("first.png", "damaged.png");
            var batchFailure = assertThrows(IIOException.class, () -> ImageDecoding.readResources(anchor, names));
            assertTrue(batchFailure.getMessage().contains("damaged.png"));
            assertInstanceOf(IIOException.class, batchFailure.getCause());

            Files.write(damaged, encoded);
            var images = ImageDecoding.readResources(anchor, names);
            assertEquals(names, List.copyOf(images.keySet()));
            assertArrayEquals(pixels, images.get("damaged.png").getRGB(0, 0, 2, 1, null, 0, 2));
        }
    }

    @Test
    void batchDecodesClasspathImagesInOrderAndCanBeRetriedAfterFailure(@TempDir Path directory) throws Exception {
        Path packageDirectory = copyClasspathAnchor(directory);
        int[] pixels = writePicture(packageDirectory.resolve("first.png"));
        writePicture(packageDirectory.resolve("second.png"));
        Files.writeString(packageDirectory.resolve("unknown.png"), "not an image");

        try (var loader = new URLClassLoader(new URL[]{directory.toUri().toURL()}, ClassLoader.getPlatformClassLoader())) {
            Class<?> anchor = loader.loadClass(ClasspathAnchor.class.getName());
            String absolute = "/" + anchor.getPackageName().replace('.', '/') + "/second.png";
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

    @Test
    void interruptedBatchCallerDoesNotLookUpImages(@TempDir Path directory) throws Exception {
        Path packageDirectory = copyClasspathAnchor(directory);
        writePicture(packageDirectory.resolve("first.png"));
        writePicture(packageDirectory.resolve("second.png"));
        var lookedUpImage = new AtomicBoolean();
        try (var loader = new URLClassLoader(new URL[]{directory.toUri().toURL()},
                ClassLoader.getPlatformClassLoader()) {
            @Override public URL getResource(String name) {
                if (name.endsWith(".png")) lookedUpImage.set(true);
                return super.getResource(name);
            }
        }) {
            var anchor = loader.loadClass(ClasspathAnchor.class.getName());
            for (var names : List.of(List.of("first.png"), List.of("first.png", "second.png"))) {
                try {
                    Thread.currentThread().interrupt();
                    assertThrows(InterruptedIOException.class, () -> ImageDecoding.readResources(anchor, names));
                    assertTrue(Thread.currentThread().isInterrupted());
                    assertFalse(lookedUpImage.get());
                } finally {
                    Thread.interrupted();
                }
            }
            assertEquals(List.of("first.png", "second.png"),
                    List.copyOf(ImageDecoding.readResources(anchor, List.of("first.png", "second.png")).keySet()));
        }
    }

    @Test
    void serialBatchStopsAfterTheCallingThreadIsInterruptedDuringDecode(@TempDir Path directory) throws Exception {
        Path packageDirectory = copyClasspathAnchor(directory);
        writePicture(packageDirectory.resolve("first.png"));
        writePicture(packageDirectory.resolve("second.png"));
        var lookups = new ArrayList<String>();
        try (var loader = new URLClassLoader(new URL[]{directory.toUri().toURL()},
                ClassLoader.getPlatformClassLoader()) {
            @Override public URL getResource(String name) {
                URL resource = super.getResource(name);
                if (name.endsWith(".png")) lookups.add(name);
                if (name.endsWith("/first.png")) Thread.currentThread().interrupt();
                return resource;
            }
        }) {
            var anchor = loader.loadClass(ClasspathAnchor.class.getName());
            var names = Runtime.getRuntime().availableProcessors() == 1
                    ? List.of("first.png", "second.png") : List.of("first.png");
            try {
                assertThrows(InterruptedIOException.class, () -> ImageDecoding.readResources(anchor, names));
                assertTrue(Thread.currentThread().isInterrupted());
            } finally {
                Thread.interrupted();
            }
            assertEquals(1, lookups.size());
            assertTrue(lookups.get(0).endsWith("/first.png"));
        }
    }

    @Test
    void aCompletedImageDecodeDoesNotInterruptTheNextDecodeOnItsWorker(@TempDir Path directory) throws Exception {
        assumeTrue(Runtime.getRuntime().availableProcessors() >= 2);
        Path picture = copyClasspathAnchor(directory).resolve("picture.png");
        int[] pixels = writePicture(picture);
        byte[] png = Files.readAllBytes(picture);
        var fixture = new URL(null, "fixture:/picture.png", new URLStreamHandler() {
            @Override
            protected URLConnection openConnection(URL url) {
                return new URLConnection(url) {
                    @Override public void connect() { }
                    @Override public long getContentLengthLong() { return png.length; }
                    @Override public InputStream getInputStream() {
                        assertFalse(Thread.currentThread().isInterrupted());
                        return new ByteArrayInputStream(png) {
                            @Override public void close() {
                                Thread.currentThread().interrupt();
                            }
                        };
                    }
                };
            }
        });
        try (var loader = new URLClassLoader(new URL[]{directory.toUri().toURL()},
                ClassLoader.getPlatformClassLoader()) {
            @Override public URL getResource(String name) {
                return name.endsWith(".png") ? fixture : super.getResource(name);
            }
        }) {
            var anchor = loader.loadClass(ClasspathAnchor.class.getName());
            var names = List.of("first.png", "second.png", "third.png", "fourth.png");
            var images = ImageDecoding.readResources(anchor, names);
            assertEquals(names, List.copyOf(images.keySet()));
            for (var image : images.values()) {
                assertArrayEquals(pixels, image.getRGB(0, 0, 2, 1, null, 0, 2));
            }
        }
    }

    @Test
    void batchFailureInterruptsAndClosesAnEarlierBlockedResource(@TempDir Path directory) throws Exception {
        assumeTrue(Runtime.getRuntime().availableProcessors() >= 2);
        copyClasspathAnchor(directory);
        var reading = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        var missing = new CountDownLatch(1);
        var closed = new CountDownLatch(1);
        var blocked = new URL(null, "fixture:/blocked.png", new URLStreamHandler() {
            @Override
            protected URLConnection openConnection(URL url) {
                return new URLConnection(url) {
                    @Override public void connect() { }
                    @Override public long getContentLengthLong() { return 8; }
                    @Override public InputStream getInputStream() {
                        return new InputStream() {
                            @Override public int read() throws IOException {
                                reading.countDown();
                                try {
                                    release.await();
                                    return -1;
                                } catch (InterruptedException interrupted) {
                                    Thread.currentThread().interrupt();
                                    throw new InterruptedIOException("Image read interrupted");
                                }
                            }

                            @Override public void close() {
                                closed.countDown();
                            }
                        };
                    }
                };
            }
        });
        var caller = Executors.newSingleThreadExecutor();
        try (var loader = new URLClassLoader(new URL[]{directory.toUri().toURL()},
                ClassLoader.getPlatformClassLoader()) {
            @Override public URL getResource(String name) {
                if (name.endsWith("/blocked.png")) return blocked;
                if (name.endsWith("/missing.png")) {
                    try {
                        assertTrue(reading.await(5, TimeUnit.SECONDS));
                        missing.countDown();
                    } catch (InterruptedException interrupted) {
                        Thread.currentThread().interrupt();
                        throw new AssertionError(interrupted);
                    }
                    return null;
                }
                return super.getResource(name);
            }
        }) {
            Class<?> anchor = loader.loadClass(ClasspathAnchor.class.getName());
            var batch = caller.submit(() -> ImageDecoding.readResources(anchor, List.of("blocked.png", "missing.png")));
            assertTrue(missing.await(5, TimeUnit.SECONDS));
            var failure = assertThrows(ExecutionException.class, () -> batch.get(3, TimeUnit.SECONDS));
            assertEquals("missing.png", assertInstanceOf(FileNotFoundException.class, failure.getCause()).getMessage());
            assertTrue(closed.await(5, TimeUnit.SECONDS), "Cancellation must close the blocked input");
        } finally {
            release.countDown();
            caller.shutdownNow();
        }
    }

    private static Path copyClasspathAnchor(Path directory) throws IOException {
        Class<?> source = ClasspathAnchor.class;
        Path packageDirectory = Files.createDirectories(directory.resolve(source.getPackageName().replace('.', '/')));
        String classFile = source.getName().substring(source.getPackageName().length() + 1) + ".class";
        try (var bytes = source.getResourceAsStream(classFile)) {
            Files.copy(bytes, packageDirectory.resolve(classFile));
        }
        return packageDirectory;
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
