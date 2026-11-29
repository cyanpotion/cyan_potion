package com.xenoamess.cyan_potion.base.render;

import org.lwjgl.opengl.GL;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.Objects;

import static org.lwjgl.glfw.GLFW.glfwGetCurrentContext;
import static org.lwjgl.opengl.ARBDrawBuffersBlend.*;
import static org.lwjgl.opengl.GL33.*;
import static org.lwjgl.opengl.GL40.glBlendEquationSeparatei;
import static org.lwjgl.opengl.GL40.glBlendFuncSeparatei;
import static org.lwjgl.stb.STBImage.*;

/** OpenGL utilities shared by model renderers drawing into an engine-owned context. */
public final class ModelRenderContext {
    private final Thread thread = Thread.currentThread();
    private final long context = glfwGetCurrentContext();

    public ModelRenderContext() {
        if (context == 0 || !GL.getCapabilities().OpenGL33) {
            throw new IllegalStateException("Model rendering requires a current OpenGL 3.3+ context");
        }
    }

    public void requireCurrent() {
        if (Thread.currentThread() != thread || glfwGetCurrentContext() != context) {
            throw new IllegalStateException("Use the model on its owning OpenGL thread and context");
        }
    }

    public State preserve(int textureUnits) {
        requireCurrent();
        return new State(textureUnits);
    }

    public static int program(Class<?> owner, String vertex, String fragment) {
        int vs = compile(owner, GL_VERTEX_SHADER, vertex);
        int fs = 0;
        int program = 0;
        try {
            fs = compile(owner, GL_FRAGMENT_SHADER, fragment);
            program = glCreateProgram();
            glAttachShader(program, vs);
            glAttachShader(program, fs);
            glLinkProgram(program);
            if (glGetProgrami(program, GL_LINK_STATUS) == GL_FALSE) {
                throw new IllegalStateException("Could not link " + vertex + " and " + fragment + ": "
                        + glGetProgramInfoLog(program));
            }
            return program;
        } catch (RuntimeException | Error failure) {
            glDeleteProgram(program);
            throw failure;
        } finally {
            glDeleteShader(vs);
            glDeleteShader(fs);
        }
    }

    private static int compile(Class<?> owner, int type, String resource) {
        String source;
        try (var stream = Objects.requireNonNull(owner.getResourceAsStream(resource), resource)) {
            source = new String(stream.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException failure) {
            throw new IllegalStateException("Could not read shader " + resource, failure);
        }
        int shader = glCreateShader(type);
        glShaderSource(shader, source);
        glCompileShader(shader);
        if (glGetShaderi(shader, GL_COMPILE_STATUS) == GL_FALSE) {
            String log = glGetShaderInfoLog(shader);
            glDeleteShader(shader);
            throw new IllegalStateException("Could not compile " + resource + ": " + log);
        }
        return shader;
    }

    /** Creates a texture from encoded PNG or JPEG bytes without flipping its rows. */
    public static int image(ByteBuffer encoded, boolean srgb, String name) throws IOException {
        ByteBuffer data = encoded;
        if (!data.isDirect()) {
            data = MemoryUtil.memAlloc(encoded.remaining());
            data.put(encoded.duplicate()).flip();
        }
        try (var stack = MemoryStack.stackPush()) {
            var width = stack.mallocInt(1);
            var height = stack.mallocInt(1);
            var channels = stack.mallocInt(1);
            stbi_set_flip_vertically_on_load_thread(0);
            if (!stbi_info_from_memory(data, width, height, channels)) {
                throw new IOException("Invalid texture " + name + ": " + stbi_failure_reason());
            }
            int limit = glGetInteger(GL_MAX_TEXTURE_SIZE);
            if (width.get(0) > limit || height.get(0) > limit) {
                throw new IOException("Texture " + name + " is " + width.get(0) + "x" + height.get(0)
                        + " but GL_MAX_TEXTURE_SIZE is " + limit);
            }
            ByteBuffer pixels = stbi_load_from_memory(data, width, height, channels, 4);
            if (pixels == null) {
                throw new IOException("Could not decode texture " + name + ": " + stbi_failure_reason());
            }
            try {
                int texture = glGenTextures();
                glBindTexture(GL_TEXTURE_2D, texture);
                try {
                    imageStorage(srgb ? GL_SRGB8_ALPHA8 : GL_RGBA8, width.get(0), height.get(0), GL_RGBA, pixels);
                    return texture;
                } catch (RuntimeException | Error failure) {
                    glDeleteTextures(texture);
                    throw failure;
                }
            } finally {
                stbi_image_free(pixels);
            }
        } finally {
            if (data != encoded) {
                MemoryUtil.memFree(data);
            }
        }
    }

    public static void imageStorage(int format, int width, int height, int channels, ByteBuffer pixels) {
        int buffer = glGetInteger(GL_PIXEL_UNPACK_BUFFER_BINDING);
        int[] fields = {GL_UNPACK_ALIGNMENT, GL_UNPACK_ROW_LENGTH, GL_UNPACK_SKIP_ROWS, GL_UNPACK_SKIP_PIXELS};
        int[] values = new int[fields.length];
        glBindBuffer(GL_PIXEL_UNPACK_BUFFER, 0);
        for (int i = 0; i < fields.length; i++) {
            values[i] = glGetInteger(fields[i]);
            glPixelStorei(fields[i], i == 0 ? 1 : 0);
        }
        try {
            glTexImage2D(GL_TEXTURE_2D, 0, format, width, height, 0, channels, GL_UNSIGNED_BYTE, pixels);
        } finally {
            for (int i = 0; i < fields.length; i++) {
                glPixelStorei(fields[i], values[i]);
            }
            glBindBuffer(GL_PIXEL_UNPACK_BUFFER, buffer);
        }
    }

    public static void enable(int capability, boolean enabled) {
        if (enabled) {
            glEnable(capability);
        } else {
            glDisable(capability);
        }
    }

    public static void blendEnabled(boolean enabled) {
        if (enabled) {
            glEnablei(GL_BLEND, 0);
        } else {
            glDisablei(GL_BLEND, 0);
        }
    }

    public static void blend(int srcRgb, int dstRgb, int srcAlpha, int dstAlpha) {
        blend(GL_FUNC_ADD, GL_FUNC_ADD, srcRgb, dstRgb, srcAlpha, dstAlpha);
    }

    private static void blend(int rgb, int alpha, int srcRgb, int dstRgb, int srcAlpha, int dstAlpha) {
        var caps = GL.getCapabilities();
        if (caps.OpenGL40) {
            glBlendEquationSeparatei(0, rgb, alpha);
            glBlendFuncSeparatei(0, srcRgb, dstRgb, srcAlpha, dstAlpha);
        } else if (caps.GL_ARB_draw_buffers_blend) {
            glBlendEquationSeparateiARB(0, rgb, alpha);
            glBlendFuncSeparateiARB(0, srcRgb, dstRgb, srcAlpha, dstAlpha);
        } else {
            glBlendEquationSeparate(rgb, alpha);
            glBlendFuncSeparate(srcRgb, dstRgb, srcAlpha, dstAlpha);
        }
    }

    /** Restores bindings and draw state touched by the model renderers. */
    public static final class State implements AutoCloseable {
        private final int program = glGetInteger(GL_CURRENT_PROGRAM);
        private final int vao = glGetInteger(GL_VERTEX_ARRAY_BINDING);
        private final int array = glGetInteger(GL_ARRAY_BUFFER_BINDING);
        private final int framebuffer = glGetInteger(GL_DRAW_FRAMEBUFFER_BINDING);
        private final int active = glGetInteger(GL_ACTIVE_TEXTURE);
        private final int[] viewport = new int[4];
        private final boolean[] color = new boolean[4];
        private final int[][] textures;
        private final boolean cull = glIsEnabled(GL_CULL_FACE);
        private final int cullFace = glGetInteger(GL_CULL_FACE_MODE);
        private final int frontFace = glGetInteger(GL_FRONT_FACE);
        private final boolean depth = glIsEnabled(GL_DEPTH_TEST);
        private final boolean depthWrite = glGetBoolean(GL_DEPTH_WRITEMASK);
        private final int depthFunction = glGetInteger(GL_DEPTH_FUNC);
        private final boolean scissor = glIsEnabled(GL_SCISSOR_TEST);
        private final boolean srgb = glIsEnabled(GL_FRAMEBUFFER_SRGB);
        private final boolean blended = glIsEnabledi(GL_BLEND, 0);
        private final int blendRgb = glGetInteger(GL_BLEND_EQUATION_RGB);
        private final int blendAlpha = glGetInteger(GL_BLEND_EQUATION_ALPHA);
        private final int sourceRgb = glGetInteger(GL_BLEND_SRC_RGB);
        private final int destinationRgb = glGetInteger(GL_BLEND_DST_RGB);
        private final int sourceAlpha = glGetInteger(GL_BLEND_SRC_ALPHA);
        private final int destinationAlpha = glGetInteger(GL_BLEND_DST_ALPHA);

        private State(int textureUnits) {
            textures = new int[textureUnits][3];
            glGetIntegerv(GL_VIEWPORT, viewport);
            try (var stack = MemoryStack.stackPush()) {
                var mask = stack.malloc(4);
                glGetBooleani_v(GL_COLOR_WRITEMASK, 0, mask);
                for (int i = 0; i < color.length; i++) {
                    color[i] = mask.get(i) != 0;
                }
            }
            for (int i = 0; i < textures.length; i++) {
                glActiveTexture(GL_TEXTURE0 + i);
                textures[i][0] = glGetInteger(GL_TEXTURE_BINDING_2D);
                textures[i][1] = glGetInteger(GL_TEXTURE_BINDING_BUFFER);
                textures[i][2] = glGetInteger(GL_SAMPLER_BINDING);
                glBindSampler(i, 0);
            }
            glActiveTexture(GL_TEXTURE0);
        }

        @Override
        public void close() {
            for (int i = 0; i < textures.length; i++) {
                glActiveTexture(GL_TEXTURE0 + i);
                glBindTexture(GL_TEXTURE_2D, textures[i][0]);
                glBindTexture(GL_TEXTURE_BUFFER, textures[i][1]);
                glBindSampler(i, textures[i][2]);
            }
            glActiveTexture(active);
            glUseProgram(program);
            glBindVertexArray(vao);
            glBindBuffer(GL_ARRAY_BUFFER, array);
            glBindFramebuffer(GL_DRAW_FRAMEBUFFER, framebuffer);
            glViewport(viewport[0], viewport[1], viewport[2], viewport[3]);
            glColorMaski(0, color[0], color[1], color[2], color[3]);
            enable(GL_CULL_FACE, cull);
            glCullFace(cullFace);
            glFrontFace(frontFace);
            enable(GL_DEPTH_TEST, depth);
            glDepthMask(depthWrite);
            glDepthFunc(depthFunction);
            enable(GL_SCISSOR_TEST, scissor);
            enable(GL_FRAMEBUFFER_SRGB, srgb);
            blend(blendRgb, blendAlpha, sourceRgb, destinationRgb, sourceAlpha, destinationAlpha);
            blendEnabled(blended);
        }
    }
}
