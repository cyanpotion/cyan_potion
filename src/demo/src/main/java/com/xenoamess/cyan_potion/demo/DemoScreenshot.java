package com.xenoamess.cyan_potion.demo;

import com.xenoamess.cyan_potion.base.render.FramebufferCapture;

import java.awt.image.BufferedImage;
import java.io.IOException;

/** Encodes a detached demo framebuffer without an ImageIO disk cache. */
public final class DemoScreenshot {
    private DemoScreenshot() {
    }

    public static byte[] encodePng(BufferedImage image) throws IOException {
        return FramebufferCapture.encodePng(image);
    }
}
