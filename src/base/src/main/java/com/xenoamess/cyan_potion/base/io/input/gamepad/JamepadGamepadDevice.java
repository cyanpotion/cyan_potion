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

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.studiohartman.jamepad.ControllerManager;
import com.studiohartman.jamepad.ControllerState;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.Setter;
import lombok.ToString;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * <p>JamepadGamepadDevice class.</p>
 *
 * @author XenoAmess
 * @version 0.162.3
 */
@EqualsAndHashCode(callSuper = true)
@ToString
public class JamepadGamepadDevice extends AbstractGamepadDevice {
    @SuppressWarnings("unused")
    @JsonIgnore
    private static final transient Logger LOGGER =
            LoggerFactory.getLogger(JamepadGamepadDevice.class);
    @Getter
    @Setter
    private int jamepadGamepadDeviceIndex;
    @Getter
    @Setter
    private ControllerManager jamepadControllerManager;
    @Getter
    @Setter
    private ControllerState jamepadControllerState;
    @EqualsAndHashCode.Exclude
    @ToString.Exclude
    private final AsyncJamepad async;

    /**
     * <p>Constructor for JamepadGamepadDevice.</p>
     *
     * @param jamepadControllerManager  a {@link com.studiohartman.jamepad.ControllerManager} object.
     * @param jamepadGamepadDeviceIndex a int.
     */
    public JamepadGamepadDevice(ControllerManager jamepadControllerManager, int jamepadGamepadDeviceIndex) {
        this.setJamepadControllerManager(jamepadControllerManager);
        this.setJamepadGamepadDeviceIndex(jamepadGamepadDeviceIndex);
        async = null;
    }

    JamepadGamepadDevice(AsyncJamepad backend, int slot) {
        async = backend;
        this.setJamepadGamepadDeviceIndex(slot);
    }

    /**
     * {@inheritDoc}
     * <p>
     * update of this will be performed in GamepadInputManager.
     *
     * @see GamepadInputManager#update
     */
    @Override
    public void update() {
        int slot = getJamepadGamepadDeviceIndex();
        setJamepadControllerState(async == null ? getJamepadControllerManager().getState(slot) : async.state(slot));
    }

    /**
     * {@inheritDoc}
     *
     * <p>A slot reports disconnected until its first controller sample.</p>
     */
    @Override
    public boolean isConnected() {
        ControllerState state = getJamepadControllerState();
        return state != null && state.isConnected;
    }

    /**
     * {@inheritDoc}
     *
     * <p>setVibration.</p>
     */
    @SuppressWarnings("unused")
    @Override
    public void setVibration(int leftVibration, int rightVibration) {
        this.setVibration(leftVibration, rightVibration, Integer.MAX_VALUE);
    }

    /**
     * Requests timed vibration with each motor strength clamped to the supported power range.
     *
     * @param leftVibration left motor strength, from 0 to 65535
     * @param rightVibration right motor strength, from 0 to 65535
     * @param duration_ms vibration duration in milliseconds
     */
    public void setVibration(int leftVibration, int rightVibration, int duration_ms) {
        int slot = getJamepadGamepadDeviceIndex();
        float left = fixVibrationPower(leftVibration) / (float) MAX_VIBRATION_POWER;
        float right = fixVibrationPower(rightVibration) / (float) MAX_VIBRATION_POWER;
        if (async == null) getJamepadControllerManager().doVibration(slot, left, right, duration_ms);
        else async.vibrate(slot, left, right, duration_ms);
    }

}
