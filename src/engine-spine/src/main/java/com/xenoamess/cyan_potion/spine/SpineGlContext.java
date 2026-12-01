package com.xenoamess.cyan_potion.spine;

import com.badlogic.gdx.Application;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Graphics;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3GL31;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.GL30;
import com.badlogic.gdx.graphics.GL31;
import com.badlogic.gdx.graphics.GL32;
import com.badlogic.gdx.graphics.Mesh;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.glutils.ShaderProgram;
import com.badlogic.gdx.utils.GdxNativesLoader;
import com.xenoamess.cyan_potion.base.GameWindow;
import org.lwjgl.opengl.ARBDrawBuffersBlend;
import org.lwjgl.opengl.GL;
import org.lwjgl.opengl.GL40;

import java.lang.reflect.Proxy;
import java.util.function.Supplier;

import static org.lwjgl.glfw.GLFW.glfwExtensionSupported;
import static org.lwjgl.glfw.GLFW.glfwGetCurrentContext;
import static org.lwjgl.opengl.GL30.*;

final class SpineGlContext {
    private final Thread owner = Thread.currentThread();
    private final long context = glfwGetCurrentContext();
    private final GdxBindings bindings;

    SpineGlContext(GameWindow window) {
        if (context == 0 || context != window.getWindow() || !GL.getCapabilities().OpenGL30) {
            throw new IllegalStateException("Spine requires the engine window's current OpenGL 3.0+ context");
        }
        GdxNativesLoader.load();
        var gl = new FirstDrawBufferGl();
        bindings = new GdxBindings(application(), graphics(window), gl, gl, gl, null, null);
    }

    <T> T use(Supplier<T> operation) {
        return use(operation, false);
    }

    void useForDisposal(Runnable operation) {
        use(() -> {
            operation.run();
            return null;
        }, true);
    }

    void requireCurrentContext() {
        if (Thread.currentThread() != owner || glfwGetCurrentContext() != context) {
            throw new IllegalStateException("Use Spine on the owning game thread with its OpenGL context current");
        }
    }

    private <T> T use(Supplier<T> operation, boolean mayDeleteTextures) {
        requireCurrentContext();
        synchronized (Gdx.class) {
            GdxBindings previous = GdxBindings.current();
            GlState state = GlState.capture();
            try {
                bindings.install();
                return operation.get();
            } finally {
                previous.install();
                state.restore(mayDeleteTextures);
            }
        }
    }

    static <T> T withTextureUpload(Supplier<T> operation) {
        UnpackState state = UnpackState.capture();
        try {
            state.prepareUpload();
            return operation.get();
        } finally {
            state.restore();
        }
    }

    void clearManagedResources() {
        Mesh.clearAllMeshes(bindings.app());
        Texture.clearAllTextures(bindings.app());
        ShaderProgram.clearAllShaderPrograms(bindings.app());
    }

    static void setBlendEquation(int rgb, int alpha) {
        var capabilities = GL.getCapabilities();
        if (capabilities.OpenGL40) {
            GL40.glBlendEquationSeparatei(0, rgb, alpha);
        } else if (capabilities.GL_ARB_draw_buffers_blend) {
            ARBDrawBuffersBlend.glBlendEquationSeparateiARB(0, rgb, alpha);
        } else {
            glBlendEquationSeparate(rgb, alpha);
        }
    }

    private static void setBlendFunction(int srcRgb, int dstRgb, int srcAlpha, int dstAlpha) {
        var capabilities = GL.getCapabilities();
        if (capabilities.OpenGL40) {
            GL40.glBlendFuncSeparatei(0, srcRgb, dstRgb, srcAlpha, dstAlpha);
        } else if (capabilities.GL_ARB_draw_buffers_blend) {
            ARBDrawBuffersBlend.glBlendFuncSeparateiARB(0, srcRgb, dstRgb, srcAlpha, dstAlpha);
        } else {
            glBlendFuncSeparate(srcRgb, dstRgb, srcAlpha, dstAlpha);
        }
    }

    // The batch writes one color output. Keep its blend settings on that draw buffer.
    private static final class FirstDrawBufferGl extends Lwjgl3GL31 {
        @Override
        public void glEnable(int capability) {
            if (capability == GL_BLEND) {
                glEnablei(GL_BLEND, 0);
            } else {
                super.glEnable(capability);
            }
        }

        @Override
        public void glDisable(int capability) {
            if (capability == GL_BLEND) {
                glDisablei(GL_BLEND, 0);
            } else {
                super.glDisable(capability);
            }
        }

        @Override
        public void glBlendFuncSeparate(int srcRgb, int dstRgb, int srcAlpha, int dstAlpha) {
            setBlendFunction(srcRgb, dstRgb, srcAlpha, dstAlpha);
        }
    }

    private static Application application() {
        // libGDX uses this identity to track the GPU resources it creates for the window.
        return (Application) Proxy.newProxyInstance(Application.class.getClassLoader(),
            new Class<?>[]{Application.class}, (proxy, method, args) -> switch (method.getName()) {
                case "getType" -> Application.ApplicationType.Desktop;
                case "hashCode" -> System.identityHashCode(proxy);
                case "equals" -> proxy == args[0];
                default -> throw new UnsupportedOperationException(method.getName());
            });
    }

    private static Graphics graphics(GameWindow window) {
        return (Graphics) Proxy.newProxyInstance(Graphics.class.getClassLoader(),
            new Class<?>[]{Graphics.class}, (proxy, method, args) -> switch (method.getName()) {
                case "getWidth" -> window.getRealWindowWidth();
                case "getHeight" -> window.getRealWindowHeight();
                case "getBackBufferWidth" -> window.getFramebufferWidth();
                case "getBackBufferHeight" -> window.getFramebufferHeight();
                case "isGL30Available" -> true;
                case "supportsExtension" -> glfwExtensionSupported((String) args[0]);
                default -> throw new UnsupportedOperationException(method.getName());
            });
    }

    private record GdxBindings(Application app, Graphics graphics, GL20 gl, GL20 gl20, GL30 gl30, GL31 gl31, GL32 gl32) {
        static GdxBindings current() {
            return new GdxBindings(Gdx.app, Gdx.graphics, Gdx.gl, Gdx.gl20, Gdx.gl30, Gdx.gl31, Gdx.gl32);
        }

        void install() {
            Gdx.app = app;
            Gdx.graphics = graphics;
            Gdx.gl = gl;
            Gdx.gl20 = gl20;
            Gdx.gl30 = gl30;
            Gdx.gl31 = gl31;
            Gdx.gl32 = gl32;
        }
    }

    private record UnpackState(int buffer, int alignment, int rowLength, int skipRows, int skipPixels, int swapBytes) {
        static UnpackState capture() {
            return new UnpackState(glGetInteger(GL_PIXEL_UNPACK_BUFFER_BINDING), glGetInteger(GL_UNPACK_ALIGNMENT),
                glGetInteger(GL_UNPACK_ROW_LENGTH), glGetInteger(GL_UNPACK_SKIP_ROWS),
                glGetInteger(GL_UNPACK_SKIP_PIXELS), glGetInteger(GL_UNPACK_SWAP_BYTES));
        }

        void prepareUpload() {
            if (buffer != 0) {
                glBindBuffer(GL_PIXEL_UNPACK_BUFFER, 0);
            }
            if (alignment != 1) {
                glPixelStorei(GL_UNPACK_ALIGNMENT, 1);
            }
            if (rowLength != 0) {
                glPixelStorei(GL_UNPACK_ROW_LENGTH, 0);
            }
            if (skipRows != 0) {
                glPixelStorei(GL_UNPACK_SKIP_ROWS, 0);
            }
            if (skipPixels != 0) {
                glPixelStorei(GL_UNPACK_SKIP_PIXELS, 0);
            }
            if (swapBytes != GL_FALSE) {
                glPixelStorei(GL_UNPACK_SWAP_BYTES, GL_FALSE);
            }
        }

        void restore() {
            glBindBuffer(GL_PIXEL_UNPACK_BUFFER, buffer);
            glPixelStorei(GL_UNPACK_ALIGNMENT, alignment);
            glPixelStorei(GL_UNPACK_ROW_LENGTH, rowLength);
            glPixelStorei(GL_UNPACK_SKIP_ROWS, skipRows);
            glPixelStorei(GL_UNPACK_SKIP_PIXELS, skipPixels);
            glPixelStorei(GL_UNPACK_SWAP_BYTES, swapBytes);
        }
    }

    private record GlState(int activeTexture, int texture, int program, int vao, int arrayBuffer,
                           boolean blending, boolean depthMask, int srcRgb, int dstRgb, int srcAlpha, int dstAlpha,
                           int equationRgb, int equationAlpha) {
        static GlState capture() {
            int activeTexture = glGetInteger(GL_ACTIVE_TEXTURE);
            glActiveTexture(GL_TEXTURE0);
            return new GlState(activeTexture, glGetInteger(GL_TEXTURE_BINDING_2D), glGetInteger(GL_CURRENT_PROGRAM),
                glGetInteger(GL_VERTEX_ARRAY_BINDING), glGetInteger(GL_ARRAY_BUFFER_BINDING),
                glIsEnabledi(GL_BLEND, 0), glGetBoolean(GL_DEPTH_WRITEMASK),
                glGetInteger(GL_BLEND_SRC_RGB), glGetInteger(GL_BLEND_DST_RGB), glGetInteger(GL_BLEND_SRC_ALPHA),
                glGetInteger(GL_BLEND_DST_ALPHA), glGetInteger(GL_BLEND_EQUATION_RGB), glGetInteger(GL_BLEND_EQUATION_ALPHA));
        }

        void restore(boolean mayDeleteTextures) {
            glActiveTexture(GL_TEXTURE0);
            boolean deleted = mayDeleteTextures && texture != 0 && !glIsTexture(texture);
            glBindTexture(GL_TEXTURE_2D, deleted ? 0 : texture);
            glActiveTexture(activeTexture);
            glUseProgram(program);
            glBindVertexArray(vao);
            glBindBuffer(GL_ARRAY_BUFFER, arrayBuffer);
            glDepthMask(depthMask);
            setBlendFunction(srcRgb, dstRgb, srcAlpha, dstAlpha);
            setBlendEquation(equationRgb, equationAlpha);
            if (blending) {
                glEnablei(GL_BLEND, 0);
            } else {
                glDisablei(GL_BLEND, 0);
            }
        }
    }
}
