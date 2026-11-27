package com.xenoamess.cyan_potion.base.visual;

import com.xenoamess.cyan_potion.base.GameManager;
import com.xenoamess.cyan_potion.base.GameWindow;
import com.xenoamess.cyan_potion.base.memory.ResourceInfo;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

class TextPictureTest {
    @Test
    void usesTheHorizontalWindowScaleForTextWidthAndSpacing() {
        GameManager manager = new GameManager();
        GameWindow window = new GameWindow(manager);
        window.setLogicWindowSize(1000, 1000);
        window.setRealWindowSize(500, 250);
        RecordingFont font = new RecordingFont(manager);
        TextPicture picture = new TextPicture();
        picture.setFont(font);
        picture.setText("Layout");
        picture.setLeftTopPosX(100);
        picture.setLeftTopPosY(80);
        picture.setWidth(100);
        picture.setHeight(40);

        picture.draw(window);

        assertNotNull(font.layout);
        assertEquals(50, font.layout.getWidth());
        assertEquals(10, font.layout.getHeight());
        assertEquals(50, font.layout.getLeftTopPosX());
        assertEquals(20, font.layout.getLeftTopPosY());
        assertEquals(0, font.layout.getCharacterSpace());

        picture.setCharacterSpace(8);
        picture.draw(window);

        assertEquals(4, font.layout.getCharacterSpace());
    }

    private static final class RecordingFont extends Font {
        private DrawTextStruct layout;

        RecordingFont(GameManager manager) {
            super(manager.getResourceManager(), ResourceInfo.of(Font.class, Font.STRING_TTF_FILE, "layout-test.ttc"));
        }

        @Override
        public TextMetrics measureText(String text, float characterSpace) {
            return new TextMetrics(40, 20);
        }

        @Override
        void paintTextLeftTop(DrawTextStruct prepared) {
            layout = prepared;
        }
    }
}
