package com.xenoamess.cyan_potion.base;

import com.xenoamess.cyan_potion.base.WindowViewport.Scissor;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class WindowViewportTest {
    @Test
    void scalesBothAxesAndConvertsToTheFramebufferOrigin() {
        var viewport = new WindowViewport(160, 100, 200, 125, 240, 200);
        assertEquals(new Scissor(30, 60, 120, 120), viewport.scissor(20, 10, 80, 60));
    }

    @Test
    void includesPixelsBasedOnTheirCentersAndClampsToTheFramebuffer() {
        var viewport = new WindowViewport(160, 100, 200, 125, 240, 200);
        assertEquals(new Scissor(0, 123, 57, 67), viewport.scissor(-5.2, 5.2, 43.1, 33.1));
        assertEquals(new Scissor(1, 2, 2, 2), new WindowViewport(5, 5, 5, 5, 5, 5).scissor(1.5, 1.5, 2, 2));
        assertEquals(new Scissor(240, 0, 0, 0), viewport.scissor(200, 130, 30, 20));
    }

    @Test
    void respectsSmallerAndDisjointCallerClips() {
        Scissor map = new Scissor(20, 30, 100, 80);
        assertEquals(new Scissor(80, 30, 40, 45), map.intersect(new Scissor(80, 10, 90, 65)));
        assertEquals(new Scissor(150, 30, 0, 45), map.intersect(new Scissor(150, 10, 90, 65)));
        assertEquals(new Scissor(80, 30, 40, 80), map.intersect(new Scissor(80, 10, Integer.MAX_VALUE, Integer.MAX_VALUE)));
    }

    @Test
    void clientInputUsesClientSizeAcrossIndependentFramebufferScales() {
        for (int scale : new int[]{100, 125, 150, 200}) {
            int physicalWidth = 320 * scale / 100;
            int physicalHeight = 200 * scale / 100;
            var viewport = new WindowViewport(640, 400, 320, 200, physicalWidth, physicalHeight);
            assertEquals(160f, viewport.logicalX(80));
            assertEquals(100f, viewport.logicalY(50));
            assertEquals(-1f, viewport.logicalX(-0.5));
            assertEquals(401f, viewport.logicalY(200.5));
            assertEquals(new Scissor(0, 0, physicalWidth, physicalHeight), viewport.scissor(0, 0, 640, 400));
        }
    }

    @Test
    void unavailableFramebufferExposesNoClip() {
        assertEquals(new Scissor(0, 0, 0, 0), new WindowViewport(160, 100, 200, 125, 0, 0).scissor(0, 0, 30, 20));
    }
}
