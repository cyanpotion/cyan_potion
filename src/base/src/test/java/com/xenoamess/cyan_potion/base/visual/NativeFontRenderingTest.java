package com.xenoamess.cyan_potion.base.visual;

import com.xenoamess.cyan_potion.base.GameManager;
import com.xenoamess.cyan_potion.base.GameWindow;
import com.xenoamess.cyan_potion.base.setting_file.GameSettings;
import com.xenoamess.multi_language.MultiLanguageStructure;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.lwjgl.system.MemoryUtil;

import java.nio.ByteBuffer;
import java.nio.file.Path;

import static com.xenoamess.multi_language.MultiLanguageStructure.ENGLISH;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.lwjgl.opengl.GL11.GL_BACK;
import static org.lwjgl.opengl.GL11.GL_COLOR_BUFFER_BIT;
import static org.lwjgl.opengl.GL11.GL_NO_ERROR;
import static org.lwjgl.opengl.GL11.GL_RGBA;
import static org.lwjgl.opengl.GL11.GL_UNSIGNED_BYTE;
import static org.lwjgl.opengl.GL11.glClear;
import static org.lwjgl.opengl.GL11.glClearColor;
import static org.lwjgl.opengl.GL11.glGetError;
import static org.lwjgl.opengl.GL11.glIsTexture;
import static org.lwjgl.opengl.GL11.glReadBuffer;
import static org.lwjgl.opengl.GL11.glReadPixels;

@EnabledIfEnvironmentVariable(named = "CYAN_POTION_NATIVE_TESTS", matches = "true")
class NativeFontRenderingTest {
    @Test
    void drawsBakedMixedAtlasTextAgainAndReloadsItsTextures() {
        GameManager manager = new GameManager() {
            private final GameWindow window = new GameWindow(this);

            @Override
            public GameWindow getGameWindow() {
                return window;
            }
        };
        GameWindow window = manager.getGameWindow();
        configureWindow(manager, window);
        Font.PUT_FONT_LOADER_TTF_FILE.apply(manager);

        try {
            window.init();
            window.showWindow();
            try (Font font = DrawTextStructTest.fixtureFont(manager)) {
                assertTrue(font.load());
                font.init(window);

                int latinPage = 'H' / Font.EACH_CHAR_NUM;
                int cjkPage = '\u4E2D' / Font.EACH_CHAR_NUM;
                assertNotEquals(latinPage, cjkPage);
                int latinTexture = font.getFontTextures().getPrimitive(latinPage);
                int cjkTexture = font.getFontTextures().getPrimitive(cjkPage);
                assertTrue(glIsTexture(latinTexture));
                assertTrue(glIsTexture(cjkTexture));

                DrawTextStruct layout = new DrawTextStruct();
                layout.setFont(font);
                layout.setText("H\u4E2DH");
                layout.setColor(Colors.WHITE);
                layout.setLeftTopPosXY(32, 50);
                layout.setScaleXY(1, 1);
                layout.setCharacterSpace(-24);
                layout.bake();

                GlyphCoverage first = drawAndRead(window, layout);
                assertTrue(first.left() > 0 && first.middle() > 0 && first.right() > 0, first.toString());
                assertEquals(0, first.outside());
                assertEquals(first, drawAndRead(window, layout));

                font.close();
                assertTrue(font.getFontTextures().isEmpty());
                assertFalse(glIsTexture(latinTexture));
                assertFalse(glIsTexture(cjkTexture));

                assertTrue(font.load());
                assertTrue(font.getFontTextures().isEmpty());
                assertEquals(first, drawAndRead(window, layout));
                assertTrue(glIsTexture(font.getFontTextures().getPrimitive(latinPage)));
                assertTrue(glIsTexture(font.getFontTextures().getPrimitive(cjkPage)));
            }
        } finally {
            window.close();
        }
    }

    private static void configureWindow(GameManager manager, GameWindow window) {
        Path assets = DrawTextStructTest.assetsPath();
        GameSettings settings = new GameSettings(null);
        settings.setTitleTextID("font-test");
        settings.setIconFilePath(assets.resolve("www/icon/icon.png").toUri().toString());
        settings.setShaderFolderPath(assets.resolve("shaders").toUri().toString());
        manager.getDataCenter().setGameSettings(settings);
        MultiLanguageStructure text = new MultiLanguageStructure();
        text.putText(ENGLISH, "font-test", "Cyan Potion font test");
        text.setCurrentLanguage(ENGLISH);
        manager.getDataCenter().setTextStructure(text);
        window.setLogicWindowSize(320, 180);
        window.setRealWindowSize(320, 180);
    }

    private static GlyphCoverage drawAndRead(GameWindow window, DrawTextStruct layout) {
        glClearColor(0, 0, 0, 1);
        glClear(GL_COLOR_BUFFER_BIT);
        layout.draw();

        Font font = layout.getFont();
        float spacing = layout.getCharacterSpace();
        float startX = layout.getLeftTopPosX();
        float startY = layout.getLeftTopPosY();
        float firstSplit = startX + font.measureText("H", spacing).width() - spacing / 2;
        float secondSplit = startX + font.measureText("H\u4E2D", spacing).width() - spacing / 2;
        float endX = startX + layout.getWidth();
        float endY = startY + layout.getHeight();
        int width = window.getFramebufferWidth();
        int height = window.getFramebufferHeight();
        assertTrue(width > 0 && height > 0);
        float scaleX = (float) window.getRealWindowWidth() / width;
        float scaleY = (float) window.getRealWindowHeight() / height;

        ByteBuffer rgba = MemoryUtil.memAlloc(width * height * 4);
        int left = 0;
        int middle = 0;
        int right = 0;
        int outside = 0;
        try {
            glReadBuffer(GL_BACK);
            glReadPixels(0, 0, width, height, GL_RGBA, GL_UNSIGNED_BYTE, rgba);
            assertEquals(GL_NO_ERROR, glGetError());
            for (int row = 0; row < height; row++) {
                float y = (height - row - 0.5f) * scaleY;
                for (int column = 0; column < width; column++) {
                    if (Byte.toUnsignedInt(rgba.get((row * width + column) * 4)) < 32) {
                        continue;
                    }
                    float x = (column + 0.5f) * scaleX;
                    if (x < startX - 2 || x > endX + 2 || y < startY - 12 || y > endY + 12) {
                        outside++;
                    } else if (x < firstSplit) {
                        left++;
                    } else if (x < secondSplit) {
                        middle++;
                    } else {
                        right++;
                    }
                }
            }
        } finally {
            MemoryUtil.memFree(rgba);
        }
        return new GlyphCoverage(left, middle, right, outside);
    }

    private record GlyphCoverage(int left, int middle, int right, int outside) {
    }
}
