package com.xenoamess.cyan_potion.base;

import com.xenoamess.cyan_potion.base.exceptions.FailToCreateGLFWWindowException;
import com.xenoamess.cyan_potion.base.game_window_components.AbstractGameWindowComponent;
import com.xenoamess.cyan_potion.base.io.input.keyboard.KeyboardEvent;
import com.xenoamess.cyan_potion.base.render.Bindable;
import com.xenoamess.cyan_potion.base.render.Model;
import com.xenoamess.cyan_potion.base.render.Texture;
import com.xenoamess.cyan_potion.base.setting_file.GameSettings;
import com.xenoamess.cyan_potion.base.setting_file.SettingFileParsers;
import com.xenoamess.cyan_potion.base.visual.Colors;
import com.xenoamess.cyan_potion.i18n.Catalog;
import com.xenoamess.cyan_potion.i18n.I18n;
import com.xenoamess.x8l.X8lTree;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.junit.jupiter.api.io.TempDir;
import org.lwjgl.BufferUtils;
import org.lwjgl.glfw.GLFW;
import org.lwjgl.glfw.GLFWErrorCallback;
import org.lwjgl.glfw.GLFWJoystickCallback;
import org.lwjgl.opengl.GL;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GL30;
import org.lwjgl.opengl.GL33;
import org.lwjgl.system.Configuration;
import org.lwjgl.system.MemoryStack;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;
import static org.lwjgl.glfw.GLFW.GLFW_FALSE;
import static org.lwjgl.glfw.GLFW.GLFW_INVALID_VALUE;
import static org.lwjgl.glfw.GLFW.GLFW_NOT_INITIALIZED;
import static org.lwjgl.glfw.GLFW.GLFW_VISIBLE;
import static org.lwjgl.glfw.GLFW.glfwCreateWindow;
import static org.lwjgl.glfw.GLFW.glfwDefaultWindowHints;
import static org.lwjgl.glfw.GLFW.glfwDestroyWindow;
import static org.lwjgl.glfw.GLFW.glfwGetCurrentContext;
import static org.lwjgl.glfw.GLFW.glfwGetError;
import static org.lwjgl.glfw.GLFW.glfwGetPlatform;
import static org.lwjgl.glfw.GLFW.glfwGetPrimaryMonitor;
import static org.lwjgl.glfw.GLFW.glfwGetVideoMode;
import static org.lwjgl.glfw.GLFW.glfwGetWindowMonitor;
import static org.lwjgl.glfw.GLFW.GLFW_CONNECTED;
import static org.lwjgl.glfw.GLFW.glfwInit;
import static org.lwjgl.glfw.GLFW.nglfwSetJoystickCallback;
import static org.lwjgl.glfw.GLFW.glfwMakeContextCurrent;
import static org.lwjgl.glfw.GLFW.glfwSetErrorCallback;
import static org.lwjgl.glfw.GLFW.glfwSetWindowSize;
import static org.lwjgl.glfw.GLFW.glfwTerminate;
import static org.lwjgl.glfw.GLFW.glfwWaitEventsTimeout;
import static org.lwjgl.glfw.GLFW.glfwWindowHint;
import static org.lwjgl.opengl.GL11.GL_COLOR_BUFFER_BIT;
import static org.lwjgl.opengl.GL11.GL_MAX_TEXTURE_SIZE;
import static org.lwjgl.opengl.GL11.GL_NO_ERROR;
import static org.lwjgl.opengl.GL11.GL_RGBA;
import static org.lwjgl.opengl.GL11.GL_TEXTURE_2D;
import static org.lwjgl.opengl.GL11.GL_TEXTURE_BINDING_2D;
import static org.lwjgl.opengl.GL11.GL_UNSIGNED_BYTE;
import static org.lwjgl.opengl.GL11.GL_VIEWPORT;
import static org.lwjgl.opengl.GL11.glBindTexture;
import static org.lwjgl.opengl.GL11.glClear;
import static org.lwjgl.opengl.GL11.glClearColor;
import static org.lwjgl.opengl.GL11.glDeleteTextures;
import static org.lwjgl.opengl.GL11.glGenTextures;
import static org.lwjgl.opengl.GL11.glGetError;
import static org.lwjgl.opengl.GL11.glGetInteger;
import static org.lwjgl.opengl.GL11.glGetIntegerv;
import static org.lwjgl.opengl.GL11.glGetTexImage;
import static org.lwjgl.opengl.GL11.glIsTexture;
import static org.lwjgl.opengl.GL11.glReadPixels;
import static org.lwjgl.opengl.GL11.glTexImage2D;

@EnabledIfEnvironmentVariable(named = "CYAN_POTION_NATIVE_TESTS", matches = "true")
class GameWindowLifecycleTest {
    @Test
    void hiddenWindowFollowsLanguageAndDebugReload(@TempDir Path directory) throws Exception {
        var settings = new GameSettings(null);
        settings.setDebug(true);
        settings.setSettingLanguage("en");
        settings.setTextFilePath(directory.toString());
        Files.writeString(Files.createDirectory(directory.resolve("en")).resolve("ui.json"),
                "{\"window-test\":\"Window\"}");
        Path file = Files.writeString(Files.createDirectory(directory.resolve("zh-CN")).resolve("ui.json"),
                "{\"window-test\":\"窗口\"}");
        try (GameWindow window = createWindow(settings)) {
            var manager = window.getGameManager();
            manager.loadText();
            manager.getGameWindowComponentTree().init();
            window.init();
            assertEquals("Window", GLFW.glfwGetWindowTitle(window.getWindow()));
            assertTrue(manager.getI18n().setLanguage("zh-CN"));
            window.update();
            assertEquals("窗口", GLFW.glfwGetWindowTitle(window.getWindow()));
            Files.writeString(file, "{\"window-test\":\"本地修改\"}");
            new KeyboardEvent(window.getWindow(), GLFW.GLFW_KEY_F5, 0, GLFW.GLFW_PRESS, 0).apply(manager);
            window.update();
            assertEquals("本地修改", GLFW.glfwGetWindowTitle(window.getWindow()));
            assertFalse(window.isShowing());
        }
    }

    @Test
    void queriesTheDriverTextureLimitAfterAnEarlierQueryWithoutAContext() throws Exception {
        try (GameWindow window = createWindow()) {
            var resources = window.getResourceManager();
            assertEquals(Long.MAX_VALUE, resources.getMaxTextureSize());

            window.init();
            long maxSide = glGetInteger(GL_MAX_TEXTURE_SIZE);
            assertTrue(maxSide > 0);
            assertEquals(maxSide * maxSide, resources.getMaxTextureSize());
            assertDrawsRedPixel(window);

            var workerLimit = CompletableFuture.supplyAsync(resources::getMaxTextureSize);
            assertEquals(maxSide * maxSide, workerLimit.get(5, TimeUnit.SECONDS));
            window.close();
            assertEquals(maxSide * maxSide, resources.getMaxTextureSize());
        }
    }

    @Test
    void resizesDrawsAndClosesWithARealContext() {
        GameWindow window = createWindow();
        try {
            window.init();
            window.showWindow();
            glfwSetWindowSize(window.getWindow(), 431, 257);
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(2);
            while ((window.getRealWindowWidth() != 431 || window.getRealWindowHeight() != 257)
                    && System.nanoTime() < deadline) {
                glfwWaitEventsTimeout(0.01);
            }
            window.pollEvents();
            assertEquals(431, window.getRealWindowWidth());
            assertEquals(257, window.getRealWindowHeight());
            assertDrawsRedPixel(window);
        } finally {
            window.close();
        }
        assertEquals(0L, window.getWindow());
        window.close();

        try {
            window.setRealWindowSize(320, 180);
            window.init();
            assertEquals(6, Model.COMMON_MODEL.getDrawCount());
            assertEquals(GL_NO_ERROR, glGetError());
        } finally {
            window.close();
        }
    }

    @Test
    void startupUsesConfiguredClientSizeForADifferentLogicalCanvas() {
        try (GameWindow window = createWindow()) {
            GameManager manager = window.getGameManager();
            GameSettings settings = manager.getDataCenter().getGameSettings();
            settings.setLogicWindowWidth(1280);
            settings.setLogicWindowHeight(800);
            settings.setRealWindowWidth(360);
            settings.setRealWindowHeight(260);
            settings.setAutoShowGameWindowAfterInit(false);

            manager.initGameWindow();

            assertEquals(1280, window.getLogicWindowWidth());
            assertEquals(800, window.getLogicWindowHeight());
            assertEquals(360, window.getRealWindowWidth());
            assertEquals(260, window.getRealWindowHeight());
            assertDrawsRedPixel(window);
        }
    }

    @Test
    void fitsOversizedStartupWindowsToTheNativeMonitorInBothModes() {
        assertTrue(glfwInit());
        int displayWidth;
        int displayHeight;
        try {
            var desktop = glfwGetVideoMode(glfwGetPrimaryMonitor());
            assertNotNull(desktop);
            displayWidth = desktop.width();
            displayHeight = desktop.height();
        } finally {
            glfwTerminate();
        }

        for (boolean fullScreen : new boolean[]{false, true}) {
            int logicalWidth = 2 * displayWidth;
            int logicalHeight = fullScreen ? 2 * displayHeight : displayHeight;
            String tree = "<settingFile settingFormatVersion=0.3.0><views logicWindowWidth=" + logicalWidth
                    + " logicWindowHeight=" + logicalHeight + " realWindowWidth=" + logicalWidth
                    + " fullScreen=" + (fullScreen ? "1" : "0") + ">>>";
            var settings = SettingFileParsers.parseForWindowStartup(X8lTree.load(tree));
            settings.setAutoShowGameWindowAfterInit(false);
            try (GameWindow window = createWindow(settings)) {
                window.getGameManager().initGameWindow();
                assertEquals(displayWidth, settings.getRealWindowWidth());
                assertEquals(fullScreen ? displayHeight : displayHeight / 2, settings.getRealWindowHeight());
                assertEquals(logicalWidth, window.getLogicWindowWidth());
                assertEquals(logicalHeight, window.getLogicWindowHeight());
                assertEquals(fullScreen, glfwGetWindowMonitor(window.getWindow()) != 0);
                assertDrawsRedPixel(window);
            }
        }
    }

    @Test
    void failedTextureBindingUnbindsTheDrawShader() {
        try (GameWindow window = createWindow()) {
            window.init();
            var failure = new IllegalStateException("texture binding failed");
            Bindable bindable = new Bindable() {
                @Override
                public void bind(int sampler) {
                    assertEquals(window.getShader().getProgramObject(), glGetInteger(GL20.GL_CURRENT_PROGRAM));
                    throw failure;
                }

                @Override
                public void unbind() {
                    throw new AssertionError("A failed binding has not acquired a draw resource");
                }
            };

            assertSame(failure, assertThrows(IllegalStateException.class,
                    () -> window.drawBindableRelativeCenter(bindable, 160, 90, 40, 40)));
            assertEquals(0, failure.getSuppressed().length);
            assertEquals(0, glGetInteger(GL20.GL_CURRENT_PROGRAM), "shader after binding failure");
            assertDrawsRedPixel(window);
        }
    }

    @Test
    void failedModelDrawUnbindsTheTextureAndShaderAndRetainsItsFailure() {
        try (GameWindow window = createWindow()) {
            window.init();
            int texture = glGenTextures();
            try {
                var failure = new IllegalStateException("model draw failed");
                var cleanup = new IllegalArgumentException("texture cleanup failed");
                Bindable bindable = new Bindable() {
                    @Override
                    public void bind(int sampler) {
                        glBindTexture(GL_TEXTURE_2D, texture);
                    }

                    @Override
                    public void unbind() {
                        Bindable.super.unbind();
                        throw cleanup;
                    }
                };
                Model model = new Model() {
                    @Override
                    public void render() {
                        assertEquals(texture, glGetInteger(GL_TEXTURE_BINDING_2D));
                        throw failure;
                    }
                };

                assertSame(failure, assertThrows(IllegalStateException.class,
                        () -> window.drawBindableRelativeCenter(bindable, 160, 90, 40, 40, model)));
                assertAll(
                        () -> assertEquals(0, glGetInteger(GL_TEXTURE_BINDING_2D), "texture after draw failure"),
                        () -> assertEquals(0, glGetInteger(GL20.GL_CURRENT_PROGRAM), "shader after draw failure"),
                        () -> assertArrayEquals(new Throwable[]{cleanup}, failure.getSuppressed()));
                assertDrawsRedPixel(window);
            } finally {
                glDeleteTextures(texture);
            }
        }
    }

    @Test
    void drawsRotatedAndUnrotatedPicturesInTheSameWindow() {
        try (GameWindow window = createWindow(); MemoryStack stack = MemoryStack.stackPush()) {
            window.init();
            window.setLogicWindowSize(160, 120);
            GL11.glViewport(0, 0, 160, 120);
            GL11.glDrawBuffer(GL11.GL_BACK);
            GL11.glReadBuffer(GL11.GL_BACK);
            glClearColor(0, 0, 0, 1);
            int program = window.getShader().getProgramObject();
            int projection = GL20.glGetUniformLocation(program, "projection");
            float[] uniform = new float[16];
            var texture = window.getResourceManager().fetchResource(Texture.class,
                    Texture.STRING_PURE_COLOR, "picture-projection-test", "1,0,0,1");
            try (texture) {
                var red = stack.bytes((byte) 255, (byte) 0, (byte) 0, (byte) 255);
                texture.bake(1, 1, red);
                var pixel = stack.malloc(4);
                float angle = (float) Math.toRadians(45);
                float[] rotations = {angle, 0f, angle, -angle, 0f, -angle};
                int[] expectedEdges = {1, 2, 1, 3, 2, 3};
                int[][] samples = {{80, 60}, {101, 81}, {112, 60}, {101, 39}};

                for (int draw = 0; draw < rotations.length; draw++) {
                    float rotation = rotations[draw];
                    float width = draw < 3 ? 96f : 104f;
                    var horizontal = new Vector3f(width, 0, 0).rotateZ(rotation);
                    var vertical = new Vector3f(0, 32, 0).rotateZ(rotation);
                    glClear(GL_COLOR_BUFFER_BIT);
                    window.drawBindableRelativeCenter(texture, 80, 60, width, 32,
                            Model.COMMON_MODEL, Colors.WHITE, rotation);
                    GL20.glGetUniformfv(program, projection, uniform);
                    assertEquals(horizontal.x / 160, uniform[0], 0f);
                    assertEquals(horizontal.y / 120, uniform[1], 0f);
                    assertEquals(vertical.x / 160, uniform[4], 0f);
                    assertEquals(vertical.y / 120, uniform[5], 0f);

                    for (int sample = 0; sample < samples.length; sample++) {
                        glReadPixels(samples[sample][0], samples[sample][1], 1, 1, GL_RGBA, GL_UNSIGNED_BYTE, pixel);
                        int expected = sample == 0 || sample == expectedEdges[draw] ? 255 : 0;
                        assertEquals(expected, Byte.toUnsignedInt(pixel.get(0)), "draw " + draw + ", sample " + sample);
                    }
                }
                assertEquals(GL_NO_ERROR, glGetError());
            }
        }
    }

    @Test
    void drawsWithTheTextureParametersAndRestoresCallerSamplers() {
        try (GameWindow window = createWindow(); MemoryStack stack = MemoryStack.stackPush()) {
            window.init();
            var capabilities = GL.getCapabilities();
            assumeTrue(capabilities.OpenGL33 || capabilities.GL_ARB_sampler_objects);
            window.bindGlViewportToFullWindow();
            glClearColor(0, 0, 0, 1);
            Texture texture = window.getResourceManager().fetchResource(Texture.class,
                    Texture.STRING_PURE_COLOR, "window-sampler-test", "0,1,0,1");
            int mipmap = GL33.glGenSamplers();
            int other = GL33.glGenSamplers();
            try (texture) {
                var pixels = stack.malloc(16);
                for (int i = 0; i < 4; i++) {
                    pixels.put((byte) 0).put((byte) 255).put((byte) 0).put((byte) 255);
                }
                texture.bake(2, 2, pixels.flip());
                GL33.glSamplerParameteri(mipmap, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_NEAREST_MIPMAP_NEAREST);
                GL33.glBindSampler(1, other);

                assertEquals(255, drawAndReadGreen(window, texture, stack), "normal texture green");

                GL33.glBindSampler(0, mipmap);
                texture.bind();
                assertEquals(mipmap, glGetInteger(GL33.GL_SAMPLER_BINDING), "low-level texture binding");
                Bindable bindable = new Bindable() {
                    @Override
                    public void bind(int sampler) {
                        texture.bind(sampler);
                        GL13.glActiveTexture(GL13.GL_TEXTURE1);
                    }

                    @Override
                    public void unbind() {
                        GL13.glActiveTexture(GL13.GL_TEXTURE0);
                        texture.unbind();
                        GL13.glActiveTexture(GL13.GL_TEXTURE1);
                    }
                };
                assertAll(
                        () -> assertEquals(255, drawAndReadGreen(window, bindable, stack), "green with caller sampler"),
                        () -> assertCallerSamplers(mipmap, other));

                var failure = new IllegalStateException("model failed under sampler scope");
                Model model = new Model() {
                    @Override
                    public void render() {
                        assertCallerSamplers(0, other);
                        throw failure;
                    }
                };
                assertSame(failure, assertThrows(IllegalStateException.class,
                        () -> window.drawBindableRelativeCenter(bindable, 160, 90, 40, 40, model)));
                assertCallerSamplers(mipmap, other);

                Model deletesCallerSampler = new Model() {
                    @Override
                    public void render() {
                        GL33.glDeleteSamplers(mipmap);
                    }
                };
                window.drawBindableRelativeCenter(bindable, 160, 90, 40, 40, deletesCallerSampler);
                assertCallerSamplers(0, other);
            } finally {
                GL33.glDeleteSamplers(mipmap);
                GL33.glDeleteSamplers(other);
            }
        }
    }

    @Test
    void drawsResidentTextureLayersInOrderAndRestoresStateBeforeTheNextDraw() {
        try (GameWindow window = createWindow(); MemoryStack stack = MemoryStack.stackPush()) {
            window.init();
            var capabilities = GL.getCapabilities();
            assumeTrue(capabilities.OpenGL33 || capabilities.GL_ARB_sampler_objects);
            window.bindGlViewportToFullWindow();
            glClearColor(0, 0, 0, 1);
            GL11.glEnable(GL11.GL_BLEND);
            GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
            var resources = window.getResourceManager();
            try (Texture ground = resources.fetchResource(Texture.class, Texture.STRING_PURE_COLOR, "layer-ground", "1,1,1,1");
                 Texture overlay = resources.fetchResource(Texture.class, Texture.STRING_PURE_COLOR, "layer-overlay", "1,1,1,1");
                 Texture cold = resources.fetchResource(Texture.class, Texture.STRING_PURE_COLOR, "layer-cold", "1,1,1,1")) {
                ground.bake(1, 1, stack.bytes((byte) 35, (byte) 70, (byte) 190, (byte) 255));
                overlay.bake(1, 1, stack.bytes((byte) 210, (byte) 80, (byte) 12, (byte) 85));
                var layers = new ArrayList<Bindable>(Arrays.asList(ground, null, overlay, overlay));
                int sampler = GL33.glGenSamplers();
                int other = GL33.glGenSamplers();
                try {
                    GL33.glSamplerParameteri(sampler, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_NEAREST_MIPMAP_NEAREST);
                    GL33.glBindSampler(0, sampler);
                    GL33.glBindSampler(1, other);
                    int width = window.getFramebufferWidth();
                    int height = window.getFramebufferHeight();
                    var expected = BufferUtils.createByteBuffer(width * height * 4);
                    var actual = BufferUtils.createByteBuffer(expected.capacity());
                    glClear(GL_COLOR_BUFFER_BIT);
                    for (Bindable layer : layers) {
                        window.drawBindableRelativeCenter(layer, 15.25f, 24.5f, 50.75f, 50.75f);
                    }
                    window.drawBindableRelativeCenter(ground, 38, 38, 16, 16);
                    glReadPixels(0, 0, width, height, GL_RGBA, GL_UNSIGNED_BYTE, expected);

                    glClear(GL_COLOR_BUFFER_BIT);
                    assertFalse(window.tryDrawResidentTextureLayers(new ArrayList<>(List.of(ground, cold)),
                            15.25f, 24.5f, 50.75f));
                    assertFalse(window.tryDrawResidentTextureLayers(new ArrayList<>(List.of(ground, (Bindable) unit -> {
                        throw new AssertionError("custom binding belongs to the ordinary draw path");
                    })), 15.25f, 24.5f, 50.75f));
                    var background = stack.malloc(4);
                    glReadPixels(15, height - 25, 1, 1, GL_RGBA, GL_UNSIGNED_BYTE, background);
                    assertEquals(0, background.get(0), "fallback does not submit a partial tile");
                    assertTrue(window.tryDrawResidentTextureLayers(layers, 15.25f, 24.5f, 50.75f));
                    assertEquals(GL13.GL_TEXTURE0, glGetInteger(GL13.GL_ACTIVE_TEXTURE));
                    GL13.glActiveTexture(GL13.GL_TEXTURE1);
                    assertCallerSamplers(sampler, other);
                    GL13.glActiveTexture(GL13.GL_TEXTURE0);
                    assertEquals(0, glGetInteger(GL20.GL_CURRENT_PROGRAM));
                    assertEquals(0, glGetInteger(GL11.GL_TEXTURE_BINDING_2D));
                    window.drawBindableRelativeCenter(ground, 38, 38, 16, 16);
                    glReadPixels(0, 0, width, height, GL_RGBA, GL_UNSIGNED_BYTE, actual);
                    assertTrue(expected.equals(actual), "layered tile and later entity pixels");
                } finally {
                    GL33.glDeleteSamplers(sampler);
                    GL33.glDeleteSamplers(other);
                }
            }
        }
    }

    private static int drawAndReadGreen(GameWindow window, Bindable bindable, MemoryStack stack) {
        glClear(GL_COLOR_BUFFER_BIT);
        window.drawBindableRelativeCenter(bindable, 160, 90, 40, 40);
        var pixel = stack.malloc(4);
        glReadPixels(window.getFramebufferWidth() / 2, window.getFramebufferHeight() / 2,
                1, 1, GL_RGBA, GL_UNSIGNED_BYTE, pixel);
        return Byte.toUnsignedInt(pixel.get(1));
    }

    private static void assertCallerSamplers(int unitZero, int unitOne) {
        assertEquals(GL13.GL_TEXTURE1, glGetInteger(GL13.GL_ACTIVE_TEXTURE));
        assertEquals(unitOne, glGetInteger(GL33.GL_SAMPLER_BINDING));
        GL13.glActiveTexture(GL13.GL_TEXTURE0);
        try {
            assertEquals(unitZero, glGetInteger(GL33.GL_SAMPLER_BINDING));
            assertEquals(GL_NO_ERROR, glGetError());
        } finally {
            GL13.glActiveTexture(GL13.GL_TEXTURE1);
        }
    }

    @Test
    void modelUploadAndDrawPreserveTheCallerVertexArray() {
        try (GameWindow window = createWindow(); Model model = new Model()) {
            window.init();
            var capabilities = GL.getCapabilities();
            assumeTrue(capabilities.OpenGL30 || capabilities.GL_ARB_vertex_array_object);

            int vao = GL30.glGenVertexArrays();
            int vertexBuffer = GL15.glGenBuffers();
            int indexBuffer = GL15.glGenBuffers();
            try {
                GL30.glBindVertexArray(vao);
                GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, vertexBuffer);
                GL15.glBufferData(GL15.GL_ARRAY_BUFFER, new float[]{0, 0, 1, 1}, GL15.GL_STATIC_DRAW);
                GL20.glVertexAttribPointer(0, 2, GL20.GL_FLOAT, false, 0, 0);
                GL20.glEnableVertexAttribArray(0);
                GL15.glBindBuffer(GL15.GL_ELEMENT_ARRAY_BUFFER, indexBuffer);
                GL15.glBufferData(GL15.GL_ELEMENT_ARRAY_BUFFER, new int[]{0, 1}, GL15.GL_STATIC_DRAW);

                float[] vertices = Model.getCommonVerticesFloatArray();
                float[] uv = Model.getCommonTextureFloatArray();
                int[] indices = Model.getCommonIndicesIntArray();
                model.init(vertices, uv, indices);
                assertVertexArray(vao, vertexBuffer, indexBuffer);
                assertDrawsRedPixel(window, model);
                assertVertexArray(vao, vertexBuffer, indexBuffer);

                int modelVertexBuffer = model.getVertexObject();
                int modelIndexBuffer = model.getIndexObject();
                model.close();
                assertFalse(GL15.glIsBuffer(modelVertexBuffer));
                assertFalse(GL15.glIsBuffer(modelIndexBuffer));
                assertThrows(NullPointerException.class, () -> model.init(null, uv, indices));
                assertEquals(Model.INITIALIZED_VALUE, model.getDrawCount());
                model.init(vertices, uv, indices);
                assertDrawsRedPixel(window, model);
                assertVertexArray(vao, vertexBuffer, indexBuffer);
            } finally {
                GL30.glBindVertexArray(0);
                GL30.glDeleteVertexArrays(vao);
                GL15.glDeleteBuffers(vertexBuffer);
                GL15.glDeleteBuffers(indexBuffer);
            }
        }
    }

    @Test
    void restoresCallerVertexArraysWhenTheWindowHasNoVaoSupport() {
        var extensionFilter = Configuration.OPENGL_EXTENSION_FILTER.get();
        Configuration.OPENGL_EXTENSION_FILTER.set("OpenGL30,GL_ARB_vertex_array_object");
        try (GameWindow window = createWindow(); Model model = new Model()) {
            window.init();
            var capabilities = GL.getCapabilities();
            assertFalse(capabilities.OpenGL30 || capabilities.GL_ARB_vertex_array_object);
            model.init(Model.getCommonVerticesFloatArray(), Model.getCommonTextureFloatArray(),
                    Model.getCommonIndicesIntArray());

            int[] buffers = new int[4];
            GL15.glGenBuffers(buffers);
            try {
                GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, buffers[0]);
                GL15.glBufferData(GL15.GL_ARRAY_BUFFER, 64L, GL15.GL_STATIC_DRAW);
                GL20.glVertexAttribPointer(0, 2, GL11.GL_SHORT, true, 12, 4L);
                GL20.glEnableVertexAttribArray(0);
                GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, buffers[1]);
                GL15.glBufferData(GL15.GL_ARRAY_BUFFER, 64L, GL15.GL_STATIC_DRAW);
                GL20.glVertexAttribPointer(1, 3, GL11.GL_FLOAT, false, 16, 8L);
                GL20.glDisableVertexAttribArray(1);
                GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, buffers[2]);
                GL15.glBindBuffer(GL15.GL_ELEMENT_ARRAY_BUFFER, buffers[3]);
                var first = VertexAttribute.capture(0);
                var second = VertexAttribute.capture(1);
                assertEquals(GL_NO_ERROR, glGetError());

                assertDrawsRedPixel(window, model);
                assertDrawsRedPixel(window);

                assertAll(
                        () -> assertEquals(buffers[2], glGetInteger(GL15.GL_ARRAY_BUFFER_BINDING), "array buffer"),
                        () -> assertEquals(buffers[3], glGetInteger(GL15.GL_ELEMENT_ARRAY_BUFFER_BINDING), "index buffer"),
                        () -> assertEquals(first, VertexAttribute.capture(0), "attribute zero"),
                        () -> assertEquals(second, VertexAttribute.capture(1), "attribute one"),
                        () -> assertEquals(0, glGetInteger(GL11.GL_CLIENT_ATTRIB_STACK_DEPTH)));

                int maxDepth = glGetInteger(GL11.GL_MAX_CLIENT_ATTRIB_STACK_DEPTH);
                for (int depth = 0; depth < maxDepth; depth++) {
                    GL11.glPushClientAttrib(GL11.GL_CLIENT_VERTEX_ARRAY_BIT);
                }
                try {
                    assertThrows(IllegalStateException.class, model::render);
                    assertEquals(maxDepth, glGetInteger(GL11.GL_CLIENT_ATTRIB_STACK_DEPTH));
                    assertEquals(buffers[2], glGetInteger(GL15.GL_ARRAY_BUFFER_BINDING));
                    assertEquals(buffers[3], glGetInteger(GL15.GL_ELEMENT_ARRAY_BUFFER_BINDING));
                    assertEquals(first, VertexAttribute.capture(0));
                    assertEquals(second, VertexAttribute.capture(1));
                    assertEquals(GL_NO_ERROR, glGetError());
                } finally {
                    for (int depth = 0; depth < maxDepth; depth++) {
                        GL11.glPopClientAttrib();
                    }
                }
            } finally {
                GL15.glDeleteBuffers(buffers);
            }
        } finally {
            Configuration.OPENGL_EXTENSION_FILTER.set(extensionFilter);
        }
    }

    private record VertexAttribute(int enabled, int buffer, int size, int type, int normalized, int stride,
                                   long pointer) {
        static VertexAttribute capture(int index) {
            return new VertexAttribute(GL20.glGetVertexAttribi(index, GL20.GL_VERTEX_ATTRIB_ARRAY_ENABLED),
                    GL20.glGetVertexAttribi(index, GL15.GL_VERTEX_ATTRIB_ARRAY_BUFFER_BINDING),
                    GL20.glGetVertexAttribi(index, GL20.GL_VERTEX_ATTRIB_ARRAY_SIZE),
                    GL20.glGetVertexAttribi(index, GL20.GL_VERTEX_ATTRIB_ARRAY_TYPE),
                    GL20.glGetVertexAttribi(index, GL20.GL_VERTEX_ATTRIB_ARRAY_NORMALIZED),
                    GL20.glGetVertexAttribi(index, GL20.GL_VERTEX_ATTRIB_ARRAY_STRIDE),
                    GL20.glGetVertexAttribPointer(index, GL20.GL_VERTEX_ATTRIB_ARRAY_POINTER));
        }
    }

    @Test
    void uploadsLargeModelsAndDrawsTheLastIndexedVertices() {
        try (GameWindow window = createWindow(); Model model = new Model()) {
            window.init();
            int vertexCount = 10_000;
            float[] positions = new float[vertexCount * 3];
            float[] coordinates = new float[vertexCount * 2];
            int[] indices = new int[30_000];

            float[] quadPositions = Model.getCommonVerticesFloatArray();
            float[] quadCoordinates = Model.getCommonTextureFloatArray();
            int[] quadIndices = Model.getCommonIndicesIntArray();
            int firstQuadVertex = vertexCount - quadPositions.length / 3;
            System.arraycopy(quadPositions, 0, positions, firstQuadVertex * 3, quadPositions.length);
            System.arraycopy(quadCoordinates, 0, coordinates, firstQuadVertex * 2, quadCoordinates.length);
            for (int i = 0; i < quadIndices.length; i++) {
                indices[indices.length - quadIndices.length + i] = firstQuadVertex + quadIndices[i];
            }

            int callerBuffer = GL15.glGenBuffers();
            try {
                GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, callerBuffer);
                model.init(positions, coordinates, indices);
                assertEquals(callerBuffer, glGetInteger(GL15.GL_ARRAY_BUFFER_BINDING));
                assertEquals(indices.length, model.getDrawCount());

                assertArrayBufferSize(model.getVertexObject(), positions.length * Float.BYTES);
                assertArrayBufferSize(model.getTextureCoordObject(), coordinates.length * Float.BYTES);
                assertArrayBufferSize(model.getIndexObject(), indices.length * Integer.BYTES);
                GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, callerBuffer);
                assertDrawsRedPixel(window, model);
            } finally {
                GL15.glDeleteBuffers(callerBuffer);
            }
        }
    }

    @Test
    void rejectsOutOfBoundsModelIndicesBeforePublishingBuffersAndAllowsRetry() {
        try (GameWindow window = createWindow(); Model model = new Model()) {
            window.init();
            float[] positions = Model.getCommonVerticesFloatArray();
            float[] coordinates = Model.getCommonTextureFloatArray();
            int unavailableVertex = positions.length / 3;

            assertAll(
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> model.init(positions, coordinates, new int[]{0, 1, unavailableVertex})),
                    () -> assertEquals(Model.INITIALIZED_VALUE, model.getDrawCount(), "draw count after rejected model"),
                    () -> assertEquals(Model.INITIALIZED_VALUE, model.getIndexObject(), "index buffer after rejected model"));

            model.init(Arrays.copyOf(positions, positions.length + 1),
                    Arrays.copyOf(coordinates, coordinates.length + 1), Model.getCommonIndicesIntArray());
            assertDrawsRedPixel(window, model);
            try (Model empty = new Model(new float[0], new float[0], new int[0])) {
                assertEquals(0, empty.getDrawCount());
                assertEquals(GL_NO_ERROR, glGetError());
            }
        }
    }

    @Test
    void commonModelUsesEachWindowsContextAndSurvivesClosingTheOtherWindow() {
        assertTrue(glfwInit());
        try (GameWindow first = createWindow(); GameWindow second = createWindow()) {
            first.init();
            var firstCapabilities = GL.getCapabilities();
            int firstBuffer = Model.COMMON_MODEL.getVertexObject();
            assertTrue(GL15.glIsBuffer(firstBuffer));
            assertDrawsRedPixel(first, Model.COMMON_MODEL);

            second.init();
            assertEquals(second.getWindow(), glfwGetCurrentContext());
            GL.createCapabilities();
            boolean secondHasItsBuffer = GL15.glIsBuffer(Model.COMMON_MODEL.getVertexObject());
            if (secondHasItsBuffer) {
                assertEquals(6, Model.COMMON_MODEL.getDrawCount());
                assertDrawsRedPixel(second);
            }

            second.close();
            assertEquals(first.getWindow(), glfwGetCurrentContext());
            assertSame(firstCapabilities, GL.getCapabilities());
            assertAll(
                    () -> assertTrue(secondHasItsBuffer, "second context owns a vertex buffer"),
                    () -> assertEquals(6, Model.COMMON_MODEL.getDrawCount(), "first model after closing the second window"),
                    () -> assertEquals(firstBuffer, Model.COMMON_MODEL.getVertexObject(), "first context's vertex buffer"));
            assertTrue(GL15.glIsBuffer(firstBuffer));
            assertDrawsRedPixel(first);
        } finally {
            glfwMakeContextCurrent(0);
            GL.setCapabilities(null);
            glfwTerminate();
        }
        assertEquals(Model.INITIALIZED_VALUE, Model.COMMON_MODEL.getDrawCount());
    }

    @Test
    void rejectsForeignContextOperationsOnACustomModel() {
        assertTrue(glfwInit());
        try (GameWindow first = createWindow(); GameWindow second = createWindow()) {
            first.init();
            float[] positions = Model.getCommonVerticesFloatArray();
            float[] coordinates = Model.getCommonTextureFloatArray();
            int[] indices = Model.getCommonIndicesIntArray();
            try (Model firstModel = new Model(positions, coordinates, indices)) {
                int firstBuffer = firstModel.getVertexObject();
                assertDrawsRedPixel(first, firstModel);
                second.init();
                try (Model secondModel = new Model(positions, coordinates, indices)) {
                    int secondBuffer = secondModel.getVertexObject();
                    assertTrue(GL15.glIsBuffer(secondBuffer));
                    assertAll(
                            () -> assertThrows(IllegalStateException.class, firstModel::close),
                            () -> assertEquals(firstBuffer, firstModel.getVertexObject(), "first model's original buffer"),
                            () -> assertTrue(GL15.glIsBuffer(secondBuffer), "second context's live vertex buffer"));
                    assertThrows(IllegalStateException.class, firstModel::render);
                    assertThrows(IllegalStateException.class, () -> firstModel.init(positions, coordinates, indices));
                    assertDrawsRedPixel(second, secondModel);
                } finally {
                    second.close();
                }
                assertEquals(first.getWindow(), glfwGetCurrentContext());
                GL.createCapabilities();
                assertDrawsRedPixel(first, firstModel);
            }
        } finally {
            glfwMakeContextCurrent(0L);
            GL.setCapabilities(null);
            glfwTerminate();
        }
    }

    @Test
    void closingTheManagerUsesItsWindowToReleaseTextures() {
        assertTrue(glfwInit());
        long foreign = 0;
        try (GameWindow window = createWindow(); MemoryStack stack = MemoryStack.stackPush()) {
            GameManager manager = window.getGameManager();
            var components = manager.getGameWindowComponentTree();
            components.init();
            var cleanupContext = new AtomicLong();
            new AbstractGameWindowComponent(window) {
                @Override
                protected void initProcessors() {
                }

                @Override
                public void close() {
                    cleanupContext.set(glfwGetCurrentContext());
                    super.close();
                }
            }.addToGameWindowComponentTree(components.getRoot());
            window.init();
            long owner = window.getWindow();
            Texture texture = manager.getResourceManager().fetchResource(Texture.class,
                    Texture.STRING_PURE_COLOR, "manager-close-context", "1,0,0,1");
            texture.bake(1, 1, stack.bytes((byte) 255, (byte) 0, (byte) 0, (byte) 255));
            int ownerTexture = texture.getGlTexture2DInt();

            glfwDefaultWindowHints();
            glfwWindowHint(GLFW_VISIBLE, GLFW_FALSE);
            foreign = glfwCreateWindow(32, 32, "Remaining texture context", 0, 0);
            assertNotEquals(0, foreign);
            long remainingWindow = foreign;
            glfwMakeContextCurrent(remainingWindow);
            var foreignCapabilities = GL.createCapabilities();
            int foreignTexture = glGenTextures();
            glBindTexture(GL_TEXTURE_2D, foreignTexture);
            var green = stack.bytes((byte) 0, (byte) 255, (byte) 0, (byte) 255);
            glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA, 1, 1, 0, GL_RGBA, GL_UNSIGNED_BYTE, green);

            manager.close();

            assertEquals(remainingWindow, glfwGetCurrentContext());
            assertSame(foreignCapabilities, GL.getCapabilities());
            assertAll("texture names " + ownerTexture + " and " + foreignTexture,
                    () -> assertEquals(owner, cleanupContext.get(), "component cleanup context"),
                    () -> assertEquals(0, window.getWindow()),
                    () -> assertEquals(-1, texture.getGlTexture2DInt()),
                    () -> assertEquals(0, manager.getResourceManager().getTotalMemorySize()),
                    () -> {
                        assertTrue(glIsTexture(foreignTexture), "foreign texture still exists after manager close");
                        assertEquals(foreignTexture, glGetInteger(GL_TEXTURE_BINDING_2D));
                        var actual = stack.malloc(4);
                        glGetTexImage(GL_TEXTURE_2D, 0, GL_RGBA, GL_UNSIGNED_BYTE, actual);
                        assertEquals(green, actual);
                        assertEquals(GL_NO_ERROR, glGetError());
                    });
        } finally {
            glfwMakeContextCurrent(0);
            GL.setCapabilities(null);
            if (foreign != 0) {
                glfwDestroyWindow(foreign);
            }
            glfwTerminate();
        }
    }

    private static void assertArrayBufferSize(int buffer, int expectedSize) {
        GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, buffer);
        assertEquals(expectedSize, GL15.glGetBufferParameteri(GL15.GL_ARRAY_BUFFER, GL15.GL_BUFFER_SIZE));
    }

    private static void assertVertexArray(int vao, int vertexBuffer, int indexBuffer) {
        assertEquals(vao, glGetInteger(GL30.GL_VERTEX_ARRAY_BINDING));
        assertEquals(vertexBuffer, glGetInteger(GL15.GL_ARRAY_BUFFER_BINDING));
        assertEquals(indexBuffer, glGetInteger(GL15.GL_ELEMENT_ARRAY_BUFFER_BINDING));
        assertEquals(vertexBuffer, GL20.glGetVertexAttribi(0, GL15.GL_VERTEX_ATTRIB_ARRAY_BUFFER_BINDING));
        assertEquals(2, GL20.glGetVertexAttribi(0, GL20.GL_VERTEX_ATTRIB_ARRAY_SIZE));
        assertEquals(1, GL20.glGetVertexAttribi(0, GL20.GL_VERTEX_ATTRIB_ARRAY_ENABLED));
        assertEquals(0, GL20.glGetVertexAttribi(1, GL20.GL_VERTEX_ATTRIB_ARRAY_ENABLED));
        assertEquals(GL_NO_ERROR, glGetError());
    }

    @Test
    void registersGlfwJoystickCallbacksOnlyWhenRequestedAndRestoresExternalOwnership() {
        assertTrue(glfwInit());
        var notification = new AtomicInteger();
        try (var external = GLFWJoystickCallback.create((joystick, event) -> {})) {
            long previous = nglfwSetJoystickCallback(external.address());
            try {
                try (GameWindow window = createWindow()) {
                    window.init();
                    var callbacks = window.getGameManager().getCallbackManager();
                    assertEquals(external.address(), currentJoystickCallback(external.address()),
                            "ordinary window keeps the external joystick callback");

                    CompletableFuture.runAsync(() -> callbacks.setJoystickCallback(
                            (joystick, event) -> notification.set(joystick))).join();
                    assertEquals(external.address(), currentJoystickCallback(external.address()),
                            "worker request waits for the window thread");
                    window.pollEvents();
                    long installed = currentJoystickCallback(external.address());
                    assertNotEquals(0L, installed);
                    assertNotEquals(external.address(), installed);
                    GLFWJoystickCallback.create(installed).invoke(2, GLFW_CONNECTED);
                    assertEquals(2, notification.get());

                    callbacks.setJoystickCallback(null);
                    GLFWJoystickCallback.create(installed).invoke(3, GLFW_CONNECTED);
                    assertEquals(2, notification.get());
                }
                assertEquals(external.address(), currentJoystickCallback(external.address()));

                try (GameWindow window = createWindow()) {
                    window.init();
                    window.getGameManager().getCallbackManager().setJoystickCallback(
                            (joystick, event) -> notification.set(joystick));
                    long installed = currentJoystickCallback(external.address());
                    assertNotEquals(0L, installed);
                    assertNotEquals(external.address(), installed);
                    GLFWJoystickCallback.create(installed).invoke(4, GLFW_CONNECTED);
                    assertEquals(4, notification.get());
                }
                assertEquals(external.address(), currentJoystickCallback(external.address()));

                var debug = new GameSettings(null);
                debug.setDebug(true);
                try (GameWindow window = createWindow(debug)) {
                    window.init();
                    long installed = currentJoystickCallback(external.address());
                    assertNotEquals(0L, installed);
                    assertNotEquals(external.address(), installed);
                }
                assertEquals(external.address(), currentJoystickCallback(external.address()));

                try (GameWindow window = createWindow()) {
                    window.getGameManager().getCallbackManager().setJoystickCallback(
                            (joystick, event) -> notification.set(joystick));
                    window.init();
                    long installed = currentJoystickCallback(external.address());
                    assertNotEquals(0L, installed);
                    assertNotEquals(external.address(), installed);
                    GLFWJoystickCallback.create(installed).invoke(5, GLFW_CONNECTED);
                    assertEquals(5, notification.get());
                }
                assertEquals(external.address(), currentJoystickCallback(external.address()));
            } finally {
                nglfwSetJoystickCallback(previous);
            }
        } finally {
            glfwTerminate();
        }
    }

    private static long currentJoystickCallback(long temporary) {
        long current = nglfwSetJoystickCallback(temporary);
        nglfwSetJoystickCallback(current);
        return current;
    }

    @Test
    void invalidSizeReleasesOwnedGlfwAndAllowsSameWindowToDrawAfterRetry() {
        GameWindow window = createWindow();
        List<Integer> errors = new ArrayList<>();
        try (GLFWErrorCallback external = GLFWErrorCallback.create((code, description) -> errors.add(code))) {
            GLFWErrorCallback previous = glfwSetErrorCallback(external);
            try {
                assertInvalidSize(window);
                assertEquals(List.of(GLFW_INVALID_VALUE), errors);
                assertCurrentErrorCallback(external);
                assertEquals(0, glfwGetPlatform());
                assertEquals(GLFW_NOT_INITIALIZED, glfwGetError(null));
                assertEquals(List.of(GLFW_INVALID_VALUE, GLFW_NOT_INITIALIZED), errors);

                window.close();
                window.setRealWindowSize(320, 180);
                window.init();
                assertDrawsRedPixel(window);
                window.close();
                assertCurrentErrorCallback(external);
            } finally {
                try {
                    window.close();
                } finally {
                    glfwTerminate();
                    glfwSetErrorCallback(previous);
                }
            }
        }
    }

    @Test
    void failedAndSuccessfulWindowsPreserveAnExistingGlfwContext() {
        var iconFailure = new AtomicReference<RuntimeException>();
        GameWindow window = createWindow(new GameSettings(null) {
            @Override
            public String getIconFilePath() {
                RuntimeException failure = iconFailure.get();
                if (failure != null) {
                    throw failure;
                }
                return super.getIconFilePath();
            }
        });
        try (GLFWErrorCallback external = GLFWErrorCallback.create((code, description) -> { })) {
            GLFWErrorCallback previous = glfwSetErrorCallback(external);
            long foreignWindow = 0L;
            try {
                assertTrue(glfwInit());
                glfwDefaultWindowHints();
                glfwWindowHint(GLFW_VISIBLE, GLFW_FALSE);
                foreignWindow = glfwCreateWindow(64, 64, "Existing GLFW context", 0L, 0L);
                assertNotEquals(0L, foreignWindow);
                glfwMakeContextCurrent(foreignWindow);
                var foreignCapabilities = GL.createCapabilities();
                int platform = glfwGetPlatform();
                assertNotEquals(0, platform);

                assertInvalidSize(window);
                assertEquals(platform, glfwGetPlatform());
                assertEquals(foreignWindow, glfwGetCurrentContext());
                assertSame(foreignCapabilities, GL.getCapabilities());
                assertCurrentErrorCallback(external);

                window.setRealWindowSize(320, 180);
                var interruptedInit = new IllegalArgumentException("icon setup interrupted after claiming the context");
                iconFailure.set(interruptedInit);
                assertSame(interruptedInit, assertThrows(IllegalArgumentException.class, window::init));
                iconFailure.set(null);
                assertEquals(0L, window.getWindow());
                assertEquals(platform, glfwGetPlatform());
                assertEquals(foreignWindow, glfwGetCurrentContext());
                assertSame(foreignCapabilities, GL.getCapabilities());
                assertCurrentErrorCallback(external);

                window.init();
                assertDrawsRedPixel(window);
                window.close();
                assertEquals(platform, glfwGetPlatform());
                assertEquals(foreignWindow, glfwGetCurrentContext());
                assertSame(foreignCapabilities, GL.getCapabilities());
                assertCurrentErrorCallback(external);
                assertEquals(GL_NO_ERROR, glGetError());
            } finally {
                try {
                    window.close();
                    if (foreignWindow != 0L) {
                        glfwMakeContextCurrent(0L);
                        GL.setCapabilities(null);
                        glfwDestroyWindow(foreignWindow);
                    }
                } finally {
                    glfwTerminate();
                    glfwSetErrorCallback(previous);
                }
            }
        }
    }

    private static void assertInvalidSize(GameWindow window) {
        window.setRealWindowSize(0, 180);
        var failure = assertThrows(FailToCreateGLFWWindowException.class, window::init);
        assertNotNull(failure.getCause());
        String reason = failure.getCause().getMessage();
        assertTrue(reason.contains("0x180"));
        assertTrue(reason.contains(Integer.toHexString(GLFW_INVALID_VALUE)));
        assertEquals(0L, window.getWindow());
    }

    private static void assertCurrentErrorCallback(GLFWErrorCallback external) {
        GLFWErrorCallback current = glfwSetErrorCallback(external);
        assertNotNull(current);
        assertEquals(external.address(), current.address());
    }

    private static GameWindow createWindow() {
        return createWindow(new GameSettings(null));
    }

    private static GameWindow createWindow(GameSettings settings) {
        GameManager manager = new GameManager() {
            private final GameWindow window = new GameWindow(this);

            @Override
            public GameWindow getGameWindow() {
                return window;
            }
        };
        GameWindow window = manager.getGameWindow();
        Path assets = Path.of("resources");
        if (!Files.isDirectory(assets)) {
            assets = Path.of("../../resources").normalize();
        }
        settings.setTitleTextID("window-test");
        settings.setIconFilePath(assets.resolve("www/icon/icon.png").toUri().toString());
        settings.setShaderFolderPath(assets.resolve("shaders").toUri().toString());
        settings.getViews().put(GameManagerConfig.STRING_GAME_WINDOW_RESIZABLE, "true");
        manager.getDataCenter().setGameSettings(settings);
        var text = new I18n(new Catalog.Builder().put("en", "window-test", "Cyan Potion window test", "fixture").build());
        manager.getDataCenter().setI18n(text);
        window.setLogicWindowSize(320, 180);
        window.setRealWindowSize(320, 180);
        return window;
    }

    private static void assertDrawsRedPixel(GameWindow window) {
        assertDrawsRedPixel(window, null);
    }

    private static void assertDrawsRedPixel(GameWindow window, Model model) {
        int width = window.getFramebufferWidth();
        int height = window.getFramebufferHeight();
        assertTrue(width > 0 && height > 0);
        window.bindGlViewportToFullWindow();
        int[] viewport = new int[4];
        glGetIntegerv(GL_VIEWPORT, viewport);
        assertArrayEquals(new int[]{0, 0, width, height}, viewport);

        Texture texture = window.getGameManager().getResourceManager().fetchResource(Texture.class,
                Texture.STRING_PURE_COLOR, "window-test", "1,0,0,1");
        try (MemoryStack stack = MemoryStack.stackPush()) {
            texture.bake(1, 1, stack.bytes((byte) 255, (byte) 0, (byte) 0, (byte) 255));
            glClearColor(0, 0, 0, 1);
            glClear(GL_COLOR_BUFFER_BIT);
            window.drawBindableRelativeCenter(texture, window.getLogicWindowWidth() / 2f,
                    window.getLogicWindowHeight() / 2f, 100, 36, model, null, 0.4f);
            var pixel = stack.malloc(4);
            glReadPixels(width / 2, height / 2, 1, 1, GL_RGBA, GL_UNSIGNED_BYTE, pixel);
            assertEquals(255, Byte.toUnsignedInt(pixel.get(0)));
            assertEquals(0, Byte.toUnsignedInt(pixel.get(1)));
            assertEquals(0, Byte.toUnsignedInt(pixel.get(2)));
            assertEquals(GL_NO_ERROR, glGetError());
        } finally {
            texture.close();
        }
    }
}
