package com.xenoamess.cyan_potion.base.io.input.gamepad;

import com.studiohartman.jamepad.ControllerManager;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

@EnabledOnOs(OS.WINDOWS)
class JamepadGamepadDeviceTest {
    @Test
    void forwardsClampedVibrationStrengthsAndPreservesTheRequestedDuration() {
        List<Vibration> requests = new ArrayList<>();
        var backend = new ControllerManager(4) {
            @Override
            public boolean doVibration(int slot, float left, float right, int duration) {
                requests.add(new Vibration(slot, left, right, duration));
                return true;
            }
        };
        var device = new JamepadGamepadDevice(backend, 3);

        device.setVibration(-4096, 81920, 125);
        device.setVibration(Integer.MAX_VALUE, Integer.MIN_VALUE);
        device.setVibration(32768, 16384, 30);

        assertEquals(List.of(
                new Vibration(3, 0f, 1f, 125),
                new Vibration(3, 1f, 0f, Integer.MAX_VALUE),
                new Vibration(3, 32768f / 65535f, 16384f / 65535f, 30)
        ), requests);
    }

    private record Vibration(int slot, float left, float right, int duration) {
    }
}
