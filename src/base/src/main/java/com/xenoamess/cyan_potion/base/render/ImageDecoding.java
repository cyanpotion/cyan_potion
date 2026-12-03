package com.xenoamess.cyan_potion.base.render;

import com.xenoamess.cyan_potion.base.io.VfsInputStreams;

import org.apache.commons.vfs2.Capability;
import org.apache.commons.vfs2.FileContent;
import org.apache.commons.vfs2.FileSystemException;
import org.apache.commons.vfs2.RandomAccessContent;
import org.apache.commons.vfs2.provider.zip.ZipFileSystem;
import org.apache.commons.vfs2.util.RandomAccessMode;

import javax.imageio.IIOException;
import javax.imageio.ImageIO;
import javax.imageio.ImageReadParam;
import javax.imageio.ImageReader;
import javax.imageio.spi.IIORegistry;
import javax.imageio.spi.ImageInputStreamSpi;
import javax.imageio.spi.ImageReaderSpi;
import javax.imageio.stream.FileImageInputStream;
import javax.imageio.stream.ImageInputStream;
import javax.imageio.stream.ImageInputStreamImpl;
import javax.imageio.stream.MemoryCacheImageInputStream;
import java.awt.Dimension;
import java.awt.Rectangle;
import java.awt.image.BufferedImage;
import java.awt.image.Raster;
import java.io.BufferedInputStream;
import java.io.File;
import java.io.FilterInputStream;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;
import java.io.InterruptedIOException;
import java.net.JarURLConnection;
import java.net.URISyntaxException;
import java.net.URLConnection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReferenceArray;
import java.util.function.BiFunction;
import java.util.zip.ZipEntry;

/** Decodes image assets using the installed ImageIO readers. */
public final class ImageDecoding {
    private static final long MAX_MEMORY_CACHE_BYTES = 4L * 1024 * 1024;
    private static final int MIN_SEEKABLE_FILE_BYTES = 128 * 1024;
    private static final int ARCHIVE_READ_BUFFER_BYTES = 64 * 1024;
    private static final int HEADER_READ_BUFFER_BYTES = 512;
    private static final int PNG_BIT_DEPTH_OFFSET = 24;
    private static final int PNG_INTERLACE_OFFSET = 28;
    private static final int PNG_RGB = 2;
    private static final int PNG_RGBA = 6;
    private static final int BATCH_WORKERS = 2;
    private static final int BATCH_STALL_SECONDS = 5;
    private static final boolean BATCH_DIAGNOSTICS = Boolean.getBoolean("cyanPotion.imageDecodeDiagnostics");

    private ImageDecoding() {
    }

    /**
     * Decodes an image using the anchor's resource lookup rules. Resources up to 4 MiB of
     * known encoded length use a per-image memory cache. For standard local files of at least
     * 128 KiB within this limit, JDK readers decode through a seekable buffer on the same file.
     * With disk caching enabled, larger
     * local files opened by the JDK's file handler serve as the seekable input and larger
     * JAR entries use a disk cache with 64 KiB blocks. Uncompressed entries in local JARs
     * may buffer reads from the archive. Other resources use ImageIO's configured cache.
     * The JAR cache and the JDK's stream cache can use the JVM's temporary directory
     * when the configured directory is unavailable.
     *
     * @param anchor the class used to resolve the resource
     * @param resourceName the resource name, absolute or relative to the anchor
     * @return the decoded image, or {@code null} if no reader recognizes the format
     * @throws FileNotFoundException if the resource is missing
     * @throws InterruptedIOException if reading the resource is interrupted
     * @throws IOException if reading or decoding fails, with the resource name and original cause
     */
    public static BufferedImage readResource(Class<?> anchor, String resourceName) throws IOException {
        var resource = anchor.getResource(resourceName);
        if (resource == null) {
            throw new FileNotFoundException(resourceName);
        }
        try {
            return readClasspathConnection(resource.openConnection(), resourceName);
        } catch (FileNotFoundException | InterruptedIOException failure) {
            throw failure;
        } catch (IOException failure) {
            throw new IIOException("Cannot read classpath image " + resourceName + " (" + failure + ")", failure);
        }
    }

    private static BufferedImage readClasspathConnection(URLConnection connection, String resourceName)
            throws IOException {
        if (connection instanceof JarURLConnection jar) {
            return readResourceArchive(jar, resourceName);
        }
        var file = localResourceFile(connection);
        long fileLength = file == null ? -1 : file.length();
        if (fileLength >= MIN_SEEKABLE_FILE_BYTES && fileLength <= MAX_MEMORY_CACHE_BYTES && file.isFile()) {
            return readSeekableLocalResource(file);
        }
        if (file != null && fileLength > MAX_MEMORY_CACHE_BYTES && ImageIO.getUseCache()) {
            // The selected ImageIO provider owns the only input opened for this file.
            if (!file.canRead()) throw new IIOException("Can't read input file!");
            var imageInput = ImageIO.createImageInputStream(file);
            return readOwnedImageInput(imageInput,
                    imageInput != null && imageInput.getClass() == FileImageInputStream.class
                            ? (FileImageInputStream) imageInput : null, null, ImageDecoding::readWholeImage);
        }
        try (var input = connection.getInputStream()) {
            // The standard file connection uses the file length and also initializes unused headers.
            long size = file == null ? connection.getContentLengthLong() : fileLength;
            return read(input, size);
        }
    }

    private static BufferedImage readSeekableLocalResource(File file) throws IOException {
        try (var source = new FileImageInputStream(file)) {
            var input = new BufferedInputStream(new InputStream() {
                @Override public int read() throws IOException {
                    return source.read();
                }
                @Override public int read(byte[] bytes, int offset, int length) throws IOException {
                    return source.read(bytes, offset, length);
                }
            });
            long openedLength = source.length();
            if (openedLength < 0 || openedLength > MAX_MEMORY_CACHE_BYTES) return read(input, openedLength);
            // Reader detection and any custom reader use the usual memory image input.
            var tracked = new ImageSource(input);
            return readOwnedImageInput(new ImageInput(tracked), source, tracked, ImageDecoding::readWholeImage);
        }
    }

    /**
     * Decodes a set of required classpath images using at most two workers. Names are resolved
     * as in {@link #readResource(Class, String)}, and the result keeps the first occurrence of each name in
     * input order. Single-image batches and single-processor JVMs decode on the caller thread.
     * The workers claim the next image after finishing their current decode.
     * An observed decode failure ends the batch and requests interruption of outstanding workers.
     * Interrupting the caller cancels a nonempty batch and preserves the caller's interrupt status.
     *
     * @param anchor the class used to resolve the resources
     * @param resourceNames the resource names, absolute or relative to the anchor
     * @return the decoded images indexed by their resource names
     * @throws IOException if a resource is missing, has no reader, or cannot be decoded
     * @throws InterruptedIOException if the caller is interrupted
     */
    public static Map<String, BufferedImage> readResources(Class<?> anchor, List<String> resourceNames)
            throws IOException {
        Objects.requireNonNull(anchor);
        var names = List.copyOf(new LinkedHashSet<>(resourceNames));
        var images = new LinkedHashMap<String, BufferedImage>();
        if (names.isEmpty()) return images;
        checkBatchInterrupted();
        if (names.size() < BATCH_WORKERS || Runtime.getRuntime().availableProcessors() < BATCH_WORKERS) {
            for (String name : names) {
                images.put(name, readRequiredResource(anchor, name));
                checkBatchInterrupted();
            }
            return images;
        }

        var decoded = new BufferedImage[names.size()];
        var remaining = new AtomicInteger(names.size());
        var completion = new CompletableFuture<Void>();
        var activeReaders = BATCH_DIAGNOSTICS ? new AtomicReferenceArray<Thread>(names.size()) : null;
        var executor = Executors.newFixedThreadPool(BATCH_WORKERS, task -> {
            Thread worker = new Thread(task, "image-decoder");
            worker.setDaemon(true);
            return worker;
        });
        try {
            var next = new AtomicInteger();
            Runnable decode = () -> {
                for (int index = next.getAndIncrement(); index < names.size(); index = next.getAndIncrement()) {
                    // A completed decode may leave an interrupt set. Clear it before checking batch cancellation.
                    Thread.interrupted();
                    if (completion.isDone()) return;
                    if (activeReaders != null) activeReaders.set(index, Thread.currentThread());
                    try {
                        decoded[index] = readRequiredResource(anchor, names.get(index));
                        if (remaining.decrementAndGet() == 0) {
                            completion.complete(null);
                        }
                    } catch (Throwable failure) {
                        completion.completeExceptionally(failure);
                    } finally {
                        if (activeReaders != null) activeReaders.set(index, null);
                    }
                }
            };
            for (int worker = 0; worker < BATCH_WORKERS && !completion.isDone(); worker++) {
                executor.execute(decode);
            }
            if (activeReaders == null) {
                completion.get();
            } else {
                awaitBatchWithDiagnostics(completion, names, activeReaders);
            }
            checkBatchInterrupted();
            for (int i = 0; i < names.size(); i++) {
                images.put(names.get(i), decoded[i]);
            }
            return images;
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            var failure = new InterruptedIOException("Interrupted while decoding classpath images");
            failure.initCause(interrupted);
            throw failure;
        } catch (ExecutionException failed) {
            Throwable failure = failed.getCause();
            if (failure instanceof IOException io) throw io;
            if (failure instanceof RuntimeException runtime) throw runtime;
            if (failure instanceof Error error) throw error;
            throw new IOException("Could not decode classpath images", failure);
        } finally {
            completion.cancel(false);
            executor.shutdownNow();
        }
    }

    private static void checkBatchInterrupted() throws InterruptedIOException {
        if (Thread.currentThread().isInterrupted()) {
            throw new InterruptedIOException("Interrupted while decoding classpath images");
        }
    }

    private static void awaitBatchWithDiagnostics(CompletableFuture<Void> completion, List<String> names,
                                                  AtomicReferenceArray<Thread> activeReaders)
            throws InterruptedException, ExecutionException {
        try {
            completion.get(BATCH_STALL_SECONDS, TimeUnit.SECONDS);
        } catch (TimeoutException slow) {
            if (!completion.isDone()) {
                logSlowBatch(names, activeReaders);
            }
            completion.get();
        }
    }

    private static void logSlowBatch(List<String> names, AtomicReferenceArray<Thread> activeReaders) {
        var logger = System.getLogger(ImageDecoding.class.getName());
        if (!logger.isLoggable(System.Logger.Level.WARNING)) return;
        for (int i = 0; i < names.size(); i++) {
            Thread worker = activeReaders.get(i);
            if (worker == null) continue;
            String message = "Image decode batch is still waiting after " + BATCH_STALL_SECONDS
                    + " seconds. Active resource " + names.get(i) + " on " + worker.getName();
            StackTraceElement[] stack;
            try {
                stack = worker.getStackTrace();
            } catch (SecurityException unavailable) {
                logger.log(System.Logger.Level.WARNING, message);
                continue;
            }
            if (activeReaders.get(i) != worker || stack.length == 0) continue;
            var diagnostic = new Throwable("Image decoder stack");
            diagnostic.setStackTrace(stack);
            logger.log(System.Logger.Level.WARNING, message, diagnostic);
        }
    }

    private static BufferedImage readRequiredResource(Class<?> anchor, String name) throws IOException {
        BufferedImage image = readResource(anchor, name);
        if (image == null) {
            throw new IOException("No image reader recognized " + name);
        }
        return image;
    }

    private static BufferedImage readResourceArchive(JarURLConnection archive, String name) throws IOException {
        boolean local = "file".equals(archive.getJarFileURL().getProtocol());
        if (local) {
            if (archive.getEntryName() == null) {
                throw new IOException("No JAR entry for image resource " + name);
            }
            // Closing an uncached entry stream also closes its archive handle.
            archive.setUseCaches(false);
        }
        try (var input = archive.getInputStream()) {
            long size = archive.getContentLengthLong();
            if (local && size >= ARCHIVE_READ_BUFFER_BYTES && size <= MAX_MEMORY_CACHE_BYTES
                    && archive.getClass().getModule() == JarURLConnection.class.getModule()
                    && archive.getJarEntry().getMethod() == ZipEntry.STORED) {
                // Stored entries have no inflater to batch the image reader's small reads.
                return read(new BufferedInputStream(input, ARCHIVE_READ_BUFFER_BYTES), size);
            }
            return readArchive(input, size, ImageDecoding::readWholeImage);
        }
    }

    private static <T> T readArchive(InputStream input, long size, ImageRead<T> decode) throws IOException {
        if (size <= MAX_MEMORY_CACHE_BYTES || !ImageIO.getUseCache()) return read(input, size, decode);
        // Installed readers can require the input created by the stock or a custom stream provider.
        if (hasCustomImageReaders() || !isDefaultStreamCacheProvider(firstStreamCacheProvider(input))) {
            return read(input, size, decode);
        }
        var directory = ImageIO.getCacheDirectory();
        BufferedDiskImageInput cache;
        try {
            cache = new BufferedDiskImageInput(input, directory);
        } catch (IOException | SecurityException unavailable) {
            if (directory == null) return readWithConfiguredStreamCache(input, decode);
            try {
                cache = new BufferedDiskImageInput(input, null);
            } catch (IOException | SecurityException fallbackUnavailable) {
                unavailable.addSuppressed(fallbackUnavailable);
                throw unavailable;
            }
        }
        return readOwnedImageInput(cache, decode);
    }

    private static File localResourceFile(URLConnection connection) {
        var resource = connection.getURL();
        // A resource loader can attach a custom handler even to a file URL.
        if (!"file".equals(resource.getProtocol())
                || connection.getClass().getModule() != URLConnection.class.getModule()) return null;
        try {
            return new File(resource.toURI());
        } catch (URISyntaxException | IllegalArgumentException unsupported) {
            // Class loaders may return file URLs that only their connection can open.
            return null;
        }
    }

    /**
     * Decodes a VFS image and releases the input opened for the read.
     * With the JDK's standard ImageIO providers, eligible local files use a bounded seek buffer.
     *
     * @param content the file content supplied by the caller
     * @return the decoded image, or {@code null} if no reader recognizes the format
     * @throws IOException if the file cannot be read or decoded
     */
    public static BufferedImage read(FileContent content) throws IOException {
        return read(content, ImageDecoding::readWholeImage, false);
    }

    /**
     * Reads dimensions after checking that the selected reader can decode the image's pixel data.
     * For ordinary noninterlaced eight-bit RGB and RGBA PNGs, the JDK reader decodes every source row
     * while keeping just one column. Other formats and custom providers use their normal image read.
     *
     * @param content the file content supplied by the caller
     * @return the validated dimensions, or {@code null} if no reader recognizes the format
     * @throws IOException if the input cannot be read or decoded
     */
    public static Dimension readValidatedSize(FileContent content) throws IOException {
        return read(content, ImageDecoding::readDecodedSize, true);
    }

    private static <T> T read(FileContent content, ImageRead<T> decode, boolean validation) throws IOException {
        var access = supportsBufferedLocalRead(content) ? openRandomAccess(content) : null;
        if (access == null) return readStream(content, decode, validation);
        try (access) {
            return readOwnedImageInput(new LocalImageInput(access), decode);
        }
    }

    /**
     * Reads the first image's dimensions without decoding its pixels.
     *
     * @param content the file content supplied by the caller
     * @return the image dimensions, or {@code null} if no reader recognizes the format
     * @throws IOException if the input or dimensions cannot be read
     */
    public static Dimension readSize(FileContent content) throws IOException {
        // Third-party readers can depend on the stream type during format detection.
        var access = supportsLocalRandomAccess(content) && !hasCustomImageReaders()
                ? openRandomAccess(content) : null;
        if (access != null) {
            try (access; var input = new LocalImageInput(access, HEADER_READ_BUFFER_BYTES)) {
                return readSize(input, null);
            }
        }
        try (var source = VfsInputStreams.open(content, content.getFile().getFileSystem())) {
            var tracked = new ImageSource(source);
            try (var input = new MemoryCacheImageInputStream(tracked)) {
                return readSize(input, tracked);
            }
        }
    }

    private static boolean supportsLocalRandomAccess(FileContent content) {
        var file = content.getFile();
        return "file".equals(file.getName().getScheme())
                && file.getFileSystem().hasCapability(Capability.RANDOM_ACCESS_READ);
    }

    private static boolean supportsBufferedLocalRead(FileContent content) {
        return supportsLocalRandomAccess(content) && !hasCustomImageReaders() && hasDefaultLocalStreamProvider();
    }

    private static boolean hasDefaultLocalStreamProvider() {
        var providers = IIORegistry.getDefaultInstance().getServiceProviders(ImageInputStreamSpi.class, true);
        while (providers.hasNext()) {
            var provider = providers.next();
            var type = provider.getInputClass();
            // A VFS stream may be a subclass of InputStream and implement additional interfaces.
            if (type.isAssignableFrom(InputStream.class) || InputStream.class.isAssignableFrom(type)
                    || type.isInterface()) {
                return isDefaultStreamCacheProvider(provider);
            }
        }
        return false;
    }

    private static RandomAccessContent openRandomAccess(FileContent content) {
        try {
            return content.getRandomAccessContent(RandomAccessMode.READ);
        } catch (FileSystemException unavailable) {
            return null;
        }
    }

    private static boolean hasCustomImageReaders() {
        var providers = IIORegistry.getDefaultInstance().getServiceProviders(ImageReaderSpi.class, false);
        while (providers.hasNext()) {
            if (providers.next().getClass().getModule() != ImageIO.class.getModule()) return true;
        }
        return false;
    }

    private static Dimension readSize(ImageInputStream input, ImageSource source) throws IOException {
        var readers = ImageIO.getImageReaders(input);
        if (!readers.hasNext()) {
            checkProbeReadFailure(input, source);
            return null;
        }
        try (var cleanup = new ReaderCleanup()) {
            var reader = cleanup.track(readers.next());
            reader.setInput(input, true, true);
            return new Dimension(reader.getWidth(0), reader.getHeight(0));
        }
    }

    /**
     * Reads one equal-sized grid cell with the JDK's PNG reader. The cell dimensions use integer
     * division, so a trailing partial cell at the right or bottom edge is ignored.
     *
     * @param content the local source file
     * @param columns the number of grid columns
     * @param rows the number of grid rows
     * @param column the zero-based column of the requested cell
     * @param row the zero-based row of the requested cell
     * @return the cell, or {@code null} if the source cannot use regional decoding
     * @throws IOException if the file cannot be read or decoded
     */
    public static BufferedImage readLocalPngCell(FileContent content, int columns, int rows, int column, int row)
            throws IOException {
        Objects.checkIndex(column, columns);
        Objects.checkIndex(row, rows);
        return readLocalPngRegion(content, (imageWidth, imageHeight) -> {
            int width = imageWidth / columns;
            int height = imageHeight / rows;
            return width == 0 || height == 0 ? null : new Rectangle(column * width, row * height, width, height);
        });
    }

    /**
     * Reads a selected region of a local, noninterlaced image with the JDK PNG reader.
     * A possible custom ImageIO provider defers decoding to the whole-image path.
     *
     * @param content the source file
     * @param regionForImage selects a nonempty region within the image width and height, or returns null to decline
     * @return the selected region, or {@code null} if regional decoding is unavailable or declined
     * @throws IOException if the source cannot be read or decoded
     */
    public static BufferedImage readLocalPngRegion(FileContent content,
                                                   BiFunction<Integer, Integer, Rectangle> regionForImage)
            throws IOException {
        Objects.requireNonNull(regionForImage);
        if (!supportsBufferedLocalRead(content)) return null;

        try (var access = content.getRandomAccessContent(RandomAccessMode.READ);
             var input = new LocalImageInput(access)) {
            var readers = ImageIO.getImageReaders(input);
            if (!readers.hasNext()) {
                checkProbeReadFailure(input, null);
                return null;
            }
            try (var cleanup = new ReaderCleanup()) {
                var reader = cleanup.track(readers.next());
                if (!isJdkPngReader(reader)) return null;
                // With interlacing the region might skip entire passes, including their row filters.
                input.seek(PNG_INTERLACE_OFFSET);
                if (input.read() != 0) return null;
                input.seek(0);
                reader.setInput(input, true, true);
                Rectangle region = regionForImage.apply(reader.getWidth(0), reader.getHeight(0));
                if (region == null) return null;
                var parameters = reader.getDefaultReadParam();
                parameters.setSourceRegion(region);
                return reader.read(0, parameters);
            }
        }
    }

    private static <T> T readStream(FileContent content, ImageRead<T> decode, boolean validation)
            throws IOException {
        var file = content.getFile();
        var fileSystem = file.getFileSystem();
        boolean archive = fileSystem instanceof ZipFileSystem;
        long size = -1;
        if (archive || "file".equals(file.getName().getScheme())) {
            try {
                size = content.getSize();
            } catch (FileSystemException unavailable) {
                // A provider may allow reading the stream without reporting its size.
            }
        }
        try (var input = VfsInputStreams.open(content, fileSystem)) {
            if (archive && validation && size >= MIN_SEEKABLE_FILE_BYTES && size <= MAX_MEMORY_CACHE_BYTES
                    && !hasCustomImageReaders() && isDefaultStreamCacheProvider(firstStreamCacheProvider(input))) {
                return readOwnedImageInput(new PooledArchiveImageInput(input), decode);
            }
            return archive ? readArchive(input, size, decode) : read(input, size, decode);
        }
    }

    private static BufferedImage read(InputStream input, long size) throws IOException {
        return read(input, size, ImageDecoding::readWholeImage);
    }

    private static <T> T read(InputStream input, long size, ImageRead<T> decode) throws IOException {
        if (size < 0 || size > MAX_MEMORY_CACHE_BYTES) {
            return readWithConfiguredStreamCache(input, decode);
        }
        var tracked = new ImageSource(input);
        return readOwnedImageInput(new ImageInput(tracked), null, tracked, decode);
    }

    private static <T> T readWithConfiguredStreamCache(InputStream input, ImageRead<T> decode) throws IOException {
        var provider = firstStreamCacheProvider(input);
        if (!isDefaultStreamCacheProvider(provider)) {
            return readOwnedImageInput(ImageIO.createImageInputStream(input), decode);
        }

        // Preserve the selected provider and its input stream type during reader discovery.
        var tracked = new ImageSource(input);
        File directory = ImageIO.getCacheDirectory();
        boolean useCache = ImageIO.getUseCache();
        var cache = useCache && directory != null ? createDefaultStreamCache(provider, tracked, directory)
                : createStreamCacheWithImageIoErrors(provider, tracked, useCache, directory);
        return readOwnedImageInput(cache, null, tracked, decode);
    }

    private static ImageInputStream createStreamCacheWithImageIoErrors(ImageInputStreamSpi provider,
                                                                       InputStream source, boolean useCache,
                                                                       File directory) throws IOException {
        try {
            return provider.createInputStreamInstance(source, useCache, directory);
        } catch (IOException failure) {
            throw new IIOException("Can't create cache file!", failure);
        }
    }

    private static ImageInputStreamSpi firstStreamCacheProvider(InputStream input) {
        var providers = IIORegistry.getDefaultInstance().getServiceProviders(ImageInputStreamSpi.class, true);
        while (providers.hasNext()) {
            var provider = providers.next();
            if (provider.getInputClass().isInstance(input)) return provider;
        }
        return null;
    }

    private static boolean isDefaultStreamCacheProvider(ImageInputStreamSpi provider) {
        return provider != null && provider.getClass().getModule() == ImageIO.class.getModule()
                && provider.getInputClass() == InputStream.class;
    }

    @FunctionalInterface
    private interface ImageRead<T> {
        T read(ImageReader reader, ImageInputStream input, ImageReadParam parameters) throws IOException;
    }

    private static <T> T readOwnedImageInput(ImageInputStream input, ImageRead<T> decode) throws IOException {
        return readOwnedImageInput(input, null, null, decode);
    }

    private static <T> T readOwnedImageInput(ImageInputStream input, FileImageInputStream source,
                                            ImageSource tracked, ImageRead<T> decode) throws IOException {
        if (input == null) throw new IIOException("Can't create an ImageInputStream!");
        // Close the input before disposing the reader, including when discovery or setup fails.
        try (var cleanup = new ReaderCleanup()) {
            boolean decoding = false;
            try (input) {
                var readers = ImageIO.getImageReaders(input);
                if (!readers.hasNext()) {
                    checkProbeReadFailure(input, tracked);
                    return null;
                }
                var reader = cleanup.track(readers.next());
                var parameters = reader.getDefaultReadParam();
                // Discover readers on the original stream. Third-party readers may rely on its concrete type.
                var buffered = source != null && reader.getClass().getModule() == ImageIO.class.getModule()
                        ? new LocalImageInput(input, source) : null;
                try (buffered) {
                    var readerInput = buffered == null ? input : buffered;
                    reader.setInput(readerInput, true, true);
                    decoding = true;
                    return decode.read(reader, readerInput, parameters);
                }
            } catch (RuntimeException failure) {
                if (decoding) throw new IIOException(failure.toString(), failure);
                throw failure;
            }
        }
    }

    private static void checkProbeReadFailure(ImageInputStream input, ImageSource tracked) throws IIOException {
        // ImageIO allows a format probe to decline input by throwing IOException.
        var failure = tracked == null ? null : tracked.readFailure;
        if (failure == null && input instanceof ImageSourceFailure recording) failure = recording.sourceFailure();
        if (failure != null) {
            throw new IIOException("Cannot read the image source during format detection", failure);
        }
    }

    private static Dimension readDecodedSize(ImageReader reader, ImageInputStream input, ImageReadParam parameters)
            throws IOException {
        if (isJdkPngReader(reader) && supportsPngHeaderProbe(input)) {
            int color = nonInterlacedPngColorType8(input);
            if (color == PNG_RGB || color == PNG_RGBA) {
                var size = new Dimension(reader.getWidth(0), reader.getHeight(0));
                // A full-height strip keeps every row in the single PNG pass, including its filter check.
                parameters.setSourceRegion(new Rectangle(0, 0, 1, size.height));
                reader.read(0, parameters);
                return size;
            }
        }
        var image = reader.read(0, parameters);
        return image == null ? null : new Dimension(image.getWidth(), image.getHeight());
    }

    private static BufferedImage readWholeImage(ImageReader reader, ImageInputStream input, ImageReadParam parameters)
            throws IOException {
        if (!isJdkPngReader(reader) || !supportsPngHeaderProbe(input) || nonInterlacedPngColorType8(input) != PNG_RGBA) {
            return reader.read(0, parameters);
        }

        var imageType = reader.getImageTypes(0).next();
        if (imageType.getBufferedImageType() != BufferedImage.TYPE_4BYTE_ABGR) return reader.read(0, parameters);

        int width = reader.getWidth(0);
        int height = reader.getHeight(0);
        var image = imageType.createBufferedImage(width, height);
        var raster = image.getRaster();
        // The PNG reader writes RGBA scanlines directly when both rasters have that band order.
        // Decode into a second view of the same storage, then restore ABGR order with a reusable row.
        var rgba = Raster.createInterleavedRaster(raster.getDataBuffer(), width, height,
                width * 4, 4, new int[]{0, 1, 2, 3}, null);
        parameters.setDestination(new BufferedImage(image.getColorModel(), rgba, image.isAlphaPremultiplied(), null));
        reader.read(0, parameters);
        byte[] row = new byte[width * 4];
        for (int y = 0; y < height; y++) {
            rgba.getDataElements(0, y, width, 1, row);
            raster.setDataElements(0, y, width, 1, row);
        }
        return image;
    }

    private static boolean isJdkPngReader(ImageReader reader) throws IOException {
        return reader.getClass().getModule() == ImageIO.class.getModule()
                && "png".equalsIgnoreCase(reader.getFormatName());
    }

    private static boolean supportsPngHeaderProbe(ImageInputStream input) {
        return input.getClass().getModule() == ImageIO.class.getModule()
                || input instanceof ImageInput || input instanceof LocalImageInput || input instanceof BufferedDiskImageInput
                || input instanceof PooledArchiveImageInput;
    }

    private static int nonInterlacedPngColorType8(ImageInputStream input) throws IOException {
        input.mark();
        try {
            input.skipBytes(PNG_BIT_DEPTH_OFFSET);
            int depth = input.read();
            int color = input.read();
            // The remaining IHDR fields are the compression, filter and interlace methods.
            return depth == 8 && input.read() == 0 && input.read() == 0 && input.read() == 0 ? color : -1;
        } finally {
            input.reset();
        }
    }

    private static final class ReaderCleanup implements AutoCloseable {
        private ImageReader reader;

        ImageReader track(ImageReader selected) {
            reader = selected;
            return selected;
        }

        @Override
        public void close() {
            if (reader != null) reader.dispose();
        }
    }

    private static ImageInputStream createDefaultStreamCache(ImageInputStreamSpi provider, InputStream input,
                                                            File directory) throws IOException {
        // The JDK provider creates the disk cache without reading the source.
        try {
            return provider.createInputStreamInstance(input, true, directory);
        } catch (IOException | IllegalArgumentException | SecurityException unavailable) {
            try {
                return provider.createInputStreamInstance(input, true, null);
            } catch (IOException | IllegalArgumentException | SecurityException fallbackUnavailable) {
                var failure = new IIOException("Cannot create an image input cache", unavailable);
                failure.addSuppressed(fallbackUnavailable);
                throw failure;
            }
        }
    }

    /** Records failures from the source read primitives while leaving ordinary EOF to the reader. */
    private static final class ImageSource extends FilterInputStream {
        private IOException readFailure;

        ImageSource(InputStream source) {
            super(source);
        }

        @Override
        public int read() throws IOException {
            try {
                return in.read();
            } catch (IOException failure) {
                if (readFailure == null) readFailure = failure;
                throw failure;
            }
        }

        @Override
        public int read(byte[] bytes, int offset, int length) throws IOException {
            try {
                return in.read(bytes, offset, length);
            } catch (IOException failure) {
                if (readFailure == null) readFailure = failure;
                throw failure;
            }
        }
    }

    // Guard repeated close calls if an installed reader closes the stream itself.
    private static final class ImageInput extends MemoryCacheImageInputStream {
        private boolean closed;

        ImageInput(InputStream input) {
            super(input);
        }

        @Override
        public void close() throws IOException {
            if (!closed) {
                closed = true;
                super.close();
            }
        }
    }

    @FunctionalInterface
    private interface BlockReader {
        int read(long position, byte[] buffer) throws IOException;
    }

    @FunctionalInterface
    private interface SourceLength {
        long get() throws IOException;
    }

    /** A seekable view with one read buffer. The caller owns the underlying input. */
    private static final class LocalImageInput extends ImageInputStreamImpl implements ImageSourceFailure {
        private static final int MAX_BUFFER_BYTES = 32 * 1024;

        private final BlockReader readBlock;
        private final SourceLength sourceLength;
        private final byte[] buffer;
        private long bufferStart;
        private int bufferedLength;
        private boolean closed;
        private IOException readFailure;

        LocalImageInput(RandomAccessContent access) throws IOException {
            this(access, MAX_BUFFER_BYTES);
        }

        LocalImageInput(RandomAccessContent access, int bufferBytes) throws IOException {
            this(blockReader(access), access::length, bufferBytes);
        }

        LocalImageInput(ImageInputStream input, FileImageInputStream source) throws IOException {
            this((position, bytes) -> {
                source.seek(position);
                return source.read(bytes);
            }, source::length, MAX_BUFFER_BYTES);
            seek(input.getStreamPosition());
            flushBefore(input.getFlushedPosition());
            setBitOffset(input.getBitOffset());
            setByteOrder(input.getByteOrder());
        }

        private LocalImageInput(BlockReader readBlock, SourceLength sourceLength, int bufferBytes) {
            this.readBlock = readBlock;
            this.sourceLength = sourceLength;
            long length = length();
            buffer = new byte[length < 0 ? bufferBytes : (int) Math.min(bufferBytes, Math.max(1, length))];
        }

        private static BlockReader blockReader(RandomAccessContent access) throws IOException {
            var source = access.getInputStream();
            return (position, bytes) -> {
                access.seek(position);
                return source.read(bytes);
            };
        }

        private int bufferedBytes() throws IOException {
            if (streamPos < bufferStart || streamPos - bufferStart >= bufferedLength) {
                bufferStart = streamPos;
                bufferedLength = 0;
                try {
                    bufferedLength = readBlock.read(streamPos, buffer);
                } catch (IOException failure) {
                    if (readFailure == null) readFailure = failure;
                    throw failure;
                }
            }
            return Math.max(0, bufferedLength - (int) (streamPos - bufferStart));
        }

        @Override
        public int read() throws IOException {
            checkClosed();
            bitOffset = 0;
            if (bufferedBytes() == 0) return -1;
            return buffer[(int) (streamPos++ - bufferStart)] & 0xff;
        }

        @Override
        public int read(byte[] bytes, int offset, int length) throws IOException {
            checkClosed();
            Objects.checkFromIndexSize(offset, length, bytes.length);
            bitOffset = 0;
            if (length == 0) return 0;
            int count = Math.min(length, bufferedBytes());
            if (count == 0) return -1;
            System.arraycopy(buffer, (int) (streamPos - bufferStart), bytes, offset, count);
            streamPos += count;
            return count;
        }

        @Override
        public IOException sourceFailure() {
            return readFailure;
        }

        @Override
        public long length() {
            try {
                checkClosed();
                return sourceLength.get();
            } catch (IOException unavailable) {
                return -1;
            }
        }

        @Override
        public void close() throws IOException {
            if (!closed) {
                closed = true;
                super.close();
            }
        }
    }
}
