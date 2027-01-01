package com.xenoamess.cyan_potion.demo;

import com.xenoamess.cyan_potion.base.GameManager;
import com.xenoamess.cyan_potion.base.GameWindow;
import com.xenoamess.cyan_potion.base.memory.ResourceInfo;
import com.xenoamess.cyan_potion.base.visual.Colors;
import com.xenoamess.cyan_potion.base.visual.Font;
import com.xenoamess.cyan_potion.i18n.Catalog;
import com.xenoamess.cyan_potion.i18n.I18n;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;

class DemoCaptionTest {
    @Test
    void changingLanguageReusesTheLayoutAndReplacesItsText() {
        try (var manager = new GameManager(); var font = new MeasuringFont(manager, 8)) {
            var window = new GameWindow(manager);
            var texts = new I18n(new Catalog.Builder()
                    .put("en", "step", "Tick {n}", "fixture")
                    .put("zh-CN", "step", "第 {n} 步", "fixture").build());
            manager.getDataCenter().setI18n(texts);
            var caption = new DemoCaption(0, 0, 20, Colors.WHITE, "");
            caption.setTextKey("step", "n", 2);
            var layout = caption.prepare(window, font);
            assertEquals("Tick 2", layout.getText());
            texts.setLanguage("zh-CN");
            assertSame(layout, caption.prepare(window, font));
            assertEquals("第 2 步", layout.getText());
            caption.setText("literal");
            assertEquals("literal", caption.prepare(window, font).getText());
        }
    }

    @Test
    void doesNotReuseThePreviousCenterWhenTheCurrentViewportHasNoValidAnchor() {
        try (var manager = new GameManager(); var font = new MeasuringFont(manager, 8)) {
            var window = new GameWindow(manager);
            window.setLogicWindowSize(800, 600);
            window.setRealWindowSize(800, 600);
            var caption = new DemoCaption(32, 26, 20, Colors.WHITE, "Tick 0");
            var layout = caption.prepare(window, font);
            layout.bake();
            assertEquals(32, layout.getLeftTopPosX(), 0.001f);

            window.setLogicWindowSize(0, 600);
            caption.prepare(window, font).bake();
            assertFalse(Float.isFinite(layout.getLeftTopPosX()));
            assertFalse(Float.isFinite(layout.getCenterPosX()));

            window.setLogicWindowSize(800, 600);
            window.setRealWindowSize(1000, 600);
            assertSame(layout, caption.prepare(window, font));
            layout.bake();
            assertEquals(40, layout.getLeftTopPosX(), 0.001f);
            assertEquals(26, layout.getLeftTopPosY(), 0.001f);
            assertEquals(1, font.measurements);

            window.setLogicWindowSize(800, 0);
            caption.prepare(window, font).bake();
            assertFalse(Float.isFinite(layout.getLeftTopPosY()));
            assertFalse(Float.isFinite(layout.getCenterPosY()));
        }
    }

    @Test
    void keepsOneLayoutAndMeasuresWhenItsInputsChange() {
        try (var manager = new GameManager(); var font = new MeasuringFont(manager, 8);
             var replacement = new MeasuringFont(manager, 10)) {
            var window = new GameWindow(manager);
            window.setLogicWindowSize(800, 600);
            window.setRealWindowSize(800, 600);
            var caption = new DemoCaption(32, 26, 20, Colors.WHITE, "Tick 0");

            var layout = caption.prepare(window, font);
            layout.bake();
            assertEquals(96, layout.getWidth(), 0.001f);
            assertSame(layout, caption.prepare(window, font));
            layout.bake();
            assertEquals(1, font.measurements);

            window.setRealWindowSize(400, 900);
            caption.prepare(window, font).bake();
            assertEquals(16, layout.getLeftTopPosX(), 0.001f);
            assertEquals(39, layout.getLeftTopPosY(), 0.001f);
            assertEquals(30, layout.getHeight(), 0.001f);
            assertEquals(144, layout.getWidth(), 0.001f);
            assertEquals(2, font.measurements);

            window.setRealWindowSize(800, 900);
            caption.prepare(window, font).bake();
            assertEquals(32, layout.getLeftTopPosX(), 0.001f);
            assertEquals(2, font.measurements);

            caption.setText("Tick 120");
            caption.prepare(window, font).bake();
            assertEquals("Tick 120", layout.getText());
            assertEquals(192, layout.getWidth(), 0.001f);
            assertEquals(3, font.measurements);

            caption.prepare(window, replacement).bake();
            assertEquals(240, layout.getWidth(), 0.001f);
            assertEquals(1, replacement.measurements);
        }
    }

    private static final class MeasuringFont extends Font {
        private final float characterWidth;
        private int measurements;

        MeasuringFont(GameManager manager, float characterWidth) {
            super(manager.getResourceManager(), ResourceInfo.of(Font.class, Font.STRING_TTF_FILE, "caption-test-font"));
            this.characterWidth = characterWidth;
        }

        @Override
        public TextMetrics measureText(String text, float characterSpace) {
            measurements++;
            return new TextMetrics(text.length() * characterWidth, 10);
        }
    }
}
