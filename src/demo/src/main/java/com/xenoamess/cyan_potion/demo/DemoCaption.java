package com.xenoamess.cyan_potion.demo;

import com.xenoamess.cyan_potion.base.GameWindow;
import com.xenoamess.cyan_potion.base.visual.DrawTextStruct;
import com.xenoamess.cyan_potion.base.visual.Font;
import com.xenoamess.cyan_potion.i18n.LocalizedText;
import org.joml.Vector4fc;

/** Retains the layout of a caption anchored at a logical window position. */
public final class DemoCaption {
    private final float x;
    private final float y;
    private final float height;
    private final DrawTextStruct layout = new DrawTextStruct();
    private LocalizedText binding;

    public DemoCaption(float x, float y, float height, Vector4fc color, String text) {
        this.x = x;
        this.y = y;
        this.height = height;
        layout.setColor(color);
        layout.setText(text);
    }

    public void setText(String text) {
        binding = null;
        layout.setText(text);
    }

    public void setTextKey(String key, Object... arguments) {
        binding = new LocalizedText(key, arguments);
    }

    public void draw(GameWindow window, Font font) {
        prepare(window, font).draw();
    }

    DrawTextStruct prepare(GameWindow window, Font font) {
        if (binding != null) {
            String text = binding.resolve(window.getGameManager().getI18n());
            if (!text.equals(layout.getText())) layout.setText(text);
        }
        float realHeight = height / (float) window.getLogicWindowHeight() * window.getRealWindowHeight();
        if (Float.compare(layout.getHeight(), realHeight) != 0) {
            layout.setHeight(realHeight);
        }
        layout.setFont(font);
        // The current left-top coordinates are this caption's only anchor.
        layout.setCenterPosXY(Float.NaN, Float.NaN);
        layout.setLeftTopPosXY(x / (float) window.getLogicWindowWidth() * window.getRealWindowWidth(),
                y / (float) window.getLogicWindowHeight() * window.getRealWindowHeight());
        return layout;
    }
}
