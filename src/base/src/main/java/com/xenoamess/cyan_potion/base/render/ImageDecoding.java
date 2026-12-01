package com.xenoamess.cyan_potion.base.render;

import org.apache.commons.vfs2.FileContent;
import org.apache.commons.vfs2.FileSystemException;

import javax.imageio.ImageIO;
import javax.imageio.stream.MemoryCacheImageInputStream;
import java.awt.image.BufferedImage;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;

/** Decodes image assets using the installed ImageIO readers. */
public final class ImageDecoding {
    private static final long MAX_MEMORY_CACHE_BYTES = 4L * 1024 * 1024;

    private ImageDecoding() {
    }

    /**
     * Decodes an image using the anchor's resource lookup rules. Resources up to 4 MiB of
     * known encoded length use a per-image memory cache. Other sizes use the configured ImageIO cache.
     *
     * @param anchor the class used to resolve the resource
     * @param resourceName the resource name, absolute or relative to the anchor
     * @return the decoded image, or {@code null} if no reader recognizes the format
     * @throws IOException if the resource is unavailable or decoding fails
     */
    public static BufferedImage readResource(Class<?> anchor, String resourceName) throws IOException {
        var resource = anchor.getResource(resourceName);
        if (resource == null) {
            throw new FileNotFoundException(resourceName);
        }
        var connection = resource.openConnection();
        try (var input = connection.getInputStream()) {
            return read(input, connection.getContentLengthLong());
        }
    }

    static BufferedImage read(FileContent content) throws IOException {
        long size = -1;
        if ("file".equals(content.getFile().getName().getScheme())) {
            try {
                size = content.getSize();
            } catch (FileSystemException unavailable) {
                // A provider may allow reading the stream without reporting its size.
            }
        }
        try (var input = content.getInputStream()) {
            return read(input, size);
        }
    }

    private static BufferedImage read(InputStream input, long size) throws IOException {
        if (size < 0 || size > MAX_MEMORY_CACHE_BYTES) {
            return ImageIO.read(input);
        }
        try (var memory = new ImageInput(input)) {
            return ImageIO.read(memory);
        }
    }

    // ImageIO closes recognized streams. The caller still owns cleanup for unsupported formats.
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
}
