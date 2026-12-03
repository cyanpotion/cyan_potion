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

import com.xenoamess.cyan_potion.base.GameManager;
import com.xenoamess.cyan_potion.base.io.VfsInputStreams;
import com.xenoamess.cyan_potion.base.memory.ResourceManager;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.Setter;
import lombok.ToString;
import org.apache.commons.vfs2.FileObject;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4fc;
import org.lwjgl.opengl.GL;
import org.lwjgl.opengl.GLCapabilities;
import org.lwjgl.system.MemoryUtil;

import java.io.Closeable;
import java.io.IOException;
import java.io.InputStream;
import java.nio.FloatBuffer;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import static org.lwjgl.glfw.GLFW.glfwGetCurrentContext;
import static org.lwjgl.opengl.GL11.GL_TRUE;
import static org.lwjgl.opengl.GL20.GL_COMPILE_STATUS;
import static org.lwjgl.opengl.GL20.GL_FRAGMENT_SHADER;
import static org.lwjgl.opengl.GL20.GL_LINK_STATUS;
import static org.lwjgl.opengl.GL20.GL_VALIDATE_STATUS;
import static org.lwjgl.opengl.GL20.GL_VERTEX_SHADER;
import static org.lwjgl.opengl.GL20.glAttachShader;
import static org.lwjgl.opengl.GL20.glBindAttribLocation;
import static org.lwjgl.opengl.GL20.glCompileShader;
import static org.lwjgl.opengl.GL20.glCreateProgram;
import static org.lwjgl.opengl.GL20.glCreateShader;
import static org.lwjgl.opengl.GL20.glDeleteProgram;
import static org.lwjgl.opengl.GL20.glDeleteShader;
import static org.lwjgl.opengl.GL20.glDetachShader;
import static org.lwjgl.opengl.GL20.glGetProgramInfoLog;
import static org.lwjgl.opengl.GL20.glGetProgrami;
import static org.lwjgl.opengl.GL20.glGetShaderInfoLog;
import static org.lwjgl.opengl.GL20.glGetShaderi;
import static org.lwjgl.opengl.GL20.glGetUniformLocation;
import static org.lwjgl.opengl.GL20.glLinkProgram;
import static org.lwjgl.opengl.GL20.glShaderSource;
import static org.lwjgl.opengl.GL20.glUniform1i;
import static org.lwjgl.opengl.GL20.glUniform3f;
import static org.lwjgl.opengl.GL20.glUniform4f;
import static org.lwjgl.opengl.GL20.glUniformMatrix4fv;
import static org.lwjgl.opengl.GL20.glUseProgram;
import static org.lwjgl.opengl.GL20.glValidateProgram;

/**
 * <p>Shader class.</p>
 *
 * @author XenoAmess
 * @version 0.162.3
 */
@EqualsAndHashCode
@ToString
public class Shader implements Closeable {
    @Getter
    private final GameManager gameManager;

    @Getter
    private int programObject;

    @Getter
    @Setter
    private int vertexShaderObject;

    @Getter
    @Setter
    private int fragmentShaderObject;

    @Getter
    private final Map<String, Integer> uniformLocationMap = new ConcurrentHashMap<>();

    @Getter
    private final FloatBuffer matrixData;

    @EqualsAndHashCode.Exclude
    @ToString.Exclude
    private final OwnedProgram ownedProgram;
    private boolean closed;

    /**
     * <p>Constructor for Shader.</p>
     *
     * @param gameManager gameManager
     * @param filename filename
     * @throws IllegalStateException if the thread has no OpenGL capabilities or the shader cannot be built
     */
    public Shader(GameManager gameManager, String filename) {
        this.gameManager = gameManager;
        String shaderFolderPath = gameManager.getDataCenter().getGameSettings().getShaderFolderPath();
        String vertexPath = shaderFolderPath + filename + ".vs";
        String fragmentPath = shaderFolderPath + filename + ".fs";
        String vertexSource = readShaderSource("vertex", vertexPath);
        String fragmentSource = readShaderSource("fragment", fragmentPath);
        GLCapabilities capabilities = GL.getCapabilities();
        long context = glfwGetCurrentContext();

        int vertexShader = 0;
        int fragmentShader = 0;
        int program = 0;
        try {
            vertexShader = compileShader(GL_VERTEX_SHADER, "vertex", vertexPath, vertexSource);
            fragmentShader = compileShader(GL_FRAGMENT_SHADER, "fragment", fragmentPath, fragmentSource);
            program = glCreateProgram();
            String programFiles = vertexPath + " and " + fragmentPath;
            if (program == 0) {
                throw new IllegalStateException("Failed to create shader program for " + programFiles);
            }
            glAttachShader(program, vertexShader);
            glAttachShader(program, fragmentShader);
            glBindAttribLocation(program, 0, "vertices");
            glBindAttribLocation(program, 1, "textures");

            glLinkProgram(program);
            checkProgramStatus(program, GL_LINK_STATUS, "link", programFiles);
            glValidateProgram(program);
            checkProgramStatus(program, GL_VALIDATE_STATUS, "validate", programFiles);
            ownedProgram = new OwnedProgram(context, context == 0L ? capabilities : null,
                    program, vertexShader, fragmentShader);
            matrixData = MemoryUtil.memAllocFloat(16);
        } catch (RuntimeException | Error failure) {
            if (program != 0) {
                glDeleteProgram(program);
            }
            if (fragmentShader != 0) {
                glDeleteShader(fragmentShader);
            }
            if (vertexShader != 0) {
                glDeleteShader(vertexShader);
            }
            throw failure;
        }
        programObject = program;
        vertexShaderObject = vertexShader;
        fragmentShaderObject = fragmentShader;
    }

    private static String readShaderSource(String stage, String path) {
        FileObject shader = ResourceManager.resolveFile(path);
        if (shader == null) {
            throw new IllegalStateException("Failed to resolve " + stage + " shader " + path);
        }
        try (shader; InputStream input = VfsInputStreams.open(shader)) {
            return new String(input.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException failure) {
            throw new IllegalStateException("Failed to read " + stage + " shader " + path, failure);
        }
    }

    private static int compileShader(int type, String stage, String path, String source) {
        int shader = glCreateShader(type);
        if (shader == 0) {
            throw new IllegalStateException("Failed to create " + stage + " shader " + path);
        }
        try {
            glShaderSource(shader, source);
            glCompileShader(shader);
            if (glGetShaderi(shader, GL_COMPILE_STATUS) != GL_TRUE) {
                throw new IllegalStateException("Failed to compile " + stage + " shader " + path
                        + System.lineSeparator() + glGetShaderInfoLog(shader));
            }
            return shader;
        } catch (RuntimeException | Error failure) {
            glDeleteShader(shader);
            throw failure;
        }
    }

    private static void checkProgramStatus(int program, int status, String operation, String files) {
        if (glGetProgrami(program, status) != GL_TRUE) {
            throw new IllegalStateException("Failed to " + operation + " shader program for " + files
                    + System.lineSeparator() + glGetProgramInfoLog(program));
        }
    }

    /**
     * Releases this shader in the OpenGL context in which it was created.
     *
     * @throws IllegalStateException if this shader is still open and its context is not current
     */
    @Override
    public synchronized void close() {
        if (closed) {
            return;
        }
        GLCapabilities currentCapabilities = GL.getCapabilities();
        if (glfwGetCurrentContext() != ownedProgram.context()
                || (ownedProgram.context() == 0L && currentCapabilities != ownedProgram.capabilities())) {
            throw new IllegalStateException("Shader can only be released in its owning OpenGL context");
        }
        closed = true;
        glDetachShader(ownedProgram.program(), ownedProgram.vertex());
        glDetachShader(ownedProgram.program(), ownedProgram.fragment());
        glDeleteShader(ownedProgram.vertex());
        glDeleteShader(ownedProgram.fragment());
        glDeleteProgram(ownedProgram.program());
        MemoryUtil.memFree(matrixData);
        setProgramObject(0);
    }

    private record OwnedProgram(long context, GLCapabilities capabilities, int program, int vertex, int fragment) {
    }

    /**
     * Selects a program and invalidates the locations cached for the previous program.
     * Ownership of the selected program stays with its creator.
     *
     * @param programObject the OpenGL program name
     * @throws IllegalStateException if a closed shader is assigned a nonzero program
     */
    public synchronized void setProgramObject(int programObject) {
        if (closed && programObject != 0) {
            throw new IllegalStateException("Cannot select a program after the shader is closed");
        }
        this.programObject = programObject;
        uniformLocationMap.clear();
    }

    /**
     * <p>iGetUniformLocation.</p>
     *
     * @param uniformName uniformName
     * @return a int.
     */
    protected int iGetUniformLocation(String uniformName) {
        Integer cached = uniformLocationMap.get(uniformName);
        if (cached != null) {
            return cached;
        }
        int location = glGetUniformLocation(getProgramObject(), uniformName);
        uniformLocationMap.put(uniformName, location);
        return location;
    }

    /**
     * <p>setUniform.</p>
     *
     * @param uniformName uniformName
     * @param value       a int.
     */
    public void setUniform(String uniformName, int value) {
        int location = iGetUniformLocation(uniformName);
        if (location != -1) {
            glUniform1i(location, value);
        }
    }

    /**
     * <p>setUniform.</p>
     *
     * @param uniformName uniformName
     * @param value       a {@link org.joml.Vector3f} object.
     */
    @SuppressWarnings("unused")
    public void setUniform(String uniformName, Vector3f value) {
        int location = iGetUniformLocation(uniformName);
        if (location != -1) {
            glUniform3f(location, value.x, value.y, value.z);
        }
    }

    /**
     * <p>setUniform.</p>
     *
     * @param uniformName uniformName
     * @param value       a {@link org.joml.Vector4f} object.
     */
    public void setUniform(String uniformName, Vector4fc value) {
        int location = iGetUniformLocation(uniformName);
        if (location != -1) {
            glUniform4f(location, value.x(), value.y(), value.z(), value.w());
        }
    }


    /**
     * <p>setUniform.</p>
     *
     * @param uniformName uniformName
     * @param value       a {@link org.joml.Matrix4f} object.
     */
    public void setUniform(String uniformName, Matrix4f value) {
        final int location = iGetUniformLocation(uniformName);
        if (location != -1) {
            value.get(getMatrixData());
            glUniformMatrix4fv(location, false, getMatrixData());
        }
    }

    /**
     * <p>unbind.</p>
     */
    public static void unbind() {
        glUseProgram(0);
    }

    /**
     * <p>bind.</p>
     */
    public void bind() {
        glUseProgram(getProgramObject());
    }
}
