/*
 * MIT License
 *
 * Copyright (c) 2020 XenoAmess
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

package com.xenoamess.cyan_potion.base.render;

import lombok.AccessLevel;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.Setter;
import lombok.ToString;
import org.lwjgl.opengl.GL;
import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GLCapabilities;

import java.io.Closeable;
import java.util.ArrayList;
import java.util.Objects;

import static org.lwjgl.glfw.GLFW.glfwGetCurrentContext;
import static org.lwjgl.opengl.GL11.GL_CLIENT_ATTRIB_STACK_DEPTH;
import static org.lwjgl.opengl.GL11.GL_CLIENT_VERTEX_ARRAY_BIT;
import static org.lwjgl.opengl.GL11.GL_MAX_CLIENT_ATTRIB_STACK_DEPTH;
import static org.lwjgl.opengl.GL11.glPopClientAttrib;
import static org.lwjgl.opengl.GL11.glPushClientAttrib;
import static org.lwjgl.opengl.GL20.GL_ARRAY_BUFFER;
import static org.lwjgl.opengl.GL20.GL_ARRAY_BUFFER_BINDING;
import static org.lwjgl.opengl.GL20.GL_ELEMENT_ARRAY_BUFFER;
import static org.lwjgl.opengl.GL20.GL_FLOAT;
import static org.lwjgl.opengl.GL20.GL_STATIC_DRAW;
import static org.lwjgl.opengl.GL20.GL_TRIANGLES;
import static org.lwjgl.opengl.GL20.GL_UNSIGNED_INT;
import static org.lwjgl.opengl.GL20.glBindBuffer;
import static org.lwjgl.opengl.GL20.glBufferData;
import static org.lwjgl.opengl.GL20.glDeleteBuffers;
import static org.lwjgl.opengl.GL20.glDrawElements;
import static org.lwjgl.opengl.GL20.glEnableVertexAttribArray;
import static org.lwjgl.opengl.GL20.glGetInteger;
import static org.lwjgl.opengl.GL20.glVertexAttribPointer;
import static org.lwjgl.opengl.GL30.GL_VERTEX_ARRAY_BINDING;
import static org.lwjgl.opengl.GL30.glBindVertexArray;
import static org.lwjgl.opengl.GL30.glDeleteVertexArrays;
import static org.lwjgl.opengl.GL30.glGenVertexArrays;

/**
 * <p>Model class.</p>
 *
 * @author XenoAmess
 * @version 0.162.3
 */
@EqualsAndHashCode
@ToString
public class Model implements Closeable {
    /**
     * Constant <code>INITIALIZED_VALUE=-1</code>
     */
    public static final int INITIALIZED_VALUE = -1;

    private static final float[] COMMON_VERTICES_FLOAT_ARRAY = new float[]{
            -1f, 1f, 0,
            // TOP LEFT 0
            1f, 1f, 0,
            // TOP RIGHT 1
            1f, -1f, 0,
            // BOTTOM RIGHT 2
            -1f, -1f, 0,
            // BOTTOM LEFT 3
    };

    private static final float[] COMMON_TEXTURE_FLOAT_ARRAY = new float[]{0, 0, 1, 0, 1, 1, 0, 1};
    private static final int[] COMMON_INDICES_INT_ARRAY = new int[]{0, 1, 2, 2, 3, 0};
    /**
     * The common quad model. Each OpenGL context owns its uploaded buffers and vertex array.
     */
    public static final Model COMMON_MODEL = new CommonModel();

    @Getter
    @Setter(AccessLevel.PRIVATE)
    private int drawCount = INITIALIZED_VALUE;
    @Getter
    @Setter(AccessLevel.PRIVATE)
    private int vertexObject = INITIALIZED_VALUE;
    @Getter
    @Setter(AccessLevel.PRIVATE)
    private int textureCoordObject = INITIALIZED_VALUE;
    @Getter
    @Setter(AccessLevel.PRIVATE)
    private int indexObject = INITIALIZED_VALUE;
    private int vertexArray;
    @EqualsAndHashCode.Exclude
    @ToString.Exclude
    private volatile ModelContext ownerContext;

    /**
     * <p>Constructor for Model.</p>
     */
    public Model() {
        //do nothing
    }

    /**
     * <p>Constructor for Model.</p>
     *
     * @param vertices  an array of {@code float} values.
     * @param texCoords an array of {@code float} values.
     * @param indices   an array of {@code int} values.
     * @throws IllegalArgumentException if an index cannot address both a complete position and texture coordinate
     */
    public Model(float[] vertices, float[] texCoords, int[] indices) {
        this.init(vertices, texCoords, indices);
    }

    /**
     * <p>init.</p>
     *
     * @param vertices  an array of {@code float} values.
     * @param texCoords an array of {@code float} values.
     * @param indices   an array of {@code int} values.
     * @throws IllegalArgumentException if an index cannot address both a complete position and texture coordinate
     * @throws IllegalStateException if this initialized model belongs to another OpenGL context
     */
    public synchronized void init(float[] vertices, float[] texCoords, int[] indices) {
        if (ownerContext != null) {
            requireOwnerContext();
            return;
        }
        Objects.requireNonNull(vertices, "vertices");
        Objects.requireNonNull(texCoords, "texCoords");
        Objects.requireNonNull(indices, "indices");
        int vertexCount = Math.min(vertices.length / 3, texCoords.length / 2);
        for (int index : indices) {
            if (index < 0 || index >= vertexCount) {
                throw new IllegalArgumentException("2D model vertex index out of range: " + index);
            }
        }

        GLCapabilities capabilities = GL.getCapabilities();
        long context = glfwGetCurrentContext();
        ModelContext owner = new ModelContext(context, context == 0L ? capabilities : null);
        boolean supportsVertexArrays = capabilities.OpenGL30 || capabilities.GL_ARB_vertex_array_object;
        int previousArrayBuffer = glGetInteger(GL_ARRAY_BUFFER_BINDING);
        int previousVertexArray = supportsVertexArrays ? glGetInteger(GL_VERTEX_ARRAY_BINDING) : 0;
        int[] buffers = new int[3];
        int array = 0;
        try {
            GL15.glGenBuffers(buffers);
            if (buffers[0] == 0 || buffers[1] == 0 || buffers[2] == 0) {
                throw new IllegalStateException("Cannot create buffers for the model");
            }

            glBindBuffer(GL_ARRAY_BUFFER, buffers[0]);
            glBufferData(GL_ARRAY_BUFFER, vertices, GL_STATIC_DRAW);
            glBindBuffer(GL_ARRAY_BUFFER, buffers[1]);
            glBufferData(GL_ARRAY_BUFFER, texCoords, GL_STATIC_DRAW);
            // Upload index data without touching the caller's VAO element binding.
            glBindBuffer(GL_ARRAY_BUFFER, buffers[2]);
            glBufferData(GL_ARRAY_BUFFER, indices, GL_STATIC_DRAW);

            if (supportsVertexArrays) {
                array = glGenVertexArrays();
                if (array == 0) {
                    throw new IllegalStateException("Cannot create a vertex array for the model");
                }
                glBindVertexArray(array);
                bindLayout(buffers[0], buffers[1], buffers[2]);
            }
        } catch (RuntimeException | Error failure) {
            if (array != 0) {
                glDeleteVertexArrays(array);
            }
            glDeleteBuffers(buffers);
            throw failure;
        } finally {
            if (array != 0) {
                glBindVertexArray(previousVertexArray);
            }
            glBindBuffer(GL_ARRAY_BUFFER, previousArrayBuffer);
        }
        setVertexObject(buffers[0]);
        setTextureCoordObject(buffers[1]);
        setIndexObject(buffers[2]);
        vertexArray = array;
        setDrawCount(indices.length);
        ownerContext = owner;
    }

    /**
     * Releases this model while its owning OpenGL context is current.
     *
     * @throws IllegalStateException if this initialized model belongs to another OpenGL context
     */
    @Override
    public synchronized void close() {
        if (ownerContext == null) {
            return;
        }
        requireOwnerContext();
        closeInContext();
    }

    private void closeInContext() {
        if (vertexArray != 0) {
            glDeleteVertexArrays(vertexArray);
            vertexArray = 0;
        }
        glDeleteBuffers(new int[]{getVertexObject(), getTextureCoordObject(), getIndexObject()});
        setDrawCount(INITIALIZED_VALUE);
        setVertexObject(INITIALIZED_VALUE);
        setTextureCoordObject(INITIALIZED_VALUE);
        setIndexObject(INITIALIZED_VALUE);
        ownerContext = null;
    }

    /**
     * Renders this model in its owning OpenGL context.
     *
     * @throws IllegalStateException if the model is uninitialized, belongs to another OpenGL context,
     *                               or the legacy client attribute stack is full
     */
    public void render() {
        requireOwnerContext();
        renderInContext();
    }

    private void requireOwnerContext() {
        ModelContext owner = ownerContext;
        if (owner == null) {
            throw new IllegalStateException("The 2D model has not been initialized");
        }
        GLCapabilities capabilities = GL.getCapabilities();
        long context = glfwGetCurrentContext();
        if (owner.context() != context || (context == 0L && owner.capabilities() != capabilities)) {
            throw new IllegalStateException("The 2D model's owning OpenGL context must be current");
        }
    }

    private void renderInContext() {
        if (vertexArray != 0) {
            int previous = glGetInteger(GL_VERTEX_ARRAY_BINDING);
            glBindVertexArray(vertexArray);
            try {
                glDrawElements(GL_TRIANGLES, getDrawCount(), GL_UNSIGNED_INT, 0);
            } finally {
                glBindVertexArray(previous);
            }
            return;
        }

        if (glGetInteger(GL_CLIENT_ATTRIB_STACK_DEPTH) >= glGetInteger(GL_MAX_CLIENT_ATTRIB_STACK_DEPTH)) {
            throw new IllegalStateException("Cannot preserve vertex arrays because the client attribute stack is full");
        }
        glPushClientAttrib(GL_CLIENT_VERTEX_ARRAY_BIT);
        try {
            bindLayout(getVertexObject(), getTextureCoordObject(), getIndexObject());
            glDrawElements(GL_TRIANGLES, getDrawCount(), GL_UNSIGNED_INT, 0);
        } finally {
            glPopClientAttrib();
        }
    }

    private static void bindLayout(int vertices, int texCoords, int indices) {
        glEnableVertexAttribArray(0);
        glEnableVertexAttribArray(1);

        glBindBuffer(GL_ARRAY_BUFFER, vertices);
        glVertexAttribPointer(0, 3, GL_FLOAT, false, 0, 0);

        glBindBuffer(GL_ARRAY_BUFFER, texCoords);
        glVertexAttribPointer(1, 2, GL_FLOAT, false, 0, 0);

        glBindBuffer(GL_ELEMENT_ARRAY_BUFFER, indices);
    }


    /**
     * <p>getCommonVerticesFloatArray.</p>
     *
     * @return an array of {@code float} values.
     */
    public static float[] getCommonVerticesFloatArray() {
        return COMMON_VERTICES_FLOAT_ARRAY.clone();
    }

    /**
     * <p>getCommonTextureFloatArray.</p>
     *
     * @return an array of {@code float} values.
     */
    public static float[] getCommonTextureFloatArray() {
        return COMMON_TEXTURE_FLOAT_ARRAY.clone();
    }

    /**
     * <p>getCommonIndicesIntArray.</p>
     *
     * @return an array of {@code int} values.
     */
    public static int[] getCommonIndicesIntArray() {
        return COMMON_INDICES_INT_ARRAY.clone();
    }

    private record ModelContext(long context, GLCapabilities capabilities) {
    }

    private static final class CommonModel extends Model {
        private final ArrayList<ContextModel> models = new ArrayList<>(1);

        @Override
        public synchronized void init(float[] vertices, float[] texCoords, int[] indices) {
            GLCapabilities capabilities = GL.getCapabilities();
            long context = glfwGetCurrentContext();
            if (find(context, capabilities) != null) {
                return;
            }
            models.ensureCapacity(models.size() + 1);
            Model model = new Model();
            ContextModel entry = new ContextModel(context, context == 0L ? capabilities : null, model);
            model.init(vertices, texCoords, indices);
            models.add(entry);
        }

        @Override
        public void render() {
            ContextModel entry = current();
            if (entry == null) {
                throw new IllegalStateException("The common model has not been initialized in the current OpenGL context");
            }
            entry.model().renderInContext();
        }

        @Override
        public synchronized void close() {
            ContextModel entry = current();
            if (entry != null) {
                entry.model().closeInContext();
                models.remove(entry);
            }
        }

        @Override
        public int getDrawCount() {
            ContextModel entry = current();
            return entry == null ? INITIALIZED_VALUE : entry.model().getDrawCount();
        }

        @Override
        public int getVertexObject() {
            ContextModel entry = current();
            return entry == null ? INITIALIZED_VALUE : entry.model().getVertexObject();
        }

        @Override
        public int getTextureCoordObject() {
            ContextModel entry = current();
            return entry == null ? INITIALIZED_VALUE : entry.model().getTextureCoordObject();
        }

        @Override
        public int getIndexObject() {
            ContextModel entry = current();
            return entry == null ? INITIALIZED_VALUE : entry.model().getIndexObject();
        }

        private synchronized ContextModel current() {
            if (models.isEmpty()) {
                return null;
            }
            GLCapabilities capabilities;
            try {
                capabilities = GL.getCapabilities();
            } catch (IllegalStateException missingCapabilities) {
                return null;
            }
            return find(glfwGetCurrentContext(), capabilities);
        }

        private ContextModel find(long context, GLCapabilities capabilities) {
            for (int index = 0; index < models.size(); index++) {
                ContextModel entry = models.get(index);
                if (entry.context() == context && (context != 0L || entry.capabilities() == capabilities)) {
                    return entry;
                }
            }
            return null;
        }

        private record ContextModel(long context, GLCapabilities capabilities, Model model) {
        }
    }
}
