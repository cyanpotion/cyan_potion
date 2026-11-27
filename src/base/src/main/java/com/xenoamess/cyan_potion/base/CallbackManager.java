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
import com.xenoamess.cyan_potion.base.events.Event;
import com.xenoamess.cyan_potion.base.events.WindowResizeEvent;
import com.xenoamess.cyan_potion.base.io.DropFilesEvent;
import com.xenoamess.cyan_potion.base.io.input.keyboard.CharEvent;
import com.xenoamess.cyan_potion.base.io.input.keyboard.KeyboardEvent;
import com.xenoamess.cyan_potion.base.io.input.mouse.MouseScrollEvent;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.Setter;
import lombok.ToString;
import org.lwjgl.glfw.GLFWCharCallbackI;
import org.lwjgl.glfw.GLFWDropCallbackI;
import org.lwjgl.glfw.GLFWErrorCallback;
import org.lwjgl.glfw.GLFWErrorCallbackI;
import org.lwjgl.glfw.GLFWJoystickCallback;
import org.lwjgl.glfw.GLFWJoystickCallbackI;
import org.lwjgl.glfw.GLFWKeyCallback;
import org.lwjgl.glfw.GLFWKeyCallbackI;
import org.lwjgl.glfw.GLFWMouseButtonCallbackI;
import org.lwjgl.glfw.GLFWScrollCallbackI;
import org.lwjgl.glfw.GLFWWindowCloseCallback;
import org.lwjgl.glfw.GLFWWindowCloseCallbackI;
import org.lwjgl.glfw.GLFWWindowSizeCallbackI;
import org.lwjgl.system.Callback;
import org.lwjgl.system.JNI;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import static org.lwjgl.glfw.GLFW.GLFW_NOT_INITIALIZED;
import static org.lwjgl.glfw.GLFW.glfwGetError;
import static org.lwjgl.glfw.GLFW.glfwGetPlatform;
import static org.lwjgl.glfw.GLFW.glfwSetCharCallback;
import static org.lwjgl.glfw.GLFW.glfwSetDropCallback;
import static org.lwjgl.glfw.GLFW.glfwSetKeyCallback;
import static org.lwjgl.glfw.GLFW.glfwSetMouseButtonCallback;
import static org.lwjgl.glfw.GLFW.glfwSetScrollCallback;
import static org.lwjgl.glfw.GLFW.glfwSetWindowCloseCallback;
import static org.lwjgl.glfw.GLFW.glfwSetWindowSizeCallback;
import static org.lwjgl.glfw.GLFW.nglfwSetErrorCallback;
import static org.lwjgl.glfw.GLFW.nglfwSetJoystickCallback;
import static org.lwjgl.system.MemoryUtil.NULL;

/**
 * <p>Callbacks class.</p>
 *
 * @author XenoAmess
 * @version 0.162.3
 */
@EqualsAndHashCode(callSuper = true)
@ToString
public class CallbackManager extends SubManager {
    @JsonIgnore
    private static final transient Logger LOGGER =
            LoggerFactory.getLogger(CallbackManager.class);
    private static final GLFWJoystickCallbackI DEFAULT_JOYSTICK_CALLBACK =
            (joystick, event) -> LOGGER.debug("jid : {}, event : {}", joystick, event);

    @EqualsAndHashCode.Exclude
    @ToString.Exclude
    private GLFWErrorCallback installedErrorCallback;
    @EqualsAndHashCode.Exclude
    @ToString.Exclude
    private volatile long previousErrorCallback;
    @EqualsAndHashCode.Exclude
    @ToString.Exclude
    private volatile Thread glfwProbeThread;
    @EqualsAndHashCode.Exclude
    @ToString.Exclude
    private GLFWJoystickCallback installedJoystickCallback;
    @EqualsAndHashCode.Exclude
    @ToString.Exclude
    private long previousJoystickCallback;
    @EqualsAndHashCode.Exclude
    @ToString.Exclude
    private volatile Thread windowCallbackThread;

    /**
     * <p>Constructor for Callbacks.</p>
     *
     * @param gameManager gameManager
     */
    public CallbackManager(GameManager gameManager) {
        super(gameManager);
    }

    @SuppressWarnings("unused")
    @Override
    public void init() {
        //do nothing
    }

    @SuppressWarnings("unused")
    @Override
    public void update() {
        //do nothing
    }

    @Override
    public void close() {
        GameWindow window = getGameManager().getGameWindow();
        if (window == null || window.getWindow() == 0) {
            return;
        }
        GLFWWindowCloseCallback glfwWindowCloseCallback =
                glfwSetWindowCloseCallback(window.getWindow(), null);
        if (glfwWindowCloseCallback != null) {
            glfwWindowCloseCallback.free();
        }
        GLFWKeyCallback glfwKeyCallback = glfwSetKeyCallback(window.getWindow(), null);
        if (glfwKeyCallback != null) {
            glfwKeyCallback.free();
        }
    }

    @Getter
    @Setter
    private GLFWWindowCloseCallbackI windowCloseCallback =
            window -> {
                LOGGER.debug("Alright I exit.");
                getGameManager().shutdown();
            };


    //-----CallbackIs

    @Getter
    @Setter
    private GLFWErrorCallbackI errorCallback = null;

    @Getter
    @Setter
    private GLFWKeyCallbackI keyCallback =
            (long window, int key, int scancode, int action, int mods) -> {
                Event event = new KeyboardEvent(window, key, scancode, action, mods);
                getGameManager().eventListAdd(event);
            };

    @Getter
    private volatile GLFWJoystickCallbackI joystickCallback = DEFAULT_JOYSTICK_CALLBACK;

    /**
     * Sets the GLFW joystick notification handler. A live window on the calling thread
     * installs it immediately. Requests from other threads take effect before the next engine event poll.
     *
     * @param joystickCallback the requested handler, or null to ignore joystick notifications
     */
    public void setJoystickCallback(GLFWJoystickCallbackI joystickCallback) {
        this.joystickCallback = joystickCallback;
        installJoystickCallbackIfRequested();
    }

    @Getter
    @Setter
    private GLFWMouseButtonCallbackI mouseButtonCallback =
            (long window, int button, int action, int mods) -> {
                GameWindow gameWindow = getGameManager().getGameWindow();
                Event event = gameWindow.readMouseButtonEvent(window, button, action, mods);
                getGameManager().eventListAdd(event);
            };

    @Getter
    @Setter
    private GLFWScrollCallbackI scrollCallback =
            (long window, double xoffset, double yoffset) -> {
                Event event = window == NULL ? new MouseScrollEvent(window, xoffset, yoffset)
                        : getGameManager().getGameWindow().readMouseScrollEvent(window, xoffset, yoffset);
                getGameManager().eventListAdd(event);
            };

    @Getter
    @Setter
    private GLFWWindowSizeCallbackI windowSizeCallback =
            (long window, int width, int height) -> {
                Event event = new WindowResizeEvent(window, width, height);
                getGameManager().eventListAdd(event);
            };

    @Getter
    @Setter
    private GLFWCharCallbackI charCallback =
            (long window, int codepoint) -> {
                Event event = new CharEvent(window, codepoint);
                getGameManager().eventListAdd(event);
            };

    @Getter
    @Setter
    private GLFWDropCallbackI dropCallback =
            (long window, int count, long names) -> {
                Event event = new DropFilesEvent(window, count, names);
                getGameManager().eventListAdd(event);
            };

    //-----wrap callback functions-----

    /**
     * <p>wrapErrorCallback.</p>
     *
     * @return a {@link org.lwjgl.glfw.GLFWErrorCallbackI} object.
     */
    public GLFWErrorCallbackI wrapErrorCallback() {
        return (error, description) -> {
            if (error == GLFW_NOT_INITIALIZED && glfwProbeThread == Thread.currentThread()) {
                return;
            }
            GLFWErrorCallbackI callback = getErrorCallback();
            long previous = previousErrorCallback;
            if (callback != null) {
                callback.invoke(error, description);
            } else if (previous != NULL) {
                JNI.invokePV(error, description, previous);
            } else {
                LOGGER.error("GLFW error 0x{}: {}", Integer.toHexString(error),
                        GLFWErrorCallback.getDescription(description));
            }
        };
    }

    boolean installErrorCallback() {
        if (installedErrorCallback != null) {
            return false;
        }
        GLFWErrorCallback callback = GLFWErrorCallback.create(wrapErrorCallback());
        try {
            previousErrorCallback = nglfwSetErrorCallback(callback.address());
            installedErrorCallback = callback;
            return true;
        } catch (RuntimeException | Error failure) {
            callback.free();
            throw failure;
        }
    }

    boolean isGlfwInitialized() {
        glfwProbeThread = Thread.currentThread();
        try {
            if (glfwGetPlatform() != 0) {
                return true;
            }
            // Consume the expected GLFW_NOT_INITIALIZED result without notifying callback consumers.
            glfwGetError(null);
            return false;
        } finally {
            glfwProbeThread = null;
        }
    }

    void restoreErrorCallback() {
        if (installedErrorCallback != null) {
            long current = nglfwSetErrorCallback(NULL);
            nglfwSetErrorCallback(current == installedErrorCallback.address() ? previousErrorCallback : current);
            installedErrorCallback.free();
            installedErrorCallback = null;
            previousErrorCallback = NULL;
        }
    }

    /**
     * <p>wrapWindowCloseCallback.</p>
     *
     * @return a {@link org.lwjgl.glfw.GLFWWindowCloseCallbackI} object.
     */
    public GLFWWindowCloseCallbackI wrapWindowCloseCallback() {
        return window -> CallbackManager.this.getWindowCloseCallback().invoke(window);
    }

    /**
     * <p>wrapKeyCallback.</p>
     *
     * @return a {@link org.lwjgl.glfw.GLFWKeyCallbackI} object.
     */
    public GLFWKeyCallbackI wrapKeyCallback() {
        return (window,
                key,
                scancode,
                action,
                mods) ->
                CallbackManager.this.getKeyCallback().invoke(
                        window,
                        key,
                        scancode,
                        action,
                        mods
                );
    }

    /**
     * <p>wrapJoystickCallback.</p>
     *
     * @return a {@link org.lwjgl.glfw.GLFWJoystickCallbackI} object.
     */
    public GLFWJoystickCallbackI wrapJoystickCallback() {
        return (jid, event) -> {
            GLFWJoystickCallbackI handler = getJoystickCallback();
            if (handler != null) {
                handler.invoke(jid, event);
            }
        };
    }

    /**
     * <p>wrapMouseButtonCallback.</p>
     *
     * @return a {@link org.lwjgl.glfw.GLFWMouseButtonCallbackI} object.
     */
    public GLFWMouseButtonCallbackI wrapMouseButtonCallback() {
        return (window,
                button,
                action,
                mods) ->
                CallbackManager.this.getMouseButtonCallback().invoke(
                        window,
                        button,
                        action,
                        mods
                );
    }

    /**
     * <p>wrapScrollCallback.</p>
     *
     * @return a {@link org.lwjgl.glfw.GLFWScrollCallbackI} object.
     */
    public GLFWScrollCallbackI wrapScrollCallback() {
        return (window, xoffset, yoffset) -> CallbackManager.this.getScrollCallback().invoke(window, xoffset, yoffset);
    }

    /**
     * <p>wrapWindowSizeCallback.</p>
     *
     * @return a {@link org.lwjgl.glfw.GLFWWindowSizeCallbackI} object.
     */
    public GLFWWindowSizeCallbackI wrapWindowSizeCallback() {
        return (window, width, height) -> {
            getGameManager().getGameWindow().setRealWindowSize(width, height);
            getWindowSizeCallback().invoke(window, width, height);
        };
    }

    /**
     * <p>wrapCharCallback.</p>
     *
     * @return a {@link org.lwjgl.glfw.GLFWCharCallbackI} object.
     */
    public GLFWCharCallbackI wrapCharCallback() {
        return (window, codepoint) -> CallbackManager.this.getCharCallback().invoke(window, codepoint);
    }

    /**
     * <p>wrapDropCallback.</p>
     *
     * @return a {@link org.lwjgl.glfw.GLFWDropCallbackI} object.
     */
    public GLFWDropCallbackI wrapDropCallback() {
        return (window, count, names) -> CallbackManager.this.getDropCallback().invoke(window, count, names);
    }

    public void setWrapperCallbacks(GameWindow gameWindow) {
        installErrorCallback();

        glfwSetKeyCallback(
                gameWindow.getWindow(),
                this.wrapKeyCallback()
        );

        glfwSetCharCallback(
                gameWindow.getWindow(),
                this.wrapCharCallback()
        );

        glfwSetMouseButtonCallback(
                gameWindow.getWindow(),
                this.wrapMouseButtonCallback()
        );

        glfwSetScrollCallback(
                gameWindow.getWindow(),
                this.wrapScrollCallback()
        );

        windowCallbackThread = Thread.currentThread();
        installJoystickCallbackIfRequested();

        glfwSetWindowCloseCallback(
                gameWindow.getWindow(),
                this.wrapWindowCloseCallback()
        );

        glfwSetWindowSizeCallback(
                gameWindow.getWindow(),
                this.wrapWindowSizeCallback()
        );

        glfwSetDropCallback(
                gameWindow.getWindow(),
                this.wrapDropCallback()
        );
    }

    void installJoystickCallbackIfRequested() {
        if (windowCallbackThread != Thread.currentThread() || installedJoystickCallback != null) {
            return;
        }
        GLFWJoystickCallbackI handler = getJoystickCallback();
        GameManager manager = getGameManager();
        if (handler == null || (handler == DEFAULT_JOYSTICK_CALLBACK
                && (manager == null || !manager.getDataCenter().isDebugEnabled()))) {
            return;
        }

        installedJoystickCallback = GLFWJoystickCallback.create(wrapJoystickCallback());
        previousJoystickCallback = nglfwSetJoystickCallback(installedJoystickCallback.address());
    }

    public void freeWrapperCallbacks(GameWindow gameWindow) {
        windowCallbackThread = null;
        restoreErrorCallback();

        free(
                glfwSetKeyCallback(
                        gameWindow.getWindow(),
                        null
                )
        );

        free(
                glfwSetCharCallback(
                        gameWindow.getWindow(),
                        null
                )
        );

        free(
                glfwSetMouseButtonCallback(
                        gameWindow.getWindow(),
                        null
                )
        );

        free(
                glfwSetScrollCallback(
                        gameWindow.getWindow(),
                        null
                )
        );

        if (installedJoystickCallback != null) {
            long current = nglfwSetJoystickCallback(NULL);
            nglfwSetJoystickCallback(current == installedJoystickCallback.address() ? previousJoystickCallback : current);
            installedJoystickCallback.free();
            installedJoystickCallback = null;
            previousJoystickCallback = NULL;
        }

        free(
                glfwSetWindowCloseCallback(
                        gameWindow.getWindow(),
                        null
                )
        );

        free(
                glfwSetWindowSizeCallback(
                        gameWindow.getWindow(),
                        null
                )
        );

        free(
                glfwSetDropCallback(
                        gameWindow.getWindow(),
                        null
                )
        );

        //-----

        free(keyCallback);
        free(joystickCallback);
        free(mouseButtonCallback);
        free(scrollCallback);
        free(windowSizeCallback);
        free(charCallback);
        free(dropCallback);
    }

    public static void free(Callback callback) {
        if (callback == null) {
            return;
        }
        callback.free();
    }

    public static void free(Object callbackI) {
        if (callbackI instanceof Callback) {
            free((Callback) callbackI);
        }
    }
}
