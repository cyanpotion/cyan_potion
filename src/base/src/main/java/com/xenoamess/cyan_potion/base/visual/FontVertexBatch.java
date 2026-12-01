package com.xenoamess.cyan_potion.base.visual;

import org.lwjgl.stb.STBTTAlignedQuad;
import org.lwjgl.system.MemoryUtil;

import java.nio.ByteBuffer;
import java.nio.FloatBuffer;

import static org.lwjgl.opengl.GL11.GL_QUADS;
import static org.lwjgl.opengl.GL11.GL_T2F_V3F;
import static org.lwjgl.opengl.GL11.GL_TEXTURE_2D;
import static org.lwjgl.opengl.GL11.glBindTexture;
import static org.lwjgl.opengl.GL11.glDrawArrays;
import static org.lwjgl.opengl.GL11.glGetInteger;
import static org.lwjgl.opengl.GL11.glInterleavedArrays;
import static org.lwjgl.opengl.GL11.glTexCoord2f;
import static org.lwjgl.opengl.GL13.GL_CLIENT_ACTIVE_TEXTURE;
import static org.lwjgl.opengl.GL13.GL_TEXTURE0;
import static org.lwjgl.opengl.GL13.glClientActiveTexture;
import static org.lwjgl.opengl.GL15.GL_ARRAY_BUFFER;
import static org.lwjgl.opengl.GL15.GL_ARRAY_BUFFER_BINDING;
import static org.lwjgl.opengl.GL15.GL_STREAM_DRAW;
import static org.lwjgl.opengl.GL15.glBindBuffer;
import static org.lwjgl.opengl.GL15.glBufferData;
import static org.lwjgl.opengl.GL15.glDeleteBuffers;
import static org.lwjgl.opengl.GL15.glGenBuffers;
import static org.lwjgl.opengl.GL30.GL_VERTEX_ARRAY_BINDING;
import static org.lwjgl.opengl.GL30.glBindVertexArray;
import static org.lwjgl.opengl.GL30.glDeleteVertexArrays;
import static org.lwjgl.opengl.GL30.glGenVertexArrays;

/** Reuses a window-owned font's vertex buffer while retaining atlas draw order. */
final class FontVertexBatch {
    static final int MAX_GLYPHS = 1024;
    private static final int VERTICES_PER_GLYPH = 4;
    private static final int FLOATS_PER_VERTEX = 5;
    private static final int BYTES_PER_VERTEX = FLOATS_PER_VERTEX * Float.BYTES;

    private final int vertexArray;
    private final int vertexBuffer;
    private final ByteBuffer glyphStorage;
    final FloatBuffer penX;
    final FloatBuffer penY;
    final STBTTAlignedQuad quad;
    private int[] pages;
    private FloatBuffer vertices;
    private int size;
    private float lastS;
    private float lastT;

    FontVertexBatch(int glyphCapacity) {
        int previousArray = glGetInteger(GL_VERTEX_ARRAY_BINDING);
        int previousBuffer = glGetInteger(GL_ARRAY_BUFFER_BINDING);
        int previousClientTexture = glGetInteger(GL_CLIENT_ACTIVE_TEXTURE);
        pages = new int[glyphCapacity];
        vertices = allocateVertices(glyphCapacity);
        ByteBuffer scratch = null;
        int array = 0;
        int buffer = 0;
        boolean ready = false;
        try {
            scratch = MemoryUtil.memAlloc(2 * Float.BYTES + STBTTAlignedQuad.SIZEOF);
            long address = MemoryUtil.memAddress(scratch);
            penX = MemoryUtil.memFloatBuffer(address, 1);
            penY = MemoryUtil.memFloatBuffer(address + Float.BYTES, 1);
            quad = STBTTAlignedQuad.create(address + 2 * Float.BYTES);
            array = glGenVertexArrays();
            buffer = glGenBuffers();
            if (array == 0 || buffer == 0) {
                throw new IllegalStateException("Cannot create the font vertex batch");
            }
            glBindVertexArray(array);
            glBindBuffer(GL_ARRAY_BUFFER, buffer);
            glClientActiveTexture(GL_TEXTURE0);
            glInterleavedArrays(GL_T2F_V3F, 0, 0L);
            ready = true;
        } finally {
            glBindVertexArray(previousArray);
            glBindBuffer(GL_ARRAY_BUFFER, previousBuffer);
            glClientActiveTexture(previousClientTexture);
            if (!ready) {
                glDeleteVertexArrays(array);
                glDeleteBuffers(buffer);
                MemoryUtil.memFree(scratch);
                MemoryUtil.memFree(vertices);
            }
        }
        vertexArray = array;
        vertexBuffer = buffer;
        glyphStorage = scratch;
    }

    void reset(int glyphCapacity) {
        if (glyphCapacity > pages.length) {
            int capacity = Math.max(glyphCapacity, Math.min(MAX_GLYPHS, pages.length * 2));
            int[] grownPages = new int[capacity];
            FloatBuffer grownVertices = allocateVertices(capacity);
            MemoryUtil.memFree(vertices);
            pages = grownPages;
            vertices = grownVertices;
        }
        size = 0;
        vertices.clear();
    }

    private static FloatBuffer allocateVertices(int glyphCapacity) {
        return MemoryUtil.memAllocFloat(glyphCapacity * VERTICES_PER_GLYPH * FLOATS_PER_VERTEX);
    }

    void add(int page, float x0, float y0, float x1, float y1, float s0, float t0, float s1, float t1) {
        int glyph = size++;
        // The page array and the vertex buffer reserve the same number of glyphs.
        pages[glyph] = page;
        long first = MemoryUtil.memAddress(vertices) + (long) glyph * VERTICES_PER_GLYPH * BYTES_PER_VERTEX;
        writeVertex(first, s0, t0, x0, y0);
        writeVertex(first + BYTES_PER_VERTEX, s1, t0, x1, y0);
        writeVertex(first + 2 * BYTES_PER_VERTEX, s1, t1, x1, y1);
        writeVertex(first + 3 * BYTES_PER_VERTEX, s0, t1, x0, y1);
        lastS = s0;
        lastT = t1;
    }

    private static void writeVertex(long address, float s, float t, float x, float y) {
        MemoryUtil.memPutFloat(address, s);
        MemoryUtil.memPutFloat(address + Float.BYTES, t);
        MemoryUtil.memPutFloat(address + 2 * Float.BYTES, x);
        MemoryUtil.memPutFloat(address + 3 * Float.BYTES, y);
        MemoryUtil.memPutFloat(address + 4 * Float.BYTES, 0);
    }

    void draw(Font font) {
        int previousArray = glGetInteger(GL_VERTEX_ARRAY_BINDING);
        int previousBuffer = glGetInteger(GL_ARRAY_BUFFER_BINDING);
        vertices.limit(size * VERTICES_PER_GLYPH * FLOATS_PER_VERTEX);
        try {
            glBindVertexArray(vertexArray);
            glBindBuffer(GL_ARRAY_BUFFER, vertexBuffer);
            glBufferData(GL_ARRAY_BUFFER, vertices, GL_STREAM_DRAW);
            for (int start = 0; start < size;) {
                int page = pages[start];
                int end = start + 1;
                while (end < size && pages[end] == page) {
                    end++;
                }
                glBindTexture(GL_TEXTURE_2D, font.atlasTexture(page));
                glDrawArrays(GL_QUADS, start * VERTICES_PER_GLYPH, (end - start) * VERTICES_PER_GLYPH);
                start = end;
            }
        } finally {
            glBindVertexArray(previousArray);
            glBindBuffer(GL_ARRAY_BUFFER, previousBuffer);
        }
        // Match the current texture coordinate left by immediate drawing.
        glTexCoord2f(lastS, lastT);
    }

    void close(boolean deleteGraphicsObjects) {
        if (deleteGraphicsObjects) {
            glDeleteVertexArrays(vertexArray);
            glDeleteBuffers(vertexBuffer);
        }
        MemoryUtil.memFree(glyphStorage);
        MemoryUtil.memFree(vertices);
    }
}
