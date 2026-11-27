/*
 * MIT License
 *
 * Copyright (c) 2019 ArtemisHD
 *
 * Permission is hereby granted, free of charge, to any person obtaining a copy
 * of this software and associated documentation files (the "Software"), to deal
 * in the Software without restriction, including without limitation the rights
 * to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
 * copies of the Software, and to permit persons to whom the Software is
 * furnished to do so, subject to the following conditions:
 *
 * The above copyright notice and this permission notice shall be included in all
 * copies or substantial portions of the Software.
 *
 * THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
 * IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
 * FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
 * AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
 * LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
 * OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
 * SOFTWARE.
 */

/*
URL:http://discourse.glfw.org/t/set-window-icon-in-lwjgl-3-1/863/4
Its done and its working,
thanks for helping me out,
I am posting my full code for others to freely use.
This work is licensed under MIT.
ArtemisHD Feb '172

----------

I improved it and it looks better now.
(in my own opinion).
MIT also.
Fell free to use.
XenoAmess 2018/01/29

*/

package com.xenoamess.cyan_potion.base.modified_sources.code_pieces.ArtemisHD;

import com.xenoamess.commons.io.FileObjectUtilsx;
import org.apache.commons.vfs2.FileObject;
import org.lwjgl.glfw.GLFWImage;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;

import java.io.Closeable;
import java.nio.ByteBuffer;
import java.nio.IntBuffer;

import static org.lwjgl.glfw.GLFW.glfwSetWindowIcon;
import static org.lwjgl.stb.STBImage.stbi_failure_reason;
import static org.lwjgl.stb.STBImage.stbi_image_free;
import static org.lwjgl.stb.STBImage.stbi_load_from_memory;

/**
 * <p>ImageParser class.</p>
 *
 * @author ArtemisHD
 * @author XenoAmess
 * @version 0.162.3
 */
public class ImageParser implements Closeable {
    private ByteBuffer image;
    private int width;
    private int height;

    private ImageParser(int width, int height, ByteBuffer image) {
        this.setImage(image);
        this.setHeight(height);
        this.setWidth(width);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public void close() {
        ByteBuffer pixels = this.image;
        this.image = null;
        if (pixels != null) {
            stbi_image_free(pixels.duplicate().clear());
        }
    }

    /**
     * Loads an image as four-channel RGBA pixels.
     *
     * @param fileObject fileObject
     * @return the decoded image, which the caller must close
     * @throws IllegalArgumentException if the image cannot be decoded
     */
    public static ImageParser loadImage(FileObject fileObject) {
        ByteBuffer encoded = FileObjectUtilsx.loadBuffer(fileObject, false);
        if (encoded == null || !encoded.hasRemaining()) {
            throw new IllegalArgumentException("No image data in " + fileObject);
        }

        try (MemoryStack stack = MemoryStack.stackPush()) {
            IntBuffer w = stack.mallocInt(1);
            IntBuffer h = stack.mallocInt(1);
            IntBuffer channels = stack.mallocInt(1);
            ByteBuffer pixels = stbi_load_from_memory(encoded, w, h, channels, 4);
            if (pixels == null) {
                throw new IllegalArgumentException("Could not decode image " + fileObject + ": "
                        + stbi_failure_reason());
            }
            return new ImageParser(w.get(0), h.get(0), pixels);
        }
    }

    /**
     * Loads a standalone GLFW image with its pixels stored in the same allocation.
     *
     * @param fileObject fileObject
     * @return the GLFW image, which the caller must close to release both the struct and pixels
     */
    public static GLFWImage getGLFWImage(FileObject fileObject) {
        try (ImageParser decoded = loadImage(fileObject)) {
            ByteBuffer pixels = decoded.getImage();
            ByteBuffer storage = MemoryUtil.memAlloc(Math.addExact(GLFWImage.SIZEOF, pixels.remaining()));
            try {
                ByteBuffer copy = storage.slice(GLFWImage.SIZEOF, pixels.remaining());
                copy.put(pixels.duplicate()).flip();
                return GLFWImage.create(MemoryUtil.memAddress(storage))
                        .set(decoded.getWidth(), decoded.getHeight(), copy);
            } catch (RuntimeException | Error failure) {
                MemoryUtil.memFree(storage);
                throw failure;
            }
        }
    }

    /**
     * <p>setWindowIcon.</p>
     *
     * @param window     a long.
     * @param fileObject fileObject
     */
    public static void setWindowIcon(long window, FileObject fileObject) {
        try (ImageParser decoded = loadImage(fileObject); MemoryStack stack = MemoryStack.stackPush()) {
            GLFWImage.Buffer icon = GLFWImage.malloc(1, stack);
            icon.width(decoded.getWidth()).height(decoded.getHeight()).pixels(decoded.getImage());
            glfwSetWindowIcon(window, icon);
        }
    }

    /**
     * <p>Getter for the field <code>image</code>.</p>
     *
     * @return return
     */
    public ByteBuffer getImage() {
        return image;
    }

    /**
     * <p>Setter for the field <code>image</code>.</p>
     *
     * @param image image
     */
    public void setImage(ByteBuffer image) {
        this.image = image;
    }

    /**
     * <p>Getter for the field <code>width</code>.</p>
     *
     * @return a int.
     */
    public int getWidth() {
        return width;
    }

    /**
     * <p>Setter for the field <code>width</code>.</p>
     *
     * @param width a int.
     */
    public void setWidth(int width) {
        this.width = width;
    }

    /**
     * <p>Getter for the field <code>height</code>.</p>
     *
     * @return a int.
     */
    public int getHeight() {
        return height;
    }

    /**
     * <p>Setter for the field <code>height</code>.</p>
     *
     * @param height a int.
     */
    public void setHeight(int height) {
        this.height = height;
    }
}
