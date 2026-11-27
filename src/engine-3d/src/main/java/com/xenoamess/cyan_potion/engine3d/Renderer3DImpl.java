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

package com.xenoamess.cyan_potion.engine3d;

import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.lwjgl.opengl.GL;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GL30;
import org.lwjgl.opengl.GL32;
import org.lwjgl.opengl.GL33;
import org.lwjgl.system.MemoryStack;

import java.nio.FloatBuffer;
import java.nio.LongBuffer;
import java.util.IdentityHashMap;
import java.util.Map;

import static org.lwjgl.glfw.GLFW.glfwGetCurrentContext;
import static org.lwjgl.opengl.GL11.*;

/**
 * Implementation of the Renderer3D interface using OpenGL.
 * The default shader draws opaque fragments to draw buffer zero.
 *
 * @author XenoAmess
 * @version 0.167.4
 */
public class Renderer3DImpl implements Renderer3D {

    private static final int MAX_BATCH_SIZE = 10000;
    
    private final Map<Mesh, MeshBuffers> meshes = new IdentityHashMap<>();
    private Thread owner;
    private long context;
    private FrameState frame;
    private boolean depthTest = true;
    private boolean faceCulling = true;
    
    // Matrices
    private final Matrix4f viewMatrix = new Matrix4f();
    private final Matrix4f projectionMatrix = new Matrix4f();
    private final Vector3f cameraPosition = new Vector3f();
    
    // Default shader (simplified)
    private int shaderProgram;
    private Uniforms uniforms;
    
    @Override
    public void init() {
        if (shaderProgram != 0) {
            requireContext();
            return;
        }
        long currentContext = glfwGetCurrentContext();
        if (currentContext == 0) {
            throw new IllegalStateException("A current OpenGL context is required");
        }
        shaderProgram = createDefaultShader();
        uniforms = Uniforms.find(shaderProgram);
        context = currentContext;
        owner = Thread.currentThread();
    }
    
    private static int createDefaultShader() {
        // Vertex shader source
        String vertexShaderSource =
            "#version 330 core\n" +
            "layout(location = 0) in vec3 aPos;\n" +
            "layout(location = 1) in vec3 aNormal;\n" +
            "layout(location = 2) in vec2 aTexCoord;\n" +
            "\n" +
            "uniform mat4 model;\n" +
            "uniform mat4 view;\n" +
            "uniform mat4 projection;\n" +
            "\n" +
            "out vec3 FragPos;\n" +
            "out vec3 Normal;\n" +
            "out vec2 TexCoord;\n" +
            "\n" +
            "void main() {\n" +
            "    FragPos = vec3(model * vec4(aPos, 1.0));\n" +
            "    Normal = mat3(transpose(inverse(model))) * aNormal;\n" +
            "    TexCoord = aTexCoord;\n" +
            "    gl_Position = projection * view * vec4(FragPos, 1.0);\n" +
            "}\n";
        
        // Fragment shader source (simplified)
        String fragmentShaderSource =
            "#version 330 core\n" +
            "in vec3 FragPos;\n" +
            "in vec3 Normal;\n" +
            "in vec2 TexCoord;\n" +
            "\n" +
            "uniform vec3 diffuseColor;\n" +
            "uniform sampler2D diffuseTexture;\n" +
            "uniform bool hasTexture;\n" +
            "\n" +
            "layout(location = 0) out vec4 FragColor;\n" +
            "\n" +
            "void main() {\n" +
            "    vec3 norm = normalize(Normal);\n" +
            "    vec3 lightDir = normalize(vec3(1.0, 1.0, 1.0));\n" +
            "    float diff = max(dot(norm, lightDir), 0.0);\n" +
            "    \n" +
            "    vec3 color = diffuseColor;\n" +
            "    if (hasTexture) {\n" +
            "        color = texture(diffuseTexture, TexCoord).rgb;\n" +
            "    }\n" +
            "    \n" +
            "    vec3 ambient = 0.1 * color;\n" +
            "    vec3 diffuse = diff * color;\n" +
            "    FragColor = vec4(ambient + diffuse, 1.0);\n" +
            "}\n";
        
        int vertex = compileShader(GL20.GL_VERTEX_SHADER, vertexShaderSource);
        int fragment = 0;
        int program = 0;
        try {
            fragment = compileShader(GL20.GL_FRAGMENT_SHADER, fragmentShaderSource);
            program = GL20.glCreateProgram();
            GL20.glAttachShader(program, vertex);
            GL20.glAttachShader(program, fragment);
            GL20.glLinkProgram(program);
            if (GL20.glGetProgrami(program, GL20.GL_LINK_STATUS) == GL_FALSE) {
                throw new IllegalStateException(GL20.glGetProgramInfoLog(program));
            }
            return program;
        } catch (RuntimeException | Error failure) {
            if (program != 0) {
                GL20.glDeleteProgram(program);
            }
            throw failure;
        } finally {
            GL20.glDeleteShader(vertex);
            if (fragment != 0) {
                GL20.glDeleteShader(fragment);
            }
        }
    }

    private static int compileShader(int type, String source) {
        int shader = GL20.glCreateShader(type);
        try {
            GL20.glShaderSource(shader, source);
            GL20.glCompileShader(shader);
            if (GL20.glGetShaderi(shader, GL20.GL_COMPILE_STATUS) == GL_FALSE) {
                throw new IllegalStateException(GL20.glGetShaderInfoLog(shader));
            }
            return shader;
        } catch (RuntimeException | Error failure) {
            GL20.glDeleteShader(shader);
            throw failure;
        }
    }
    
    @Override
    public void begin() {
        init();
        if (frame != null) {
            throw new IllegalStateException("The 3D frame is already active");
        }
        frame = FrameState.capture();
        try (MemoryStack stack = MemoryStack.stackPush()) {
            if (frame.sampler() != 0) {
                // Use the material texture's own filtering and wrapping parameters.
                GL33.glBindSampler(0, 0);
            }
            GL30.glDisablei(GL_BLEND, 0);
            enable(GL_DEPTH_TEST, depthTest);
            glDepthFunc(GL_LESS);
            glDepthMask(true);
            enable(GL_CULL_FACE, faceCulling);
            glCullFace(GL_BACK);
            glFrontFace(GL_CCW);
            GL20.glUseProgram(shaderProgram);
            FloatBuffer matrix = stack.mallocFloat(16);
            GL20.glUniformMatrix4fv(uniforms.view(), false, viewMatrix.get(matrix));
            GL20.glUniformMatrix4fv(uniforms.projection(), false, projectionMatrix.get(matrix));
            GL20.glUniform1i(uniforms.diffuseTexture(), 0);
        } catch (RuntimeException | Error failure) {
            end();
            throw failure;
        }
    }
    
    @Override
    public void end() {
        if (frame != null) {
            requireContext();
            frame.restore();
            frame = null;
        }
    }
    
    @Override
    public void render(Model model, Matrix4f transform) {
        for (Model.MeshMaterialPair pair : model.getMeshMaterialPairs()) {
            renderMesh(pair.getMesh(), pair.getMaterial(), transform);
        }
    }
    
    @Override
    public void renderMesh(Mesh mesh, Material material, Matrix4f transform) {
        if (frame == null) {
            throw new IllegalStateException("Begin a 3D frame before drawing");
        }
        requireContext();
        MeshBuffers buffers = meshes.computeIfAbsent(mesh, Renderer3DImpl::uploadMesh);
        mesh.recordUpload(this, buffers);
        GL20.glUniform3f(uniforms.diffuseColor(),
            material.getDiffuseColor().x,
            material.getDiffuseColor().y,
            material.getDiffuseColor().z);
        int texture = material.getDiffuseTextureId();
        GL20.glUniform1i(uniforms.hasTexture(), texture > 0 ? 1 : 0);
        if (texture > 0) {
            GL13.glActiveTexture(GL13.GL_TEXTURE0);
            glBindTexture(GL_TEXTURE_2D, texture);
        }
        try (MemoryStack stack = MemoryStack.stackPush()) {
            GL20.glUniformMatrix4fv(uniforms.model(), false, transform.get(stack.mallocFloat(16)));
        }

        GL30.glBindVertexArray(buffers.vao());
        glDrawElements(GL_TRIANGLES, mesh.getIndexCount(), GL_UNSIGNED_INT, 0);
    }
    
    private static MeshBuffers uploadMesh(Mesh mesh) {
        int previousVao = glGetInteger(GL30.GL_VERTEX_ARRAY_BINDING);
        int previousArrayBuffer = glGetInteger(GL15.GL_ARRAY_BUFFER_BINDING);
        int[] ids = new int[4];
        int vao = 0;
        try (MemoryStack stack = MemoryStack.stackPush()) {
            GL15.glGenBuffers(ids);
            vao = GL30.glGenVertexArrays();
            if (vao == 0 || ids[0] == 0 || ids[1] == 0 || ids[2] == 0 || ids[3] == 0) {
                throw new IllegalStateException("Cannot allocate OpenGL mesh objects");
            }
            MeshBuffers buffers = new MeshBuffers(vao, ids[0], ids[1], ids[2], ids[3]);
            GL30.glBindVertexArray(vao);
            LongBuffer size = stack.mallocLong(1);
            uploadAttribute(buffers.position(), 0, 3, mesh.positionsForUpload(), size);
            uploadAttribute(buffers.normal(), 1, 3, mesh.normalsForUpload(), size);
            uploadAttribute(buffers.uv(), 2, 2, mesh.texCoordsForUpload(), size);
            GL15.glBindBuffer(GL15.GL_ELEMENT_ARRAY_BUFFER, buffers.indices());
            int[] indices = mesh.indicesForUpload();
            GL15.glBufferData(GL15.GL_ELEMENT_ARRAY_BUFFER, indices, GL15.GL_STATIC_DRAW);
            verifyBufferSize(GL15.GL_ELEMENT_ARRAY_BUFFER, (long) indices.length * Integer.BYTES, size);
            return buffers;
        } catch (RuntimeException | Error failure) {
            GL30.glDeleteVertexArrays(vao);
            GL15.glDeleteBuffers(ids);
            throw failure;
        } finally {
            GL30.glBindVertexArray(previousVao);
            GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, previousArrayBuffer);
        }
    }

    private static void uploadAttribute(int buffer, int location, int components, float[] data, LongBuffer size) {
        GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, buffer);
        GL15.glBufferData(GL15.GL_ARRAY_BUFFER, data, GL15.GL_STATIC_DRAW);
        verifyBufferSize(GL15.GL_ARRAY_BUFFER, (long) data.length * Float.BYTES, size);
        GL20.glVertexAttribPointer(location, components, GL_FLOAT, false, 0, 0);
        GL20.glEnableVertexAttribArray(location);
    }

    private static void verifyBufferSize(int target, long expectedBytes, LongBuffer size) {
        // A rejected query leaves the sentinel alone, including when zero bytes would be valid.
        size.put(0, -1L);
        GL32.glGetBufferParameteri64v(target, GL15.GL_BUFFER_SIZE, size);
        long actualBytes = size.get(0);
        if (actualBytes != expectedBytes) {
            throw new IllegalStateException("OpenGL mesh buffer expected " + expectedBytes + " bytes, got " + actualBytes);
        }
    }
    
    @Override
    public void setViewMatrix(Matrix4f viewMatrix) {
        this.viewMatrix.set(viewMatrix);
    }
    
    @Override
    public void setProjectionMatrix(Matrix4f projectionMatrix) {
        this.projectionMatrix.set(projectionMatrix);
    }
    
    @Override
    public void setCameraPosition(Vector3f position) {
        this.cameraPosition.set(position);
    }
    
    @Override
    public void setDepthTest(boolean enable) {
        if (frame != null) {
            requireContext();
            enable(GL_DEPTH_TEST, enable);
        }
        depthTest = enable;
    }
    
    @Override
    public void setFaceCulling(boolean enable) {
        if (frame != null) {
            requireContext();
            enable(GL_CULL_FACE, enable);
        }
        faceCulling = enable;
    }
    
    @Override
    public void setClearColor(float r, float g, float b, float a) {
        requireClearContext();
        glClearColor(r, g, b, a);
    }
    
    @Override
    public void clearDepthBuffer() {
        requireClearContext();
        boolean depthWriteEnabled = glGetBoolean(GL_DEPTH_WRITEMASK);
        if (!depthWriteEnabled) {
            glDepthMask(true);
        }
        try {
            glClear(GL_DEPTH_BUFFER_BIT);
        } finally {
            if (!depthWriteEnabled) {
                glDepthMask(false);
            }
        }
    }
    
    @Override
    public int getMaxBatchSize() {
        return MAX_BATCH_SIZE;
    }
    
    @Override
    public boolean supportsFeature(Feature feature) {
        return false;
    }
    
    @Override
    public void dispose() {
        if (shaderProgram == 0) {
            return;
        }
        requireContext();
        end();
        meshes.forEach((mesh, buffers) -> {
            buffers.delete();
            mesh.clearUpload(this);
        });
        meshes.clear();
        GL20.glDeleteProgram(shaderProgram);
        shaderProgram = 0;
        uniforms = null;
        owner = null;
        context = 0;
    }

    private void requireContext() {
        if (Thread.currentThread() != owner || glfwGetCurrentContext() != context) {
            throw new IllegalStateException("Use the 3D renderer on its owning thread with its context current");
        }
    }

    private void requireClearContext() {
        if (owner != null) {
            requireContext();
        }
        GL.getCapabilities();
    }

    private static void enable(int capability, boolean enabled) {
        if (enabled) {
            glEnable(capability);
        } else {
            glDisable(capability);
        }
    }

    private record Uniforms(int view, int projection, int model, int diffuseColor, int diffuseTexture, int hasTexture) {
        static Uniforms find(int program) {
            return new Uniforms(GL20.glGetUniformLocation(program, "view"),
                    GL20.glGetUniformLocation(program, "projection"),
                    GL20.glGetUniformLocation(program, "model"),
                    GL20.glGetUniformLocation(program, "diffuseColor"),
                    GL20.glGetUniformLocation(program, "diffuseTexture"),
                    GL20.glGetUniformLocation(program, "hasTexture"));
        }
    }

    record MeshBuffers(int vao, int position, int normal, int uv, int indices) {
        void delete() {
            GL30.glDeleteVertexArrays(vao);
            GL15.glDeleteBuffers(new int[]{position, normal, uv, indices});
        }
    }

    private record FrameState(int program, int vao, int arrayBuffer, int activeTexture, int texture, int sampler,
                              boolean depthTest, int depthFunction, boolean depthWrite, boolean culling,
                              int cullMode, int frontMode, boolean blending) {
        static FrameState capture() {
            int activeTexture = glGetInteger(GL13.GL_ACTIVE_TEXTURE);
            GL13.glActiveTexture(GL13.GL_TEXTURE0);
            return new FrameState(glGetInteger(GL20.GL_CURRENT_PROGRAM), glGetInteger(GL30.GL_VERTEX_ARRAY_BINDING),
                    glGetInteger(GL15.GL_ARRAY_BUFFER_BINDING), activeTexture, glGetInteger(GL_TEXTURE_BINDING_2D),
                    glGetInteger(GL33.GL_SAMPLER_BINDING),
                    glIsEnabled(GL_DEPTH_TEST), glGetInteger(GL_DEPTH_FUNC), glGetBoolean(GL_DEPTH_WRITEMASK),
                    glIsEnabled(GL_CULL_FACE), glGetInteger(GL_CULL_FACE_MODE), glGetInteger(GL_FRONT_FACE),
                    GL30.glIsEnabledi(GL_BLEND, 0));
        }

        void restore() {
            GL20.glUseProgram(program);
            GL30.glBindVertexArray(vao);
            GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, arrayBuffer);
            GL13.glActiveTexture(GL13.GL_TEXTURE0);
            glBindTexture(GL_TEXTURE_2D, texture);
            if (sampler != 0) {
                GL33.glBindSampler(0, sampler);
            }
            GL13.glActiveTexture(activeTexture);
            enable(GL_DEPTH_TEST, depthTest);
            glDepthFunc(depthFunction);
            glDepthMask(depthWrite);
            enable(GL_CULL_FACE, culling);
            glCullFace(cullMode);
            glFrontFace(frontMode);
            if (blending) {
                GL30.glEnablei(GL_BLEND, 0);
            } else {
                GL30.glDisablei(GL_BLEND, 0);
            }
        }
    }
}
