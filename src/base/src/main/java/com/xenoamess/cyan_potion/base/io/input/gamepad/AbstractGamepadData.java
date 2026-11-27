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

package com.xenoamess.cyan_potion.base.io.input.gamepad;

import com.xenoamess.cyan_potion.base.GameWindow;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.ToString;

import java.util.BitSet;

import static org.lwjgl.glfw.GLFW.GLFW_PRESS;
import static org.lwjgl.glfw.GLFW.GLFW_RELEASE;
import static org.lwjgl.glfw.GLFW.GLFW_REPEAT;

/**
 * <p>Abstract AbstractGamepadData class.</p>
 *
 * @author XenoAmess
 * @version 0.162.3
 */

@EqualsAndHashCode
@ToString
public abstract class AbstractGamepadData {
    @EqualsAndHashCode.Exclude
    @ToString.Exclude
    @Getter
    private final AbstractGamepadDevice gamepadDevice;

    @EqualsAndHashCode.Exclude
    @ToString.Exclude
    private final BitSet pressedButtons = new BitSet();

    /**
     * <p>Constructor for AbstractGamepadData.</p>
     *
     * @param gamepadDevice gamepadDevice
     */
    public AbstractGamepadData(AbstractGamepadDevice gamepadDevice) {
        this.gamepadDevice = gamepadDevice;
    }

    /**
     * <p>updateGamepadStatus.</p>
     *
     * @param gameWindow gameWindow
     */
    public abstract void updateGamepadStatus(GameWindow gameWindow);

    /**
     * <p>reset.</p>
     */
    public abstract void reset();

    /**
     * <p>update.</p>
     *
     * @param gameWindow gameWindow
     */
    public void update(GameWindow gameWindow) {
        AbstractGamepadDevice gamepadDeviceLocal = this.getGamepadDevice();
        if (gamepadDeviceLocal != null) {
            gamepadDeviceLocal.update();
        }

        if (gamepadDeviceLocal == null || !gamepadDeviceLocal.isConnected()) {
            disconnect(gameWindow);
        } else {
            updateGamepadStatus(gameWindow);
        }
    }

    void disconnect(GameWindow gameWindow) {
        if (gameWindow == null) {
            pressedButtons.clear();
        } else {
            for (int key = pressedButtons.nextSetBit(0); key >= 0; key = pressedButtons.nextSetBit(key + 1)) {
                updateButton(gameWindow, key, false);
            }
        }
        reset();
    }

    /** Applies the current sample for a button, preserving press, repeat and release order. */
    protected final void updateButton(GameWindow gameWindow, int key, boolean pressed) {
        boolean wasPressed = pressedButtons.get(key);
        if (!wasPressed && !pressed) {
            return;
        }
        int action = pressed ? (wasPressed ? GLFW_REPEAT : GLFW_PRESS) : GLFW_RELEASE;
        gameWindow.getGameManager().eventListAdd(new GamepadButtonEvent(gameWindow.getWindow(), key, action, gamepadDevice));
        pressedButtons.set(key, pressed);
    }
}
