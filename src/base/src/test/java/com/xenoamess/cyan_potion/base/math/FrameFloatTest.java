package com.xenoamess.cyan_potion.base.math;

import com.xenoamess.cyan_potion.base.GameManager;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class FrameFloatTest {
    @Test
    void scalesTheDoublePrecisionDurationOfA60HzUpdate() {
        try (var manager = new GameManager()) {
            manager.setTimeToLastUpdate(1.0 / 60.0);
            assertEquals(1.6666666f, new FrameFloat(manager, 100f).getValue());
        }
    }

    @Test
    void scalesADurationTooSmallToRepresentAsAFloat() {
        try (var manager = new GameManager()) {
            manager.setTimeToLastUpdate(0x1.0p-150);
            assertEquals(0x1.0p-50f, new FrameFloat(manager, 0x1.0p100f).getValue());
        }
    }
}
