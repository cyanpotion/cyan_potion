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

import com.github.strikerx3.jxinput.XInputAxes;
import com.github.strikerx3.jxinput.XInputButtons;
import com.github.strikerx3.jxinput.XInputComponents;
import com.xenoamess.cyan_potion.base.GameWindow;
import lombok.EqualsAndHashCode;
import lombok.ToString;

/**
 * this class is used as data class, (struct)
 * thus it will not be fully encapsulated.
 *
 * @author XenoAmess
 * @version 0.162.3
 * @see JXInputGamepadDevice
 * @deprecated
 */
@SuppressWarnings("DeprecatedIsStillUsed")
@EqualsAndHashCode(callSuper = true)
@ToString
@Deprecated
public class JXInputGamepadData extends AbstractGamepadData {
    /**
     * Constant <code>JXINPUT_KEY_A=0</code>
     */
    public static final int JXINPUT_KEY_A = 0;
    /**
     * Constant <code>JXINPUT_KEY_B=1</code>
     */
    public static final int JXINPUT_KEY_B = 1;
    /**
     * Constant <code>JXINPUT_KEY_X=2</code>
     */
    public static final int JXINPUT_KEY_X = 2;
    /**
     * Constant <code>JXINPUT_KEY_Y=3</code>
     */
    public static final int JXINPUT_KEY_Y = 3;
    /**
     * Constant <code>JXINPUT_KEY_BACK=4</code>
     */
    public static final int JXINPUT_KEY_BACK = 4;
    /**
     * Constant <code>JXINPUT_KEY_START=5</code>
     */
    public static final int JXINPUT_KEY_START = 5;
    /**
     * Constant <code>JXINPUT_KEY_LB=6</code>
     */
    public static final int JXINPUT_KEY_LB = 6;
    /**
     * Constant <code>JXINPUT_KEY_RB=7</code>
     */
    public static final int JXINPUT_KEY_RB = 7;
    /**
     * Constant <code>JXINPUT_KEY_L=8</code>
     */
    public static final int JXINPUT_KEY_L = 8;
    /**
     * Constant <code>JXINPUT_KEY_R=9</code>
     */
    public static final int JXINPUT_KEY_R = 9;
    /**
     * Constant <code>JXINPUT_KEY_UP=10</code>
     */
    public static final int JXINPUT_KEY_UP = 10;
    /**
     * Constant <code>JXINPUT_KEY_DOWN=11</code>
     */
    public static final int JXINPUT_KEY_DOWN = 11;
    /**
     * Constant <code>JXINPUT_KEY_LEFT=12</code>
     */
    public static final int JXINPUT_KEY_LEFT = 12;
    /**
     * Constant <code>JXINPUT_KEY_RIGHT=13</code>
     */
    public static final int JXINPUT_KEY_RIGHT = 13;
    /**
     * Constant <code>JXINPUT_KEY_GUIDE=14</code>
     */
    public static final int JXINPUT_KEY_GUIDE = 14;
    /**
     * Constant <code>JXINPUT_KEY_UNKNOWN=15</code>
     */
    public static final int JXINPUT_KEY_UNKNOWN = 15;
    /**
     * Constant <code>JXINPUT_KEY_LT=16</code>
     */
    public static final int JXINPUT_KEY_LT = 16;
    /**
     * Constant <code>JXINPUT_KEY_RT=17</code>
     */
    public static final int JXINPUT_KEY_RT = 17;
    /**
     * Constant <code>JXINPUT_KEY_LAST=17</code>
     */
    public static final int JXINPUT_KEY_LAST = 17;


    /**
     * Constant <code>DPAD_CENTER=-1</code>
     */
    public static final int DPAD_CENTER = -1;
    /**
     * Constant <code>DPAD_UP_LEFT=0</code>
     */
    public static final int DPAD_UP_LEFT = 0;
    /**
     * Constant <code>DPAD_UP=1</code>
     */
    public static final int DPAD_UP = 1;
    /**
     * Constant <code>DPAD_UP_RIGHT=2</code>
     */
    public static final int DPAD_UP_RIGHT = 2;
    /**
     * Constant <code>DPAD_RIGHT=3</code>
     */
    public static final int DPAD_RIGHT = 3;
    /**
     * Constant <code>DPAD_DOWN_RIGHT=4</code>
     */
    public static final int DPAD_DOWN_RIGHT = 4;
    /**
     * Constant <code>DPAD_DOWN=5</code>
     */
    public static final int DPAD_DOWN = 5;
    /**
     * Constant <code>DPAD_DOWN_LEFT=6</code>
     */
    public static final int DPAD_DOWN_LEFT = 6;
    /**
     * Constant <code>DPAD_LEFT=7</code>
     */
    public static final int DPAD_LEFT = 7;


    public boolean a;
    public boolean b;
    public boolean x;
    public boolean y;
    public boolean back;
    public boolean start;
    public boolean lShoulder;
    public boolean rShoulder;
    public boolean lThumb;
    public boolean rThumb;
    public boolean up;
    public boolean down;
    public boolean left;
    public boolean right;
    public boolean guide;
    public boolean unknown;

    public int lxRaw, lyRaw;
    public int rxRaw, ryRaw;
    public int ltRaw, rtRaw;
    public float lx, ly;
    public float rx, ry;
    public float lt, rt;
    public int dpad = DPAD_CENTER;


    /**
     * Returns an integer representing the current direction of the D-Pad.
     *
     * @param up    the up button state
     * @param down  the down button state
     * @param left  the left button state
     * @param right the right button state
     * @return one of the <code>DPAD_*</code> values of this class
     */
    @SuppressWarnings("unused")
    public static int dpadFromButtons(final boolean up, final boolean down,
                                      final boolean left, final boolean right) {
        boolean u = up;
        boolean d = down;
        boolean l = left;
        boolean r = right;

        // Fix invalid buttons (cancel up-down and left-right)
        if (u && d) {
            u = d = false;
        }
        if (l && r) {
            l = r = false;
        }

        // Now we have 9 cases:
        //         left             center        right
        // up      DPAD_UP_LEFT     DPAD_UP       DPAD_UP_RIGHT
        // center  DPAD_LEFT        DPAD_CENTER   DPAD_RIGHT
        // down    DPAD_DOWN_LEFT   DPAD_DOWN     DPAD_DOWN_RIGHT

        if (u) {
            if (l) {
                return DPAD_UP_LEFT;
            }
            if (r) {
                return DPAD_UP_RIGHT;
            }
            return DPAD_UP;
        }
        if (d) {
            if (l) {
                return DPAD_DOWN_LEFT;
            }
            if (r) {
                return DPAD_DOWN_RIGHT;
            }
            return DPAD_DOWN;
        }
        // vertical center
        if (l) {
            return DPAD_LEFT;
        }
        if (r) {
            return DPAD_RIGHT;
        }
        return DPAD_CENTER;
    }


    /**
     * {@inheritDoc}
     */
    @Override
    public void reset() {
        this.a = this.b = this.x = this.y = false;
        this.back = this.start = false;
        this.lShoulder = this.rShoulder = false;
        this.lThumb = this.rThumb = false;
        this.up = this.down = this.left = this.right = false;
        this.guide = this.unknown = false;
        this.lxRaw = this.lyRaw = 0;
        this.rxRaw = this.ryRaw = 0;
        this.ltRaw = this.rtRaw = 0;
        this.lx = this.ly = 0f;
        this.rx = this.ry = 0f;
        this.lt = this.rt = 0f;
        this.dpad = DPAD_CENTER;
    }

    /**
     * <p>copy.</p>
     *
     * @param buttons buttons
     */
    protected void copy(final XInputButtons buttons) {
        this.a = buttons.a;
        this.b = buttons.b;
        this.x = buttons.x;
        this.y = buttons.y;
        this.back = buttons.back;
        this.start = buttons.start;
        this.lShoulder = buttons.lShoulder;
        this.rShoulder = buttons.rShoulder;
        this.lThumb = buttons.lThumb;
        this.rThumb = buttons.rThumb;
        this.up = buttons.up;
        this.down = buttons.down;
        this.left = buttons.left;
        this.right = buttons.right;
        this.guide = buttons.guide;
        this.unknown = buttons.unknown;
    }

    /**
     * <p>copy.</p>
     *
     * @param axes axes
     */
    protected void copy(final XInputAxes axes) {
        this.lxRaw = axes.lxRaw;
        this.lyRaw = axes.lyRaw;
        this.rxRaw = axes.rxRaw;
        this.ryRaw = axes.ryRaw;
        this.ltRaw = axes.ltRaw;
        this.rtRaw = axes.rtRaw;
        this.lx = axes.lx;
        this.ly = axes.ly;
        this.rx = axes.rx;
        this.ry = axes.ry;
        this.lt = axes.lt;
        this.rt = axes.rt;
        this.dpad = axes.dpad;
    }


    /**
     * <p>Constructor for JXInputGamepadData.</p>
     *
     * @param gamepadDevice gamepadDevice
     */
    public JXInputGamepadData(AbstractGamepadDevice gamepadDevice) {
        super(gamepadDevice);
    }


    /**
     * {@inheritDoc}
     */
    @Override
    public void updateGamepadStatus(GameWindow gameWindow) {
        XInputComponents components = ((JXInputGamepadDevice) getGamepadDevice()).getRawXInputDevice().getComponents();
        XInputButtons buttons = components.getButtons();
        XInputAxes axes = components.getAxes();

        updateButton(gameWindow, JXINPUT_KEY_A, buttons.a);
        updateButton(gameWindow, JXINPUT_KEY_B, buttons.b);
        updateButton(gameWindow, JXINPUT_KEY_X, buttons.x);
        updateButton(gameWindow, JXINPUT_KEY_Y, buttons.y);
        updateButton(gameWindow, JXINPUT_KEY_BACK, buttons.back);
        updateButton(gameWindow, JXINPUT_KEY_START, buttons.start);
        updateButton(gameWindow, JXINPUT_KEY_LB, buttons.lShoulder);
        updateButton(gameWindow, JXINPUT_KEY_RB, buttons.rShoulder);
        updateButton(gameWindow, JXINPUT_KEY_L, buttons.lThumb);
        updateButton(gameWindow, JXINPUT_KEY_R, buttons.rThumb);
        updateButton(gameWindow, JXINPUT_KEY_UP, buttons.up);
        updateButton(gameWindow, JXINPUT_KEY_DOWN, buttons.down);
        updateButton(gameWindow, JXINPUT_KEY_LEFT, buttons.left);
        updateButton(gameWindow, JXINPUT_KEY_RIGHT, buttons.right);
        updateButton(gameWindow, JXINPUT_KEY_GUIDE, buttons.guide);
        updateButton(gameWindow, JXINPUT_KEY_UNKNOWN, buttons.unknown);
        updateButton(gameWindow, JXINPUT_KEY_LT, axes.lt > 0.5f);
        updateButton(gameWindow, JXINPUT_KEY_RT, axes.rt > 0.5f);
        copy(buttons);
        copy(axes);
    }
}
