package com.xenoamess.cyan_potion.base.render;

import org.apache.commons.lang3.SystemUtils;

/** Startup defaults for applications that draw with Java2D into buffered images. */
public final class OffscreenJava2D {
    private static final String DIRECT3D_PROPERTY = "sun.java2d.d3d";

    private OffscreenJava2D() {
    }

    /**
     * Call from the application entry point before AWT initializes. On Windows, use the
     * software Java2D pipeline by default so buffered-image font metrics can start without
     * initializing the Direct3D display pipeline. Explicit JVM and environment choices override the default.
     */
    public static void configureWindowsPipeline() {
        if (SystemUtils.IS_OS_WINDOWS && System.getProperty(DIRECT3D_PROPERTY) == null
                && System.getenv("J2D_D3D") == null) {
            System.setProperty(DIRECT3D_PROPERTY, "false");
        }
    }
}
