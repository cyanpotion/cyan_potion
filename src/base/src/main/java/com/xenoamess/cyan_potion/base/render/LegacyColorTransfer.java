package com.xenoamess.cyan_potion.base.render;

import org.lwjgl.opengl.GLCapabilities;

import static org.lwjgl.opengl.GL11.GL_ALPHA_BIAS;
import static org.lwjgl.opengl.GL11.GL_ALPHA_SCALE;
import static org.lwjgl.opengl.GL11.GL_BLUE_BIAS;
import static org.lwjgl.opengl.GL11.GL_BLUE_SCALE;
import static org.lwjgl.opengl.GL11.GL_FALSE;
import static org.lwjgl.opengl.GL11.GL_GREEN_BIAS;
import static org.lwjgl.opengl.GL11.GL_GREEN_SCALE;
import static org.lwjgl.opengl.GL11.GL_MAP_COLOR;
import static org.lwjgl.opengl.GL11.GL_RED_BIAS;
import static org.lwjgl.opengl.GL11.GL_RED_SCALE;
import static org.lwjgl.opengl.GL11.GL_TRUE;
import static org.lwjgl.opengl.GL11.glGetBoolean;
import static org.lwjgl.opengl.GL11.glGetFloat;
import static org.lwjgl.opengl.GL11.glPixelTransferf;
import static org.lwjgl.opengl.GL11.glPixelTransferi;

/** Preserves compatibility-context color scales, biases and mapping for raw pixel transfers. */
record LegacyColorTransfer(float[] values, boolean mapColor) implements AutoCloseable {
    private static final int[] PARAMETERS = {
            GL_RED_SCALE, GL_GREEN_SCALE, GL_BLUE_SCALE, GL_ALPHA_SCALE,
            GL_RED_BIAS, GL_GREEN_BIAS, GL_BLUE_BIAS, GL_ALPHA_BIAS
    };
    private static final float[] IDENTITY = {1, 1, 1, 1, 0, 0, 0, 0};

    static boolean isSupported(GLCapabilities capabilities) {
        return capabilities.glPixelTransferf != 0 && capabilities.glPixelTransferi != 0;
    }

    static LegacyColorTransfer capture(GLCapabilities capabilities) {
        if (!isSupported(capabilities)) {
            return null;
        }
        float[] values = null;
        for (int i = 0; i < PARAMETERS.length; i++) {
            float value = glGetFloat(PARAMETERS[i]);
            if (value != IDENTITY[i]) {
                if (values == null) values = IDENTITY.clone();
                values[i] = value;
            }
        }
        boolean mapColor = glGetBoolean(GL_MAP_COLOR);
        return values == null && !mapColor ? null : new LegacyColorTransfer(values, mapColor);
    }

    void useIdentity() {
        applyScalesAndBiases(IDENTITY);
        if (mapColor) glPixelTransferi(GL_MAP_COLOR, GL_FALSE);
    }

    @Override
    public void close() {
        applyScalesAndBiases(values);
        if (mapColor) glPixelTransferi(GL_MAP_COLOR, GL_TRUE);
    }

    private void applyScalesAndBiases(float[] desired) {
        if (values == null) return;
        for (int i = 0; i < PARAMETERS.length; i++) {
            if (values[i] != IDENTITY[i]) glPixelTransferf(PARAMETERS[i], desired[i]);
        }
    }
}
