package com.xenoamess.cyan_potion.rpg_module.world;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class RpgCameraTest {
    @Test
    void centersAxesCoveredByTheViewport() {
        assertEquals(64, World.clampCameraAxis(-150, 5, 1280, 2));
        assertEquals(32, World.clampCameraAxis(120, 3, 1024, 2));
        assertEquals(64, World.clampCameraAxis(120, 5, 320, 2));
    }

    @Test
    void preservesTrackingAndEdgeConstraintsForLargerMaps() {
        assertEquals(64, World.clampCameraAxis(-150, 10, 320, 2));
        assertEquals(100, World.clampCameraAxis(100, 10, 320, 2));
        assertEquals(224, World.clampCameraAxis(300, 10, 320, 2));
    }
}
