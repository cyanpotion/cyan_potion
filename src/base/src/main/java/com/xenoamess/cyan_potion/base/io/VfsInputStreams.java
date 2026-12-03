package com.xenoamess.cyan_potion.base.io;

import org.apache.commons.vfs2.FileContent;
import org.apache.commons.vfs2.FileObject;
import org.apache.commons.vfs2.FileSystem;
import org.apache.commons.vfs2.FileSystemException;
import org.apache.commons.vfs2.provider.zip.ZipFileSystem;

import java.io.InputStream;

/** Opens streams for virtual file system resources. */
public final class VfsInputStreams {
    private VfsInputStreams() {
    }

    /**
     * Opens a resource for reading. The caller owns the returned stream.
     *
     * @param file the resource file to open
     * @return the open input stream
     * @throws FileSystemException if the provider cannot open the content
     */
    public static InputStream open(FileObject file) throws FileSystemException {
        return open(file.getContent(), file.getFileSystem());
    }

    /**
     * Opens previously obtained content for reading. The caller owns the returned stream.
     *
     * @param content the resource content to open
     * @param fileSystem the file system containing the resource
     * @return the open input stream
     * @throws FileSystemException if the provider cannot open the content
     */
    public static InputStream open(FileContent content, FileSystem fileSystem) throws FileSystemException {
        if (fileSystem instanceof ZipFileSystem) {
            // VFS uses this monitor when detaching files. Hold it until the provider counts the stream as open.
            synchronized (fileSystem) {
                return content.getInputStream();
            }
        }
        return content.getInputStream();
    }
}
