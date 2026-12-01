package com.xenoamess.cyan_potion.base.visual;

import org.lwjgl.system.MemoryUtil;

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
    static final int CAPACITY = 1024;
    private static final int VERTICES_PER_GLYPH = 4;
    private static final int FLOATS_PER_VERTEX = 5;

    private final int vertexArray;
    private final int vertexBuffer;
    private final int[] pages = new int[CAPACITY];
    private final FloatBuffer vertices;
    private int size;
    private float lastS;
    private float lastT;

    FontVertexBatch() {
        int previousArray = glGetInteger(GL_VERTEX_ARRAY_BINDING);
        int previousBuffer = glGetInteger(GL_ARRAY_BUFFER_BINDING);
        int previousClientTexture = glGetInteger(GL_CLIENT_ACTIVE_TEXTURE);
        vertices = MemoryUtil.memAllocFloat(CAPACITY * VERTICES_PER_GLYPH * FLOATS_PER_VERTEX);
        int array = 0;
        int buffer = 0;
        boolean ready = false;
        try {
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
                MemoryUtil.memFree(vertices);
            }
        }
        vertexArray = array;
        vertexBuffer = buffer;
    }

    void reset() {
        size = 0;
        vertices.clear();
    }

    void add(int page, float x0, float y0, float x1, float y1, float s0, float t0, float s1, float t1) {
        pages[size++] = page;
        vertices.put(s0).put(t0).put(x0).put(y0).put(0);
        vertices.put(s1).put(t0).put(x1).put(y0).put(0);
        vertices.put(s1).put(t1).put(x1).put(y1).put(0);
        vertices.put(s0).put(t1).put(x0).put(y1).put(0);
        lastS = s0;
        lastT = t1;
    }

    void draw(Font font) {
        int previousArray = glGetInteger(GL_VERTEX_ARRAY_BINDING);
        int previousBuffer = glGetInteger(GL_ARRAY_BUFFER_BINDING);
        vertices.flip();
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
        MemoryUtil.memFree(vertices);
    }
}
