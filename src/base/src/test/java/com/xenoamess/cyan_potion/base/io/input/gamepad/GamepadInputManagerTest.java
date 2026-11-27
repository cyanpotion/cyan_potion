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

import com.github.strikerx3.jxinput.XInputDevice;
import com.github.strikerx3.jxinput.exceptions.XInputNotLoadedException;
import com.xenoamess.cyan_potion.base.GameManager;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * @author XenoAmess
 */
public class GamepadInputManagerTest {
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
    @EnabledOnOs(OS.WINDOWS)
    void pollsEachXInputSlot() throws XInputNotLoadedException {
        var slots = XInputDevice.getAllDevices();
        assertEquals(4, slots.length);
        assertThrows(IllegalArgumentException.class, () -> XInputDevice.getDeviceFor(-1));
        assertThrows(IllegalArgumentException.class, () -> XInputDevice.getDeviceFor(slots.length));

        for (int index = 0; index < slots.length; index++) {
            var device = XInputDevice.getDeviceFor(index);
            assertSame(slots[index], device);
            assertEquals(index, device.getPlayerNum());
            boolean connected = device.poll();
            assertEquals(connected, device.isConnected());
            var components = device.getComponents();
            assertNotNull(components.getButtons());
            assertNotNull(components.getAxes());
        }
    }

    @Test
    void clampsVibrationPowerAtTheUnsignedSixteenBitBoundaries() {
        assertEquals(0, AbstractGamepadDevice.fixVibrationPower(-1));
        assertEquals(0, AbstractGamepadDevice.fixVibrationPower(0));
        assertEquals(32768, AbstractGamepadDevice.fixVibrationPower(32768));
        assertEquals(65535, AbstractGamepadDevice.fixVibrationPower(65535));
        assertEquals(65535, AbstractGamepadDevice.fixVibrationPower(65536));
    }
}
