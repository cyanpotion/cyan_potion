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
import com.github.strikerx3.jxinput.XInputAxes;
import com.github.strikerx3.jxinput.XInputButtons;
import com.github.strikerx3.jxinput.XInputComponents;
import com.github.strikerx3.jxinput.XInputDevice;
import com.github.strikerx3.jxinput.exceptions.XInputNotLoadedException;
import com.xenoamess.cyan_potion.base.GameManager;
import org.apache.commons.lang3.SystemUtils;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * @author XenoAmess
 */
public class GamepadInputManagerTest {
    @JsonIgnore
    private static final transient Logger LOGGER =
            LoggerFactory.getLogger(GamepadInputManagerTest.class);

    @Test
    @EnabledOnOs(OS.WINDOWS)
    void repeatedJamepadInitializationKeepsTheBackendAndSlotsUntilClose() {
        verifyRepeatedInitialization(false);
    }

    @Test
    @EnabledOnOs(OS.WINDOWS)
    void repeatedXInputInitializationKeepsTheSlotsUntilClose() {
        verifyRepeatedInitialization(true);
    }

    private static void verifyRepeatedInitialization(boolean useXInput) {
        try (var game = new GameManager()) {
            game.getDataCenter().setUsingJXInput(useXInput);
            var input = game.getGamepadInputManager();
            input.init();
            var originalSlots = List.copyOf(input.getGamepadDatas());
            var originalBackend = input.getJamepadControllerManager();
            assertFalse(originalSlots.isEmpty());
            assertCenteredDirections(originalSlots, useXInput);
            if (!useXInput) {
                assertNotNull(originalBackend);
            }

            try {
                input.init();
                assertEquals(originalSlots.size(), input.getGamepadDatas().size());
                assertSame(originalBackend, input.getJamepadControllerManager());
                for (int slot = 0; slot < originalSlots.size(); slot++) {
                    assertSame(originalSlots.get(slot), input.getGamepadDatas().get(slot));
                }
            } finally {
                if (originalBackend != null && originalBackend != input.getJamepadControllerManager()) {
                    originalBackend.quitSDLGamepad();
                }
            }

            input.close();
            assertTrue(input.getGamepadDatas().isEmpty());
            assertNull(input.getJamepadControllerManager());

            input.init();
            assertEquals(originalSlots.size(), input.getGamepadDatas().size());
            assertCenteredDirections(input.getGamepadDatas(), useXInput);
            if (!useXInput) {
                assertNotNull(input.getJamepadControllerManager());
                assertNotSame(originalBackend, input.getJamepadControllerManager());
            }
            for (int slot = 0; slot < originalSlots.size(); slot++) {
                assertNotSame(originalSlots.get(slot), input.getGamepadDatas().get(slot));
            }
        }
    }

    private static void assertCenteredDirections(List<AbstractGamepadData> slots, boolean useXInput) {
        for (AbstractGamepadData slot : slots) {
            if (useXInput) {
                assertEquals(JXInputGamepadData.DPAD_CENTER, ((JXInputGamepadData) slot).dpad);
            } else {
                assertEquals(JamepadGamepadData.DPAD_CENTER, ((JamepadGamepadData) slot).dpad);
            }
        }
    }

    @Test
    public void testXInput() {
        if (!SystemUtils.IS_OS_WINDOWS) {
            return;
        }

        XInputDevice[] devices = null;
        try {
            devices = XInputDevice.getAllDevices();
        } catch (XInputNotLoadedException e) {
            LOGGER.error("XInputDevice.getAllDevices() fails", e);
        }
        assertNotNull(devices);
        LOGGER.debug("devices count : " + devices.length);
        int nowI = 0;
        for (int i = 0; i < devices.length; i++) {
            if (devices[i].isConnected()) {
                nowI = i;
            }
        }

        XInputDevice device = null;

        // Retrieve the device for player 1

        try {
            device = XInputDevice.getDeviceFor(nowI);
        } catch (XInputNotLoadedException e) {
            LOGGER.error("XInputDevice.getDeviceFor(nowI) returns null:{}", nowI, e);
        }
        assertNotNull(device);

        int nxt = 0;

        // Whenever the device is polled, listener events will be fired as long as
        // there are changes

        int loopTime = 100000;
        while (--loopTime >= 0) {
            device.setVibration(65535, 65535);
            device.setVibration(0, 0);
            device.poll();

            nxt++;
            if (nxt == 100000) {
                nxt = 0;
            } else {
                continue;
            }
            // Retrieve the components
            XInputComponents components = device.getComponents();
            XInputButtons buttons = components.getButtons();

            XInputAxes axes = components.getAxes();

            LOGGER.debug("print start");
            LOGGER.debug("" + buttons.a);
            LOGGER.debug("" + buttons.b);
            LOGGER.debug("" + buttons.x);
            LOGGER.debug("" + buttons.y);
            LOGGER.debug("" + buttons.back);
            LOGGER.debug("" + buttons.start);
            LOGGER.debug("" + buttons.lShoulder);
            LOGGER.debug("" + buttons.rShoulder);
            LOGGER.debug("" + buttons.lThumb);
            LOGGER.debug("" + buttons.rThumb);
            LOGGER.debug("" + buttons.up);
            LOGGER.debug("" + buttons.down);
            LOGGER.debug("" + buttons.left);
            LOGGER.debug("" + buttons.right);
            LOGGER.debug("" + buttons.guide);
            LOGGER.debug("" + buttons.unknown);
            LOGGER.debug("");

            LOGGER.debug("" + axes.lxRaw);
            LOGGER.debug("" + axes.lyRaw);
            LOGGER.debug("" + axes.rxRaw);
            LOGGER.debug("" + axes.ryRaw);
            LOGGER.debug("" + axes.ltRaw);
            LOGGER.debug("" + axes.rtRaw);

            LOGGER.debug("");

            LOGGER.debug("" + axes.lx);
            LOGGER.debug("" + axes.ly);
            LOGGER.debug("" + axes.rx);
            LOGGER.debug("" + axes.ry);
            LOGGER.debug("" + axes.lt);
            LOGGER.debug("" + axes.rt);
            LOGGER.debug("" + axes.dpad);
        }
    }
}
