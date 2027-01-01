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

package com.xenoamess.cyan_potion.base;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.xenoamess.cyan_potion.base.areas.AbstractMutableArea;
import com.xenoamess.cyan_potion.base.areas.AbstractPoint;
import com.xenoamess.cyan_potion.base.areas.SimpleImmutablePoint;
import com.xenoamess.cyan_potion.base.exceptions.FailToCreateGLFWWindowException;
import com.xenoamess.cyan_potion.base.io.input.mouse.MouseButtonEvent;
import com.xenoamess.cyan_potion.base.io.input.mouse.MouseScrollEvent;
import com.xenoamess.cyan_potion.base.memory.ResourceManager;
import com.xenoamess.cyan_potion.base.modified_sources.code_pieces.ArtemisHD.ImageParser;
import com.xenoamess.cyan_potion.base.render.Bindable;
import com.xenoamess.cyan_potion.base.render.FramebufferCapture;
import com.xenoamess.cyan_potion.base.render.Model;
import com.xenoamess.cyan_potion.base.render.Shader;
import com.xenoamess.cyan_potion.base.render.Texture;
import com.xenoamess.cyan_potion.base.render.VideoRecorder;
import com.xenoamess.cyan_potion.base.visual.Colors;
import com.xenoamess.cyan_potion.base.visual.DrawTextStruct;
import com.xenoamess.cyan_potion.base.visual.Font;
import com.xenoamess.cyan_potion.sdl_game_controller_db_util.SDL_GameControllerDB_Util;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.Setter;
import lombok.ToString;
import org.apache.commons.vfs2.FileObject;
import org.joml.Matrix4f;
import org.joml.Vector4fc;
import org.lwjgl.PointerBuffer;
import org.lwjgl.glfw.Callbacks;
import org.lwjgl.glfw.GLFW;
import org.lwjgl.glfw.GLFWErrorCallback;
import org.lwjgl.glfw.GLFWVidMode;
import org.lwjgl.opengl.GL;
import org.lwjgl.opengl.GLCapabilities;
import org.lwjgl.opengl.GLUtil;
import org.lwjgl.opengl.KHRDebug;
import org.lwjgl.system.Callback;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.Map;
import java.util.Objects;
import java.util.function.LongConsumer;

import static org.lwjgl.glfw.GLFW.GLFW_CONTEXT_VERSION_MAJOR;
import static org.lwjgl.glfw.GLFW.GLFW_CONTEXT_VERSION_MINOR;
import static org.lwjgl.glfw.GLFW.GLFW_FALSE;
import static org.lwjgl.glfw.GLFW.GLFW_NO_ERROR;
import static org.lwjgl.glfw.GLFW.GLFW_OPENGL_ANY_PROFILE;
import static org.lwjgl.glfw.GLFW.GLFW_OPENGL_FORWARD_COMPAT;
import static org.lwjgl.glfw.GLFW.GLFW_OPENGL_PROFILE;
import static org.lwjgl.glfw.GLFW.GLFW_RESIZABLE;
import static org.lwjgl.glfw.GLFW.GLFW_TRUE;
import static org.lwjgl.glfw.GLFW.GLFW_VISIBLE;
import static org.lwjgl.glfw.GLFW.glfwCreateWindow;
import static org.lwjgl.glfw.GLFW.glfwDefaultWindowHints;
import static org.lwjgl.glfw.GLFW.glfwDestroyWindow;
import static org.lwjgl.glfw.GLFW.glfwFocusWindow;
import static org.lwjgl.glfw.GLFW.glfwGetCurrentContext;
import static org.lwjgl.glfw.GLFW.glfwGetCursorPos;
import static org.lwjgl.glfw.GLFW.glfwGetError;
import static org.lwjgl.glfw.GLFW.glfwGetPrimaryMonitor;
import static org.lwjgl.glfw.GLFW.glfwGetVideoMode;
import static org.lwjgl.glfw.GLFW.glfwGetWindowAttrib;
import static org.lwjgl.glfw.GLFW.glfwGetWindowSize;
import static org.lwjgl.glfw.GLFW.glfwInit;
import static org.lwjgl.glfw.GLFW.glfwMakeContextCurrent;
import static org.lwjgl.glfw.GLFW.glfwPollEvents;
import static org.lwjgl.glfw.GLFW.glfwSetWindowPos;
import static org.lwjgl.glfw.GLFW.glfwShowWindow;
import static org.lwjgl.glfw.GLFW.glfwSwapBuffers;
import static org.lwjgl.glfw.GLFW.glfwSwapInterval;
import static org.lwjgl.glfw.GLFW.glfwTerminate;
import static org.lwjgl.glfw.GLFW.glfwWindowHint;
import static org.lwjgl.opengl.AMDDebugOutput.glDebugMessageCallbackAMD;
import static org.lwjgl.opengl.ARBDebugOutput.glDebugMessageCallbackARB;
import static org.lwjgl.opengl.GL.createCapabilities;
import static org.lwjgl.opengl.GL11.GL_BLEND;
import static org.lwjgl.opengl.GL11.GL_COLOR_BUFFER_BIT;
import static org.lwjgl.opengl.GL11.GL_DEPTH_TEST;
import static org.lwjgl.opengl.GL11.GL_ONE_MINUS_SRC_ALPHA;
import static org.lwjgl.opengl.GL11.GL_SRC_ALPHA;
import static org.lwjgl.opengl.GL11.GL_TEXTURE_2D;
import static org.lwjgl.opengl.GL11.glBlendFunc;
import static org.lwjgl.opengl.GL11.glClear;
import static org.lwjgl.opengl.GL11.glClearColor;
import static org.lwjgl.opengl.GL11.glDisable;
import static org.lwjgl.opengl.GL11.glGetInteger;
import static org.lwjgl.opengl.GL11.glViewport;
import static org.lwjgl.opengl.GL11C.glEnable;
import static org.lwjgl.opengl.GL13.GL_ACTIVE_TEXTURE;
import static org.lwjgl.opengl.GL13.GL_TEXTURE0;
import static org.lwjgl.opengl.GL13.glActiveTexture;
import static org.lwjgl.opengl.GL30.glGetIntegeri;
import static org.lwjgl.opengl.GL33.GL_SAMPLER_BINDING;
import static org.lwjgl.opengl.GL33.glBindSampler;
import static org.lwjgl.opengl.GL33.glIsSampler;
import static org.lwjgl.opengl.GL43C.glDebugMessageCallback;
import static org.lwjgl.system.MemoryUtil.NULL;

/**
 * //TODO
 * I'm considering about rename it to GameWindowManager.
 *
 * @author XenoAmess
 * @version 0.162.3
 */
@EqualsAndHashCode(callSuper = true)
@ToString
public class GameWindow extends SubManager implements AbstractMutableArea {
    @JsonIgnore
    private static final transient Logger LOGGER = LoggerFactory.getLogger(GameWindow.class);
    private Callback debugMessageCallback;
    @EqualsAndHashCode.Exclude
    @ToString.Exclude
    private boolean ownsErrorCallback;
    @EqualsAndHashCode.Exclude
    @ToString.Exclude
    private boolean ownsGlfw;
    @EqualsAndHashCode.Exclude
    @ToString.Exclude
    private boolean changedCurrentContext;
    @EqualsAndHashCode.Exclude
    @ToString.Exclude
    private long previousContext;
    @EqualsAndHashCode.Exclude
    @ToString.Exclude
    private GLCapabilities previousCapabilities;
    @EqualsAndHashCode.Exclude
    @ToString.Exclude
    private GLCapabilities windowCapabilities;
    @EqualsAndHashCode.Exclude
    @ToString.Exclude
    private boolean commonModelInitializationStarted;

    /**
     * <p>Constructor for GameWindow.</p>
     *
     * @param gameManager gameManager
     */
    public GameWindow(GameManager gameManager) {
        super(gameManager);
    }

    @Getter
    @Setter
    private long window;

    @Getter
    @Setter
    private int logicWindowWidth = 1280;

    @Getter
    @Setter
    private int logicWindowHeight = 1024;

    @Getter
    @Setter
    private int realWindowWidth = 1280;

    @Getter
    @Setter
    private int realWindowHeight = 1024;

    @Getter
    private int framebufferWidth;

    @Getter
    private int framebufferHeight;

    @EqualsAndHashCode.Exclude
    @ToString.Exclude
    private final FramebufferCapture framebufferCapture = new FramebufferCapture();
    private VideoRecorder videoRecorder = VideoRecorder.fromSystemProperties();

    @EqualsAndHashCode.Exclude
    @ToString.Exclude
    private final ArrayList<LongConsumer> afterSceneDraw = new ArrayList<>(2);
    private boolean drawingSceneTree;

    @Getter
    @Setter
    private boolean fullScreen;

    @Getter
    @Setter
    private Shader shader;

    @Getter
    @Setter
    private boolean showing = false;

    @Getter
    @Setter
    private boolean beingFocused = false;

    private final boolean desktopInputEnabled = !Boolean.getBoolean("cyanPotion.window.disableDesktopInput");

    /**
     * Whether this window accepts desktop keyboard, pointer, text, and file drop input.
     * Native automation can disable those inputs at launch while keeping a real window.
     *
     * @return whether desktop input is enabled
     */
    public final boolean isDesktopInputEnabled() {
        return desktopInputEnabled;
    }

    @Getter
    @Setter
    private float lastMousePosX;

    @Getter
    @Setter
    private float lastMousePosY;
    @Getter
    @Setter
    private float mousePosX;
    @Getter
    @Setter
    private float mousePosY;

    @EqualsAndHashCode.Exclude
    @ToString.Exclude
    private final double[] cursorX = new double[1];

    @EqualsAndHashCode.Exclude
    @ToString.Exclude
    private final double[] cursorY = new double[1];

    @EqualsAndHashCode.Exclude
    @ToString.Exclude
    private final Matrix4f pictureProjection = new Matrix4f();

    @EqualsAndHashCode.Exclude
    @ToString.Exclude
    private float pictureRotation;

    @EqualsAndHashCode.Exclude
    @ToString.Exclude
    private float pictureSine;

    @EqualsAndHashCode.Exclude
    @ToString.Exclude
    private float pictureCosine;

    /**
     * <p>setLogicWindowSize.</p>
     *
     * @param windowWidth  a int.
     * @param windowHeight a int.
     */
    @SuppressWarnings("unused")
    public void setLogicWindowSize(int windowWidth, int windowHeight) {
        this.setLogicWindowWidth(windowWidth);
        this.setLogicWindowHeight(windowHeight);
    }

    /**
     * <p>setRealWindowSize.</p>
     *
     * @param windowWidth  a int.
     * @param windowHeight a int.
     */
    public void setRealWindowSize(int windowWidth, int windowHeight) {
        this.setRealWindowWidth(windowWidth);
        this.setRealWindowHeight(windowHeight);
    }

    /**
     * <p>init.</p>
     */
    @Override
    public void init() {
        if (getWindow() != NULL || ownsErrorCallback || ownsGlfw) {
            throw new IllegalStateException("The game window is already initialized");
        }
        try {
            initGlfw();
            initGlfwWindow();
            initOpengl();

            this.setShader(new Shader(this.getGameManager(), "shader"));
            commonModelInitializationStarted = true;
            Model.COMMON_MODEL.init(
                    Model.getCommonVerticesFloatArray(),
                    Model.getCommonTextureFloatArray(),
                    Model.getCommonIndicesIntArray()
            );
        } catch (RuntimeException | Error failure) {
            try {
                releaseWindowResources();
            } catch (RuntimeException | Error cleanupFailure) {
                if (cleanupFailure != failure) {
                    failure.addSuppressed(cleanupFailure);
                }
            }
            throw failure;
        }
    }

    /**
     * <p>showWindow.</p>
     */
    public void showWindow() {
        glfwShowWindow(getWindow());
        this.setShowing(true);
    }

    /**
     * <p>focusWindow.</p>
     */
    public void focusWindow() {
        glfwFocusWindow(getWindow());
        this.setBeingFocused(true);
    }

    public void removeDebugMessageCallback() {
        if (debugMessageCallback == null) {
            return;
        }
        GLCapabilities caps = GL.getCapabilities();
        if (caps.OpenGL43) {
            glDebugMessageCallback(null, NULL);
        } else if (caps.GL_KHR_debug) {
            KHRDebug.glDebugMessageCallback(null, NULL);
        } else if (caps.GL_ARB_debug_output) {
            glDebugMessageCallbackARB(null, NULL);
        } else if (caps.GL_AMD_debug_output) {
            glDebugMessageCallbackAMD(null, NULL);
        }
        CallbackManager.free(this.debugMessageCallback);
        this.debugMessageCallback = null;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public void close() {
        try {
            releaseWindowResources();
        } finally {
            framebufferCapture.close();
            if (videoRecorder != null) {
                videoRecorder.close();
                var probe = GamePerformanceProbe.current();
                if (probe != null) probe.recordingCounters(videoRecorder.statistics());
            }
        }
    }

    private void releaseWindowResources() {
        long windowHandle = getWindow();
        try {
            if (windowHandle != NULL) {
                closeWindow(windowHandle);
            }
        } finally {
            try {
                if (ownsGlfw) {
                    glfwTerminate();
                } else if (changedCurrentContext && glfwGetCurrentContext() != previousContext) {
                    glfwMakeContextCurrent(previousContext);
                }
            } finally {
                try {
                    if (changedCurrentContext) {
                        GL.setCapabilities(previousCapabilities);
                    }
                } finally {
                    ownsGlfw = false;
                    changedCurrentContext = false;
                    previousContext = NULL;
                    previousCapabilities = null;
                    if (ownsErrorCallback) {
                        ownsErrorCallback = false;
                        getGameManager().getCallbackManager().restoreErrorCallback();
                    }
                }
            }
        }
    }

    private void closeWindow(long windowHandle) {
        try {
            closeGraphics();
        } finally {
            try {
                getGameManager().getCallbackManager().freeWrapperCallbacks(this);
            } finally {
                try {
                    Callbacks.glfwFreeCallbacks(windowHandle);
                } finally {
                    try {
                        glfwDestroyWindow(windowHandle);
                    } finally {
                        setWindow(NULL);
                        setShowing(false);
                    }
                }
            }
        }
    }

    void activateGraphicsContextForCleanup() {
        if (windowCapabilities == null) {
            return;
        }
        long windowHandle = getWindow();
        long current = glfwGetCurrentContext();
        if (current != windowHandle) {
            rememberContext(current);
            glfwMakeContextCurrent(windowHandle);
            if (glfwGetCurrentContext() != windowHandle) {
                throw glfwFailure("Cannot make the game's OpenGL context current for cleanup");
            }
        }
        GL.setCapabilities(windowCapabilities);
    }

    private void closeGraphics() {
        if (windowCapabilities == null) {
            return;
        }
        try {
            activateGraphicsContextForCleanup();
            try {
                if (videoRecorder != null) videoRecorder.stop();
                Shader shader = getShader();
                setShader(null);
                if (shader != null) {
                    shader.close();
                }
            } finally {
                try {
                    if (commonModelInitializationStarted) {
                        Model.COMMON_MODEL.close();
                    }
                } finally {
                    removeDebugMessageCallback();
                }
            }
        } finally {
            commonModelInitializationStarted = false;
            windowCapabilities = null;
        }
    }

    private void initGlfw() {
        CallbackManager callbacks = getGameManager().getCallbackManager();
        ownsErrorCallback = callbacks.installErrorCallback();
        if (!callbacks.isGlfwInitialized()) {
            if (!glfwInit()) {
                throw glfwFailure("Unable to initialize GLFW");
            }
            ownsGlfw = true;
        }
        SDL_GameControllerDB_Util.glfwUpdateGamepadMappings();
    }

    private void rememberContext(long current) {
        previousContext = current;
        previousCapabilities = null;
        if (current != NULL) {
            try {
                previousCapabilities = GL.getCapabilities();
            } catch (IllegalStateException noCapabilities) {
                // A GLFW context can be current before its caller configures LWJGL.
            }
        }
        changedCurrentContext = true;
    }

    private static IllegalStateException glfwFailure(String operation) {
        try (MemoryStack stack = MemoryStack.stackPush()) {
            PointerBuffer description = stack.callocPointer(1);
            int error = glfwGetError(description);
            if (error == GLFW_NO_ERROR) {
                return new IllegalStateException(operation);
            }
            String message = operation + " (GLFW error 0x" + Integer.toHexString(error) + ")";
            if (description.get(0) != NULL) {
                message += ": " + GLFWErrorCallback.getDescription(description.get(0));
            }
            return new IllegalStateException(message);
        }
    }


    /**
     * <p>setOpenglVersion.</p>
     *
     * @param openglVersion openglVersion
     */
    @SuppressWarnings("unused")
    public static void setOpenglVersion(String openglVersion) {
        try {
            int openglVersionMajor = Integer.parseInt(openglVersion.split("\\.")[0]);
            int openglVersionMinor = Integer.parseInt(openglVersion.split("\\.")[1]);
            glfwWindowHint(GLFW_CONTEXT_VERSION_MAJOR,
                    openglVersionMajor);
            glfwWindowHint(GLFW_CONTEXT_VERSION_MINOR,
                    openglVersionMinor);
        } catch (Exception e) {
            LOGGER.error("GameWindow.setOpenglVersion(String openglVersion) fails:{}", openglVersion, e);
        }
    }

    private void initGlfwWindow() {

        // Configure GLFW
        glfwDefaultWindowHints(); // optional, the current window hints are
        // already the default


        glfwWindowHint(GLFW_OPENGL_PROFILE, GLFW_OPENGL_ANY_PROFILE);
        glfwWindowHint(GLFW_OPENGL_FORWARD_COMPAT, GLFW_FALSE);

        // the window will stay hidden after creation
        glfwWindowHint(GLFW_VISIBLE, GLFW_FALSE);


        // set the window can / cannot resize.
        glfwWindowHint(
                GLFW_RESIZABLE,
                GameManagerConfig.getBoolean(this.getGameManager().getDataCenter().getGameSettings().getViews(),
                        GameManagerConfig.STRING_GAME_WINDOW_RESIZABLE, false)
                        ? GLFW_TRUE : GLFW_FALSE);


        var settings = getGameManager().getDataCenter().getGameSettings();
        long primaryMonitor = glfwGetPrimaryMonitor();
        GLFWVidMode desktopMode = primaryMonitor == NULL ? null : glfwGetVideoMode(primaryMonitor);
        if (settings.isFitWindowToMonitorOnStartup() && desktopMode != null) {
            settings.setRealWindowWidth(getRealWindowWidth());
            settings.setRealWindowHeight(getRealWindowHeight());
            settings.fitRealWindowToDisplay(desktopMode.width(), desktopMode.height());
            setRealWindowSize(settings.getRealWindowWidth(), settings.getRealWindowHeight());
        }

        titleRevision = getGameManager().getI18n().revision();
        setWindow(glfwCreateWindow(this.getRealWindowWidth(),
                this.getRealWindowHeight(),
                translatedTitle(),
                isFullScreen() ? primaryMonitor : NULL, NULL));

        if (getWindow() == 0L) {
            var failure = new FailToCreateGLFWWindowException();
            failure.initCause(glfwFailure("Cannot create GLFW window " + getRealWindowWidth() + "x" + getRealWindowHeight()));
            throw failure;
        }

        this.getGameManager().getCallbackManager().setWrapperCallbacks(this);

        int[] width = new int[1];
        int[] height = new int[1];
        glfwGetWindowSize(getWindow(), width, height);
        setRealWindowSize(width[0], height[0]);
        GLFW.glfwGetFramebufferSize(getWindow(), width, height);
        framebufferWidth = width[0];
        framebufferHeight = height[0];
        GLFW.glfwSetFramebufferSizeCallback(getWindow(), (handle, pixelWidth, pixelHeight) -> {
            if (framebufferWidth != pixelWidth || framebufferHeight != pixelHeight) {
                framebufferCapture.close();
            }
            framebufferWidth = pixelWidth;
            framebufferHeight = pixelHeight;
        });

        if (!isFullScreen() && desktopMode != null) {
            glfwSetWindowPos(getWindow(), (desktopMode.width() - getRealWindowWidth()) / 2,
                    (desktopMode.height() - getRealWindowHeight()) / 2);
        }

        // Make the OpenGL context current
        rememberContext(glfwGetCurrentContext());
        glfwMakeContextCurrent(getWindow());
        if (glfwGetCurrentContext() != getWindow()) {
            throw glfwFailure("Cannot make the game's OpenGL context current");
        }
        glfwSwapInterval(getGameManager().getDataCenter().getGameSettings().isVSync() ? 1 : 0);

        String iconFilePath = null;
        FileObject iconFileObject = ResourceManager.resolveFile(
                this.getGameManager().getDataCenter().getGameSettings().getIconFilePath()
        );
        ImageParser.setWindowIcon(getWindow(), iconFileObject);
        // Make the window visible
    }

    private void initOpengl() {
        // This line is critical for LWJGL's interoperation with GLFW's
        // OpenGL context, or any context that is managed externally.
        // LWJGL detects the context that is current in the current thread,
        // creates the GLCapabilities instance and makes the OpenGL
        // bindings available for use.

        //        LOGGER.debug("OpenGL VERSION : " + glGetString
        //        (GL_VERSION));
        //
        //        vao = glGenVertexArrays();
        //        glBindVertexArray(vao);
        //
        //        try (MemoryStack stack = MemoryStack.stackPush()) {
        //            FloatBuffer vertices = stack.mallocFloat(3 * 6);
        //            vertices.put(-0.6f).put(-0.4f).put(0f).put(1f).put(0f)
        //            .put(0f);
        //            vertices.put(0.6f).put(-0.4f).put(0f).put(0f).put(1f)
        //            .put(0f);
        //            vertices.put(0f).put(0.6f).put(0f).put(0f).put(0f).put
        //            (1f);
        //            vertices.flip();
        //
        //            int vbo = glGenBuffers();
        //            glBindBuffer(GL_ARRAY_BUFFER, vbo);
        //            glBufferData(GL_ARRAY_BUFFER, vertices, GL_STATIC_DRAW);
        //        }
        //        String vertexSource = "#version 150 core\n" + "\n" + "in
        //        vec3 position;\n" + "in vec3 color;\n" + "\n" + "out vec3
        //        vertexColor;\n" + "\n" + "uniform mat4 model;\n" + "uniform
        //        mat4 view;\n" + "uniform mat4 projection;\n" + "\n" + "void
        //        main() {\n" + "    vertexColor = color;\n" + "    mat4 mvp
        //        = projection * view * model;\n" + "    gl_Position = mvp *
        //        vec4(position, 1.0);\n" + "}";
        //        String fragmentSource = "#version 150 core\n" + "\n" + "in
        //        vec3 vertexColor;\n" + "\n" + "out vec4 fragColor;\n" +
        //        "\n" + "void main() {\n" + "    fragColor = vec4
        //        (vertexColor, 1.0);\n" + "}";
        //
        //        int status;
        //        int vertexShader = glCreateShader(GL_VERTEX_SHADER);
        //        glShaderSource(vertexShader, vertexSource);
        //        glCompileShader(vertexShader);
        //
        //        status = glGetShaderi(vertexShader, GL_COMPILE_STATUS);
        //        if (status != GL_TRUE) {
        //            throw new RuntimeException(glGetShaderInfoLog
        //            (vertexShader));
        //        }
        //
        //        int fragmentShader = glCreateShader(GL_FRAGMENT_SHADER);
        //        glShaderSource(fragmentShader, fragmentSource);
        //        glCompileShader(fragmentShader);
        //
        //        status = glGetShaderi(vertexShader, GL_COMPILE_STATUS);
        //        if (status != GL_TRUE) {
        //            throw new RuntimeException(glGetShaderInfoLog
        //            (fragmentShader));
        //        }
        //
        //        int shaderProgram = glCreateProgram();
        //        glAttachShader(shaderProgram, vertexShader);
        //        glAttachShader(shaderProgram, fragmentShader);
        //        glBindFragDataLocation(shaderProgram, 0, "fragColor");
        //        glLinkProgram(shaderProgram);
        //
        //        status = glGetProgrami(shaderProgram, GL_LINK_STATUS);
        //        if (status != GL_TRUE) {
        //            throw new RuntimeException(glGetProgramInfoLog
        //            (shaderProgram));
        //        }
        //
        //        glUseProgram(shaderProgram);
        //
        //
        //        int floatSize = 4;
        //
        //        int posAttrib = glGetAttribLocation(shaderProgram,
        //        "position");
        //        glEnableVertexAttribArray(posAttrib);
        //        glVertexAttribPointer(posAttrib, 3, GL_FLOAT, false, 6 *
        //        floatSize, 0);
        //
        //        int colAttrib = glGetAttribLocation(shaderProgram, "color");
        //        glEnableVertexAttribArray(colAttrib);
        //        glVertexAttribPointer(colAttrib, 3, GL_FLOAT, false, 6 *
        //        floatSize, 3 * floatSize);
        //
        //
        //        try (MemoryStack stack = MemoryStack.stackPush()) {
        //            int uniModel = glGetUniformLocation(shaderProgram,
        //            "model");
        //            Matrix4f model = new Matrix4f();
        //            glUniformMatrix4fv(uniModel, false, model.get(stack
        //            .mallocFloat(3 * 6)));
        //
        //            int uniView = glGetUniformLocation(shaderProgram, "view");
        //            Matrix4f view = new Matrix4f();
        //            glUniformMatrix4fv(uniView, false, model.get(stack
        //            .mallocFloat(3 * 6)));
        //
        //            int uniProjection = glGetUniformLocation(shaderProgram,
        //            "projection");
        //            float ratio = 640f / 480f;
        //            Matrix4f projection = new Matrix4f();
        //            projection.orthoLH(-ratio, ratio, -1f, 1f, -1f, 1f,
        //            projection);
        //
        //            glUniformMatrix4fv(uniProjection, false, projection.get
        //            (stack.mallocFloat(3 * 6)));
        //        }
        //
        //        glClear(GL_COLOR_BUFFER_BIT);
        //        glDrawArrays(GL_TRIANGLES, 0, 3);

        windowCapabilities = createCapabilities();
        this.debugMessageCallback = GLUtil.setupDebugMessageCallback();
        glEnable(GL_BLEND);
        glBlendFunc(GL_SRC_ALPHA, GL_ONE_MINUS_SRC_ALPHA);
        glEnable(GL_TEXTURE_2D);
        glDisable(GL_DEPTH_TEST);
    }


    /**
     * <p>pollEvents.</p>
     */
    public void pollEvents() {
        GameManager manager = getGameManager();
        if (manager != null) {
            manager.getCallbackManager().installJoystickCallbackIfRequested();
        }
        glfwPollEvents();
    }

    /**
     * <p>changeFullScreen.</p>
     */
    public void changeFullScreen() {
        LOGGER.debug("changeFullScreen! original : {}", this.isFullScreen());
        LOGGER.debug("Well I lose.If you want fullScreen please change it " +
                "from the setting file,then reboot it.");

        //        this.fullScreen = !this.fullScreen;

        //        glfwMaximizeWindow(window);

        //        try (MemoryStack stack = stackPush()) {
        //            //            IntBuffer pWidth = stack.mallocInt(1); //
        //            int*
        //            //            IntBuffer pHeight = stack.mallocInt(1);
        // int*
        //            //
        //            //            // Get the window size passed to
        //            glfwCreateWindow
        //            //            glfwGetWindowSize(window, pWidth, pHeight);
        //
        //            // Get the resolution of the primary monitor
        //            GLFWVidMode vidMode = glfwGetVideoMode
        //            (glfwGetPrimaryMonitor());
        //            glfwSetWindowSize(window, vidMode.width(), vidMode
        //            .height());
        //
        //            glfwSetWindowPos(window, 0, 0);
        //        }

        //        glfwCloseWindow(window);
        //        initGlfwWindow();
        //        initOpengl();
        //        shader = new Shader("shader");
        //        tileRender = new Renderer();
    }


    /**
     * <p>updateMousePos.</p>
     */
    protected void updateMousePos() {
        glfwGetCursorPos(getWindow(), cursorX, cursorY);
        setLastMousePosX(getMousePosX());
        setLastMousePosY(getMousePosY());
        setMousePosX(WindowViewport.toLogical(cursorX[0], getRealWindowWidth(), getLogicWindowWidth()));
        setMousePosY(WindowViewport.toLogical(cursorY[0], getRealWindowHeight(), getLogicWindowHeight()));
    }

    MouseButtonEvent readMouseButtonEvent(long handle, int button, int action, int mods) {
        glfwGetCursorPos(handle, cursorX, cursorY);
        return new MouseButtonEvent(handle, button, action, mods,
                WindowViewport.toLogical(cursorX[0], getRealWindowWidth(), getLogicWindowWidth()),
                WindowViewport.toLogical(cursorY[0], getRealWindowHeight(), getLogicWindowHeight()));
    }

    MouseScrollEvent readMouseScrollEvent(long handle, double xoffset, double yoffset) {
        glfwGetCursorPos(handle, cursorX, cursorY);
        return new MouseScrollEvent(handle, xoffset, yoffset,
                WindowViewport.toLogical(cursorX[0], getRealWindowWidth(), getLogicWindowWidth()),
                WindowViewport.toLogical(cursorY[0], getRealWindowHeight(), getLogicWindowHeight()));
    }

    /** Returns the logical, client and framebuffer extents for a game-thread operation. */
    public WindowViewport viewport() {
        return new WindowViewport(getLogicWindowWidth(), getLogicWindowHeight(),
                getRealWindowWidth(), getRealWindowHeight(), getFramebufferWidth(), getFramebufferHeight());
    }

    private long titleRevision;

    /** Select a new title binding. Native updates run on the next window update. */
    public void setTitleKey(String key) {
        getGameManager().getDataCenter().getGameSettings().setTitleTextID(key);
        titleRevision = -1;
    }

    String translatedTitle() {
        var settings = getGameManager().getDataCenter().getGameSettings();
        String key = settings.getTitleTextID();
        return key == null || key.isEmpty() ? settings.getGameName() : getGameManager().getI18n().get(key);
    }

    @Override
    public void update() {
        var i18n = getGameManager().getI18n();
        if (getWindow() != NULL && i18n != null && titleRevision != i18n.revision()) {
            titleRevision = i18n.revision();
            GLFW.glfwSetWindowTitle(getWindow(), translatedTitle());
        }
        if (desktopInputEnabled) {
            this.updateMousePos();
        }
    }

    /**
     * <p>isIconified.</p>
     *
     * @return a boolean.
     */
    public boolean isIconified() {
        return glfwGetWindowAttrib(this.window, GLFW.GLFW_ICONIFIED) != 0;
    }

    /**
     * Checks whether this window's framebuffer is available for drawing and readback.
     * Call on the window's game thread, where its OpenGL context is normally current.
     *
     * @return whether the visible, non-iconified window has a drawable framebuffer and a current context
     */
    public boolean isFramebufferDrawable() {
        long windowHandle = getWindow();
        return windowHandle != NULL && isShowing()
                && framebufferWidth > 0 && framebufferHeight > 0
                && glfwGetCurrentContext() == windowHandle && !isIconified();
    }

    /** Captures this window's back buffer on its game thread as a detached top-down image. */
    public BufferedImage captureBackBuffer(boolean preserveAlpha) {
        return framebufferCapture.capture(this, preserveAlpha);
    }

    /** Returns whether a scene should advance gameplay on this logic update. */
    public boolean shouldSimulate() {
        return !getGameManager().getDataCenter().getGameSettings().isPauseWhenHidden() || isFramebufferDrawable();
    }

    /**
     * Registers a callback from a scene draw. The callback receives the current presentation number
     * after all scene layers are drawn, while the frame is still in the back buffer.
     */
    public void afterSceneDraw(LongConsumer callback) {
        if (!drawingSceneTree) throw new IllegalStateException("Register capture while the scene is drawing");
        afterSceneDraw.add(Objects.requireNonNull(callback));
    }

    /**
     * <p>draw.</p>
     */
    public void draw() {
        if (!isFramebufferDrawable()) {
            return;
        }
        glClearColor(0, 0, 0, 1);
        glClear(GL_COLOR_BUFFER_BIT);
        this.bindGlViewportToFullWindow();
        GameManager manager = getGameManager();
        drawingSceneTree = true;
        try {
            long started = GamePerformanceProbe.beginWork();
            try {
                manager.getGameWindowComponentTree().draw();
            } finally {
                GamePerformanceProbe.endWork(GamePerformanceProbe.Work.SCENE_DRAW, started);
            }
            drawingSceneTree = false;
            for (LongConsumer callback : afterSceneDraw) callback.accept(manager.nextPresentationFrame());
        } finally {
            drawingSceneTree = false;
            afterSceneDraw.clear();
        }
        if (videoRecorder != null) videoRecorder.capture(this);
        long started = GamePerformanceProbe.beginWork();
        try {
            glfwSwapBuffers(getWindow());
        } finally {
            GamePerformanceProbe.endWork(GamePerformanceProbe.Work.PRESENT, started);
        }
        manager.recordPresentedFrame();
    }

    void samplePerformanceCounters(GamePerformanceProbe probe) {
        if (getWindow() != NULL) {
            try (var stack = MemoryStack.stackPush()) {
                var scaleX = stack.mallocFloat(1);
                var scaleY = stack.mallocFloat(1);
                GLFW.glfwGetWindowContentScale(getWindow(), scaleX, scaleY);
                probe.windowCounters(Map.of("logicalWidth", logicWindowWidth, "logicalHeight", logicWindowHeight,
                        "clientWidth", realWindowWidth, "clientHeight", realWindowHeight,
                        "framebufferWidth", framebufferWidth, "framebufferHeight", framebufferHeight,
                        "contentScaleX", scaleX.get(0), "contentScaleY", scaleY.get(0)));
            }
        }
        if (videoRecorder != null) probe.recordingCounters(videoRecorder.statistics());
    }

    /** Returns the status of this window's most recent recording. */
    public VideoRecorder.Status videoRecordingStatus() {
        return videoRecorder == null ? new VideoRecorder.Status(VideoRecorder.State.IDLE, null) : videoRecorder.status();
    }

    /** Returns whether a recorder has been configured for the window. */
    public boolean isVideoRecordingConfigured() { return videoRecorder != null; }

    /** Toggles capture on the game thread. A file that is still being saved keeps its recorder. */
    public void toggleVideoRecording(java.nio.file.Path output) {
        switch (videoRecordingStatus().state()) {
            case RECORDING -> stopVideoRecording();
            case SAVING -> { }
            default -> {
                stopVideoRecording();
                videoRecorder = VideoRecorder.to(output);
            }
        }
    }

    /** Stops capturing frames and lets the worker finish the MP4 without blocking the game thread. */
    public void stopVideoRecording() {
        if (videoRecorder != null) videoRecorder.stop();
    }

    //---drawBindableRelative start---

    /**
     * <p>drawBindableRelativeLeftTop.</p>
     *
     * @param bindable    bindable
     * @param leftTopPosX a float.
     * @param leftTopPosY a float.
     * @param width       a float.
     * @param height      a float.
     */
    @SuppressWarnings("unused")
    public void drawBindableRelativeLeftTop(
            Bindable bindable,
            float leftTopPosX,
            float leftTopPosY,
            float width,
            float height
    ) {
        this.drawBindableRelativeLeftTop(
                bindable,
                leftTopPosX,
                leftTopPosY,
                width,
                height,
                Model.COMMON_MODEL,
                Colors.WHITE
        );
    }

    /**
     * <p>drawBindableRelative.</p>
     *
     * @param bindable   bindable
     * @param centerPosX a float.
     * @param centerPosY a float.
     * @param width      a float.
     * @param height     a float.
     */
    @SuppressWarnings("unused")
    public void drawBindableRelativeCenter(
            Bindable bindable,
            float centerPosX,
            float centerPosY,
            float width,
            float height
    ) {
        this.drawBindableRelativeCenter(
                bindable,
                centerPosX,
                centerPosY,
                width,
                height,
                Model.COMMON_MODEL,
                Colors.WHITE
        );
    }

    /**
     * <p>drawBindableRelativeLeftTop.</p>
     *
     * @param bindable    bindable
     * @param leftTopPosX a float.
     * @param leftTopPosY a float.
     * @param width       a float.
     * @param height      a float.
     * @param model       a {@link com.xenoamess.cyan_potion.base.render.Model} object.
     */
    @SuppressWarnings("unused")
    public void drawBindableRelativeLeftTop(
            Bindable bindable,
            float leftTopPosX,
            float leftTopPosY,
            float width,
            float height,
            Model model
    ) {
        this.drawBindableRelativeLeftTop(
                bindable,
                leftTopPosX,
                leftTopPosY,
                width,
                height,
                model,
                Colors.WHITE
        );
    }

    /**
     * <p>drawBindableRelative.</p>
     *
     * @param bindable   bindable
     * @param centerPosX a float.
     * @param centerPosY a float.
     * @param width      a float.
     * @param height     a float.
     * @param model      a {@link com.xenoamess.cyan_potion.base.render.Model} object.
     */
    @SuppressWarnings("unused")
    public void drawBindableRelativeCenter(
            Bindable bindable,
            float centerPosX,
            float centerPosY,
            float width,
            float height,
            Model model
    ) {
        this.drawBindableRelativeCenter(
                bindable,
                centerPosX,
                centerPosY,
                width,
                height,
                model,
                Colors.WHITE
        );
    }

    /**
     * <p>drawBindableRelativeLeftTop.</p>
     *
     * @param bindable    a {@link com.xenoamess.cyan_potion.base.render.Bindable} object.
     * @param leftTopPosX a float.
     * @param leftTopPosY a float.
     * @param width       a float.
     * @param height      a float.
     * @param colorScale  colorScale
     */
    @SuppressWarnings("unused")
    public void drawBindableRelativeLeftTop(
            Bindable bindable,
            float leftTopPosX,
            float leftTopPosY,
            float width,
            float height,
            Vector4fc colorScale
    ) {
        this.drawBindableRelativeLeftTop(
                bindable,
                leftTopPosX,
                leftTopPosY,
                width,
                height,
                Model.COMMON_MODEL,
                colorScale
        );
    }

    /**
     * <p>drawBindableRelative.</p>
     *
     * @param bindable   a {@link com.xenoamess.cyan_potion.base.render.Bindable} object.
     * @param centerPosX a float.
     * @param centerPosY a float.
     * @param width      a float.
     * @param height     a float.
     * @param colorScale colorScale
     */
    @SuppressWarnings("unused")
    public void drawBindableRelativeCenter(
            Bindable bindable,
            float centerPosX,
            float centerPosY,
            float width,
            float height,
            Vector4fc colorScale
    ) {
        this.drawBindableRelativeCenter(
                bindable,
                centerPosX,
                centerPosY,
                width,
                height,
                Model.COMMON_MODEL,
                colorScale
        );
    }

    /**
     * <p>drawBindableRelativeLeftTop.</p>
     *
     * @param bindable    a {@link com.xenoamess.cyan_potion.base.render.Bindable} object.
     * @param leftTopPosX a float.
     * @param leftTopPosY a float.
     * @param width       a float.
     * @param height      a float.
     * @param model       a {@link com.xenoamess.cyan_potion.base.render.Model} object.
     * @param colorScale  colorScale
     */
    public void drawBindableRelativeLeftTop(
            Bindable bindable,
            float leftTopPosX,
            float leftTopPosY,
            float width,
            float height,
            Model model,
            Vector4fc colorScale
    ) {
        this.drawBindableRelativeLeftTop(
                bindable,
                leftTopPosX,
                leftTopPosY,
                width,
                height,
                model,
                colorScale,
                0F
        );
    }

    /**
     * <p>drawBindableRelative.</p>
     *
     * @param bindable   a {@link com.xenoamess.cyan_potion.base.render.Bindable} object.
     * @param centerPosX a float.
     * @param centerPosY a float.
     * @param width      a float.
     * @param height     a float.
     * @param model      a {@link com.xenoamess.cyan_potion.base.render.Model} object.
     * @param colorScale colorScale
     */
    public void drawBindableRelativeCenter(
            Bindable bindable,
            float centerPosX,
            float centerPosY,
            float width,
            float height,
            Model model,
            Vector4fc colorScale
    ) {
        this.drawBindableRelativeCenter(
                bindable,
                centerPosX,
                centerPosY,
                width,
                height,
                model,
                colorScale,
                0f
        );
    }


    /**
     * <p>drawBindableRelativeLeftTop.</p>
     *
     * @param bindable     a {@link com.xenoamess.cyan_potion.base.render.Bindable} object.
     * @param leftTopPosX  a float.
     * @param leftTopPosY  a float.
     * @param width        a float.
     * @param height       a float.
     * @param model        a {@link com.xenoamess.cyan_potion.base.render.Model} object.
     * @param colorScale   colorScale
     * @param rotateRadius a float.
     */
    public void drawBindableRelativeLeftTop(
            Bindable bindable,
            float leftTopPosX,
            float leftTopPosY,
            float width,
            float height,
            Model model,
            Vector4fc colorScale,
            float rotateRadius
    ) {
        this.drawBindableRelativeCenter(
                bindable,
                leftTopPosX + width / 2,
                leftTopPosY + height / 2,
                width,
                height,
                model,
                colorScale,
                rotateRadius
        );
    }

    /**
     * <p>drawBindableRelative.</p>
     *
     * @param bindable     a {@link com.xenoamess.cyan_potion.base.render.Bindable} object.
     * @param centerPosX   a float.
     * @param centerPosY   a float.
     * @param width        a float.
     * @param height       a float.
     * @param model        a {@link com.xenoamess.cyan_potion.base.render.Model} object.
     * @param colorScale   a {@link org.joml.Vector4f} object.
     * @param rotateRadius a float.
     */
    public void drawBindableRelativeCenter(
            Bindable bindable,
            float centerPosX,
            float centerPosY,
            float width,
            float height,
            Model model,
            Vector4fc colorScale,
            float rotateRadius
    ) {
        if (bindable == null) {
            return;
        }

        centerPosX = centerPosX / (float) this.getLogicWindowWidth();
        centerPosY = centerPosY / (float) this.getLogicWindowHeight();

        centerPosX -= .5f;
        centerPosY -= .5f;

        if (colorScale == null) {
            colorScale = Colors.WHITE;
        }

        Shader shader = this.getShader();
        shader.bind();
        boolean bound = false;
        Throwable failure = null;
        try {
            bindable.bind();
            bound = true;

            updatePictureProjection(width, height, rotateRadius, centerPosX, centerPosY);
            shader.setUniform("projection", pictureProjection);
            shader.setUniform("sampler", 0);
            shader.setUniform("colorScale", colorScale);

            if (model == null) {
                model = Model.COMMON_MODEL;
            }
            renderWithTextureParameters(model);
        } catch (RuntimeException | Error drawingFailure) {
            failure = drawingFailure;
            throw drawingFailure;
        } finally {
            try {
                if (bound) {
                    bindable.unbind();
                }
            } catch (RuntimeException | Error unbindFailure) {
                if (failure == null) {
                    throw unbindFailure;
                }
                if (unbindFailure != failure) {
                    failure.addSuppressed(unbindFailure);
                }
            } finally {
                Shader.unbind();
            }
        }
    }

    /**
     * Draws two or more resident texture layers on the same unrotated quad, in list order.
     * Returns false without drawing when the caller needs the generic bindable path.
     */
    public boolean tryDrawResidentTextureLayers(ArrayList<Bindable> layers, float centerX, float centerY, float size) {
        Shader shader = getShader();
        if (getClass() != GameWindow.class || layers.getClass() != ArrayList.class
                || shader == null || shader.getClass() != Shader.class) {
            return false;
        }
        int textures = 0;
        for (int i = 0; i < layers.size(); i++) {
            Bindable layer = layers.get(i);
            if (layer != null) {
                if (layer.getClass() != Texture.class || !((Texture) layer).isInMemory()) {
                    return false;
                }
                textures++;
            }
        }
        if (textures < 2) {
            return false;
        }

        int sampler = samplerOnUnitZero();
        shader.bind();
        Texture bound = null;
        try {
            if (sampler != 0) {
                glBindSampler(0, 0);
            }
            updatePictureProjection(size, size, 0, centerX / getLogicWindowWidth() - .5f,
                    centerY / getLogicWindowHeight() - .5f);
            shader.setUniform("projection", pictureProjection);
            shader.setUniform("sampler", 0);
            shader.setUniform("colorScale", Colors.WHITE);
            for (int i = 0; i < layers.size(); i++) {
                Texture texture = (Texture) layers.get(i);
                if (texture != null) {
                    if (bound != texture) {
                        texture.bind();
                        bound = texture;
                    }
                    Model.COMMON_MODEL.render();
                }
            }
            return true;
        } finally {
            try {
                if (bound != null) {
                    bound.unbind();
                }
            } finally {
                try {
                    if (sampler != 0 && glIsSampler(sampler)) {
                        glBindSampler(0, sampler);
                    }
                } finally {
                    Shader.unbind();
                }
            }
        }
    }

    private void updatePictureProjection(float width, float height, float rotation, float centerX, float centerY) {
        float horizontalX = width;
        float horizontalY = 0f;
        float verticalX = 0f;
        float verticalY = height;
        if (rotation != 0f) {
            if (pictureRotation != rotation) {
                pictureSine = org.joml.Math.sin(rotation);
                pictureCosine = org.joml.Math.cosFromSin(pictureSine, rotation);
                pictureRotation = rotation;
            }
            // Keep the operation order of JOML's rotateZ for the two basis vectors.
            horizontalX = width * pictureCosine - 0f * pictureSine;
            horizontalY = width * pictureSine + 0f * pictureCosine;
            verticalX = 0f * pictureCosine - height * pictureSine;
            verticalY = 0f * pictureSine + height * pictureCosine;
        }
        pictureProjection.set(horizontalX / getLogicWindowWidth(), horizontalY / getLogicWindowHeight(), 0, 0,
                verticalX / getLogicWindowWidth(), verticalY / getLogicWindowHeight(), 0, 0,
                0, 0, -1, 0, 2 * centerX, -2 * centerY, 0, 1);
    }

    private static void renderWithTextureParameters(Model model) {
        int sampler = samplerOnUnitZero();
        if (sampler == 0) {
            model.render();
            return;
        }
        glBindSampler(0, 0);
        try {
            model.render();
        } finally {
            if (glIsSampler(sampler)) {
                glBindSampler(0, sampler);
            }
        }
    }

    private static int samplerOnUnitZero() {
        GLCapabilities capabilities = GL.getCapabilities();
        if (!capabilities.OpenGL33 && !capabilities.GL_ARB_sampler_objects) {
            return 0;
        }
        if (capabilities.OpenGL45 || capabilities.GL_ARB_direct_state_access) {
            return glGetIntegeri(GL_SAMPLER_BINDING, 0);
        }
        int activeTexture = glGetInteger(GL_ACTIVE_TEXTURE);
        if (activeTexture == GL_TEXTURE0) {
            return glGetInteger(GL_SAMPLER_BINDING);
        }
        glActiveTexture(GL_TEXTURE0);
        try {
            return glGetInteger(GL_SAMPLER_BINDING);
        } finally {
            glActiveTexture(activeTexture);
        }
    }

    //---drawBindableRelative end---

    //---drawTextFillArea start---

    /**
     * <p>drawTextFillAreaLeftTop.</p>
     *
     * @param font           a {@link com.xenoamess.cyan_potion.base.visual.Font} object.
     * @param leftTopPosX    a float.
     * @param leftTopPosY    a float.
     * @param width          a float.
     * @param height         a float.
     * @param characterSpace a float.
     * @param color          a {@link org.joml.Vector4f} object.
     * @param text           a {@link java.lang.String} object.
     * @return a {@link com.xenoamess.cyan_potion.base.visual.DrawTextStruct} object.
     */
    @SuppressWarnings("UnusedReturnValue")
    public DrawTextStruct drawTextFillAreaLeftTop(
            Font font,
            float leftTopPosX,
            float leftTopPosY,
            float width,
            float height,
            float characterSpace,
            Vector4fc color,
            String text
    ) {
        leftTopPosX = leftTopPosX / (float) this.getLogicWindowWidth() * (float) this.getRealWindowWidth();
        leftTopPosY = leftTopPosY / (float) this.getLogicWindowHeight() * (float) this.getRealWindowHeight();
        width = width / (float) this.getLogicWindowWidth() * (float) this.getRealWindowWidth();
        height = height / (float) this.getLogicWindowHeight() * (float) this.getRealWindowHeight();
        characterSpace = characterSpace / (float) this.getLogicWindowWidth() * (float) this.getRealWindowWidth();

        DrawTextStruct drawTextStruct = new DrawTextStruct();
        drawTextStruct.setFont(font);
        drawTextStruct.setLeftTopPosXY(leftTopPosX, leftTopPosY);
        drawTextStruct.setWidthHeight(width, height);
        drawTextStruct.setCharacterSpace(characterSpace);
        drawTextStruct.setColor(color);
        drawTextStruct.setText(text);
        drawTextStruct.draw();
        return drawTextStruct;
    }

    /**
     * <p>drawTextFillArea.</p>
     *
     * @param font           a {@link com.xenoamess.cyan_potion.base.visual.Font} object.
     * @param centerPosX     a float.
     * @param centerPosY     a float.
     * @param width          a float.
     * @param height         a float.
     * @param characterSpace a float.
     * @param color          a {@link org.joml.Vector4f} object.
     * @param text           a {@link java.lang.String} object.
     * @return a {@link com.xenoamess.cyan_potion.base.visual.DrawTextStruct} object.
     */
    @SuppressWarnings("UnusedReturnValue")
    public DrawTextStruct drawTextFillAreaCenter(
            Font font,
            float centerPosX,
            float centerPosY,
            float width,
            float height,
            float characterSpace,
            Vector4fc color,
            String text
    ) {
        centerPosX = centerPosX / (float) this.getLogicWindowWidth() * (float) this.getRealWindowWidth();
        centerPosY = centerPosY / (float) this.getLogicWindowHeight() * (float) this.getRealWindowHeight();
        width = width / (float) this.getLogicWindowWidth() * (float) this.getRealWindowWidth();
        height = height / (float) this.getLogicWindowHeight() * (float) this.getRealWindowHeight();
        characterSpace = characterSpace / (float) this.getLogicWindowWidth() * (float) this.getRealWindowWidth();

        DrawTextStruct drawTextStruct = new DrawTextStruct();
        drawTextStruct.setFont(font);
        drawTextStruct.setCenterPosXY(centerPosX, centerPosY);
        drawTextStruct.setWidthHeight(width, height);
        drawTextStruct.setCharacterSpace(characterSpace);
        drawTextStruct.setColor(color);
        drawTextStruct.setText(text);
        drawTextStruct.draw();
        return drawTextStruct;
    }

    //---drawTextFillArea end---

    //---drawText start---

    /**
     * <p>drawText.</p>
     *
     * @param font           a {@link com.xenoamess.cyan_potion.base.visual.Font} object.
     * @param leftTopPosX    a float.
     * @param leftTopPosY    a float.
     * @param height         a float.
     * @param characterSpace a float.
     * @param color          a {@link org.joml.Vector4f} object.
     * @param text           a {@link java.lang.String} object.
     * @return a {@link com.xenoamess.cyan_potion.base.visual.DrawTextStruct} object.
     */
    public DrawTextStruct drawTextLeftTop(
            Font font,
            float leftTopPosX,
            float leftTopPosY,
            float height,
            float characterSpace,
            Vector4fc color,
            String text
    ) {
        leftTopPosX = leftTopPosX / (float) this.getLogicWindowWidth() * (float) this.getRealWindowWidth();
        leftTopPosY = leftTopPosY / (float) this.getLogicWindowHeight() * (float) this.getRealWindowHeight();
        height = height / (float) this.getLogicWindowHeight() * (float) this.getRealWindowHeight();
        characterSpace = characterSpace / (float) this.getLogicWindowWidth() * (float) this.getRealWindowWidth();

        DrawTextStruct drawTextStruct = new DrawTextStruct();
        drawTextStruct.setFont(font);
        drawTextStruct.setLeftTopPosXY(leftTopPosX, leftTopPosY);
        drawTextStruct.setHeight(height);
        drawTextStruct.setCharacterSpace(characterSpace);
        drawTextStruct.setColor(color);
        drawTextStruct.setText(text);
        drawTextStruct.draw();
        return drawTextStruct;
    }

    /**
     * <p>drawText.</p>
     *
     * @param font           a {@link com.xenoamess.cyan_potion.base.visual.Font} object.
     * @param centerPosX     a float.
     * @param centerPosY     a float.
     * @param height         a float.
     * @param characterSpace a float.
     * @param color          a {@link org.joml.Vector4f} object.
     * @param text           a {@link java.lang.String} object.
     * @return a {@link com.xenoamess.cyan_potion.base.visual.DrawTextStruct} object.
     */
    public DrawTextStruct drawTextCenter(
            Font font,
            float centerPosX,
            float centerPosY,
            float height,
            float characterSpace,
            Vector4fc color,
            String text
    ) {
        characterSpace = characterSpace / (float) this.getLogicWindowWidth() * (float) this.getRealWindowWidth();

        DrawTextStruct drawTextStruct = new DrawTextStruct();
        drawTextStruct.setFont(font);
        drawTextStruct.setCharacterSpace(characterSpace);
        drawTextStruct.setColor(color);
        drawTextStruct.setText(text);
        drawTextCenter(drawTextStruct, centerPosX, centerPosY, height);
        return drawTextStruct;
    }

    /**
     * Draws a text layout at the given logical center and height. Configure its text, font, color and
     * character spacing in framebuffer pixels before drawing. Reuse the same layout on subsequent draws.
     */
    public void drawTextCenter(DrawTextStruct layout, float centerPosX, float centerPosY, float height) {
        float realHeight = height / (float) getLogicWindowHeight() * getRealWindowHeight();
        if (Float.compare(layout.getHeight(), realHeight) != 0) {
            layout.setHeight(realHeight);
        }
        layout.setLeftTopPosXY(Float.NaN, Float.NaN);
        layout.setCenterPosXY(centerPosX / (float) getLogicWindowWidth() * getRealWindowWidth(),
                centerPosY / (float) getLogicWindowHeight() * getRealWindowHeight());
        layout.draw();
    }

    /**
     * <p>drawText.</p>
     *
     * @param font           a {@link com.xenoamess.cyan_potion.base.visual.Font} object.
     * @param leftTopPosX    a float.
     * @param leftTopPosY    a float.
     * @param width          a float.
     * @param height         a float.
     * @param characterSpace a float.
     * @param color          a {@link org.joml.Vector4f} object.
     * @param text           a {@link java.lang.String} object.
     * @return a {@link com.xenoamess.cyan_potion.base.visual.DrawTextStruct} object.
     */
    @SuppressWarnings("unused")
    public DrawTextStruct drawTextLeftTop(
            Font font,
            float leftTopPosX,
            float leftTopPosY,
            float width,
            float height,
            float characterSpace,
            Vector4fc color,
            String text
    ) {
        leftTopPosX = leftTopPosX / (float) this.getLogicWindowWidth() * (float) this.getRealWindowWidth();
        leftTopPosY = leftTopPosY / (float) this.getLogicWindowHeight() * (float) this.getRealWindowHeight();
        width = width / (float) this.getLogicWindowWidth() * (float) this.getRealWindowWidth();
        height = height / (float) this.getLogicWindowHeight() * (float) this.getRealWindowHeight();
        characterSpace = characterSpace / (float) this.getLogicWindowWidth() * (float) this.getRealWindowWidth();

        DrawTextStruct drawTextStruct = new DrawTextStruct();
        drawTextStruct.setFont(font);
        drawTextStruct.setLeftTopPosXY(leftTopPosX, leftTopPosY);
        drawTextStruct.setWidth(width);
        drawTextStruct.setHeight(height);
        drawTextStruct.setCharacterSpace(characterSpace);
        drawTextStruct.setColor(color);
        drawTextStruct.setText(text);
        drawTextStruct.draw();
        return drawTextStruct;
    }

    /**
     * <p>drawText.</p>
     *
     * @param font           a {@link com.xenoamess.cyan_potion.base.visual.Font} object.
     * @param centerPosX     a float.
     * @param centerPosY     a float.
     * @param width          a float.
     * @param height         a float.
     * @param characterSpace a float.
     * @param color          a {@link org.joml.Vector4f} object.
     * @param text           a {@link java.lang.String} object.
     * @return a {@link com.xenoamess.cyan_potion.base.visual.DrawTextStruct} object.
     */
    @SuppressWarnings("unused")
    public DrawTextStruct drawTextCenter(
            Font font,
            float centerPosX,
            float centerPosY,
            float width,
            float height,
            float characterSpace,
            Vector4fc color,
            String text
    ) {
        centerPosX = centerPosX / (float) this.getLogicWindowWidth() * (float) this.getRealWindowWidth();
        centerPosY = centerPosY / (float) this.getLogicWindowHeight() * (float) this.getRealWindowHeight();
        width = width / (float) this.getLogicWindowWidth() * (float) this.getRealWindowWidth();
        height = height / (float) this.getLogicWindowHeight() * (float) this.getRealWindowHeight();
        characterSpace = characterSpace / (float) this.getLogicWindowWidth() * (float) this.getRealWindowWidth();

        DrawTextStruct drawTextStruct = new DrawTextStruct();
        drawTextStruct.setFont(font);
        drawTextStruct.setCenterPosXY(centerPosX, centerPosY);
        drawTextStruct.setWidth(width);
        drawTextStruct.setHeight(height);
        drawTextStruct.setCharacterSpace(characterSpace);
        drawTextStruct.setColor(color);
        drawTextStruct.setText(text);
        drawTextStruct.draw();
        return drawTextStruct;
    }

    /**
     * <p>drawText.</p>
     *
     * @param font        a {@link com.xenoamess.cyan_potion.base.visual.Font} object.
     * @param leftTopPosX a float.
     * @param leftTopPosY a float.
     * @param height      a float.
     * @param color       a {@link org.joml.Vector4f} object.
     * @param text        a {@link java.lang.String} object.
     * @return a {@link com.xenoamess.cyan_potion.base.visual.DrawTextStruct} object.
     */
    public DrawTextStruct drawTextLeftTop(
            Font font,
            float leftTopPosX,
            float leftTopPosY,
            float height,
            Vector4fc color,
            String text
    ) {
        return this.drawTextLeftTop(font, leftTopPosX, leftTopPosY, height, 0, color, text);
    }

    /**
     * <p>drawText.</p>
     *
     * @param font       a {@link com.xenoamess.cyan_potion.base.visual.Font} object.
     * @param centerPosX a float.
     * @param centerPosY a float.
     * @param height     a float.
     * @param color      a {@link org.joml.Vector4f} object.
     * @param text       a {@link java.lang.String} object.
     * @return a {@link com.xenoamess.cyan_potion.base.visual.DrawTextStruct} object.
     */
    public DrawTextStruct drawTextCenter(
            Font font,
            float centerPosX,
            float centerPosY,
            float height,
            Vector4fc color,
            String text
    ) {
        return this.drawTextCenter(font, centerPosX, centerPosY, height, 0, color, text);
    }

    /**
     * <p>drawText.</p>
     *
     * @param font        font
     * @param leftTopPosX a float.
     * @param leftTopPosY a float.
     * @param height      a float.
     * @param text        text
     * @return a {@link com.xenoamess.cyan_potion.base.visual.DrawTextStruct} object.
     */
    public DrawTextStruct drawTextLeftTop(
            Font font,
            float leftTopPosX,
            float leftTopPosY,
            float height,
            String text
    ) {
        return this.drawTextLeftTop(font, leftTopPosX, leftTopPosY, height, Colors.WHITE, text);
    }

    /**
     * <p>drawText.</p>
     *
     * @param font       font
     * @param centerPosX a float.
     * @param centerPosY a float.
     * @param height     a float.
     * @param text       text
     * @return a {@link com.xenoamess.cyan_potion.base.visual.DrawTextStruct} object.
     */
    public DrawTextStruct drawTextCenter(
            Font font,
            float centerPosX,
            float centerPosY,
            float height,
            String text
    ) {
        return this.drawTextCenter(font, centerPosX, centerPosY, height, Colors.WHITE, text);
    }

    /**
     * <p>drawText.</p>
     *
     * @param font        font
     * @param leftTopPosX a float.
     * @param leftTopPosY a float.
     * @param text        text
     * @return a {@link com.xenoamess.cyan_potion.base.visual.DrawTextStruct} object.
     */
    @SuppressWarnings("unused")
    public DrawTextStruct drawTextLeftTop(
            Font font,
            float leftTopPosX,
            float leftTopPosY,
            String text
    ) {
        return this.drawTextLeftTop(font, leftTopPosX, leftTopPosY, 30, text);
    }

    /**
     * <p>drawText.</p>
     *
     * @param font       font
     * @param centerPosX a float.
     * @param centerPosY a float.
     * @param text       text
     * @return a {@link com.xenoamess.cyan_potion.base.visual.DrawTextStruct} object.
     */
    @SuppressWarnings("unused")
    public DrawTextStruct drawTextCenter(
            Font font,
            float centerPosX,
            float centerPosY,
            String text
    ) {
        return this.drawTextCenter(font, centerPosX, centerPosY, 30, text);
    }

    //---drawText end---

    /**
     * <p>bindGlViewportToFullWindow.</p>
     */
    public void bindGlViewportToFullWindow() {
        glViewport(0, 0, framebufferWidth, framebufferHeight);
    }

    //---shortcuts start---

    /**
     * <p>getResourceManager.</p>
     *
     * @return a {@link com.xenoamess.cyan_potion.base.memory.ResourceManager} object.
     */
    @SuppressWarnings("unused")
    public ResourceManager getResourceManager() {
        return this.getGameManager().getResourceManager();
    }

    /**
     * <p>getDataCenter.</p>
     *
     * @return a {@link com.xenoamess.cyan_potion.base.DataCenter} object.
     */
    @SuppressWarnings("unused")
    public DataCenter getDataCenter() {
        return this.getGameManager().getDataCenter();
    }

    //---shortcuts end---

    /**
     * Returns the latest logical cursor position, which can be outside the logical window bounds.
     *
     * @return a {@link com.xenoamess.cyan_potion.base.areas.AbstractPoint} object.
     */
    public AbstractPoint getMousePoint() {
        return new SimpleImmutablePoint(this.getMousePosX(), this.getMousePosY());
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public float getLeftTopPosX() {
        return 0;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public float getLeftTopPosY() {
        return 0;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public float getWidth() {
        return this.getLogicWindowWidth();
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public float getHeight() {
        return this.getLogicWindowHeight();
    }

    /**
     * {@inheritDoc}
     * game window's leftTopPosX is fixed to 0, can not change it.
     */
    @Override
    public void setLeftTopPosX(float leftTopPosX) {
        throw new UnsupportedOperationException("do not support setting left top pos for GameWindow.");
    }

    /**
     * {@inheritDoc}
     * game window's leftTopPosY is fixed to 0, can not change it.
     */
    @Override
    public void setLeftTopPosY(float leftTopPosY) {
        throw new UnsupportedOperationException("do not support setting left top pos for GameWindow.");
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public void setWidth(float width) {
        this.setLogicWindowWidth((int) width);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public void setHeight(float height) {
        this.setLogicWindowHeight((int) height);
    }
}
