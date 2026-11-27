package com.xenoamess.cyan_potion.base.visual;

import com.xenoamess.cyan_potion.base.GameManager;
import com.xenoamess.cyan_potion.base.GameWindow;
import com.xenoamess.cyan_potion.base.game_window_components.AbstractScene;
import com.xenoamess.cyan_potion.base.memory.ResourceInfo;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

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

    @Test
    void remeasuresAnUnconfiguredPictureWhenTheCurrentFontChanges() {
        GameManager manager = new GameManager();
        GameWindow window = new GameWindow(manager);
        window.setLogicWindowSize(200, 100);
        window.setRealWindowSize(200, 100);
        RecordingFont original = new RecordingFont(manager);
        RecordingFont replacement = new RecordingFont(manager, 60);
        Font previous = Font.getCurrentFont();
        try {
            Font.setCurrentFont(original);
            TextPicture picture = pictureWithNaturalWidth();
            int configuredHash = picture.hashCode();
            picture.draw(window);
            assertSame(original, picture.getFont());
            assertNotNull(original.layout);
            assertEquals(40, original.layout.getWidth());

            Font.setCurrentFont(replacement);
            picture.draw(window);
            assertNotNull(replacement.layout);
            assertSame(replacement, picture.getFont());
            assertEquals(60, replacement.layout.getWidth());
            assertEquals(configuredHash, picture.hashCode());
        } finally {
            Font.setCurrentFont(previous);
        }
    }

    @Test
    void keepsAnExplicitFontUntilTheOverrideIsCleared() {
        GameManager manager = new GameManager();
        GameWindow window = new GameWindow(manager);
        window.setLogicWindowSize(200, 100);
        window.setRealWindowSize(200, 100);
        AbstractScene scene = new AbstractScene(window) { };
        scene.setScale(2);
        RecordingFont configured = new RecordingFont(manager);
        RecordingFont current = new RecordingFont(manager, 60);
        Font previous = Font.getCurrentFont();
        try {
            TextPicture picture = pictureWithNaturalWidth();
            picture.setFont(configured);
            Font.setCurrentFont(current);

            picture.draw(scene);
            assertSame(configured, picture.getFont());
            assertNotNull(configured.layout);
            assertEquals(80, configured.layout.getWidth());

            picture.setFont(null);
            picture.draw(scene);
            assertNotNull(current.layout);
            assertEquals(120, current.layout.getWidth());
        } finally {
            Font.setCurrentFont(previous);
        }
    }

    @Test
    void centeredPictureMovesThroughSceneAndWindowCoordinates() {
        try (var manager = new GameManager()) {
            var window = new GameWindow(manager);
            window.setLogicWindowSize(200, 100);
            window.setRealWindowSize(100, 75);
            var scene = new AbstractScene(window) { };
            scene.setScale(2);
            var font = new RecordingFont(manager);
            var picture = new TextPicture();
            picture.setFont(font);
            picture.setText("Layout");
            picture.setHeight(20);
            picture.setCenterPos(10, -5);
            picture.draw(scene);
            assertNotNull(font.layout);
            assertEquals(60f, font.layout.getCenterPosX(), 1e-5f);
            assertEquals(30f, font.layout.getCenterPosY(), 1e-5f);

            picture.moveX(12);
            picture.draw(scene);
            var horizontal = font.layout;
            picture.move(-2, -3);
            picture.draw(scene);

            assertAll(
                    () -> assertEquals(72f, horizontal.getCenterPosX(), 1e-5f),
                    () -> assertEquals(30f, horizontal.getCenterPosY(), 1e-5f),
                    () -> assertEquals(70f, font.layout.getCenterPosX(), 1e-5f),
                    () -> assertEquals(25.5f, font.layout.getCenterPosY(), 1e-5f),
                    () -> assertTrue(Float.isNaN(picture.getLeftTopPosX())),
                    () -> assertTrue(Float.isNaN(picture.getLeftTopPosY()))
            );
        }
    }

    @Test
    void movingLeftTopAndExplicitCenterPreservesBothConfiguredAnchors() {
        try (var manager = new GameManager()) {
            var window = new GameWindow(manager);
            window.setLogicWindowSize(200, 100);
            window.setRealWindowSize(200, 100);
            var font = new RecordingFont(manager);
            var picture = pictureWithNaturalWidth();
            picture.setFont(font);

            picture.move(2, -5);
            picture.draw(window);
            assertNotNull(font.layout);
            assertEquals(12f, font.layout.getLeftTopPosX());
            assertEquals(10f, font.layout.getLeftTopPosY());
            assertTrue(Float.isNaN(picture.getCenterPosX()));
            assertTrue(Float.isNaN(picture.getCenterPosY()));

            picture.setCenterPos(32, 20);
            picture.moveY(5);
            assertEquals(12f, picture.getLeftTopPosX());
            assertEquals(15f, picture.getLeftTopPosY());
            assertEquals(32f, picture.getCenterPosX());
            assertEquals(25f, picture.getCenterPosY());
        }
    }

    private static TextPicture pictureWithNaturalWidth() {
        TextPicture picture = new TextPicture();
        picture.setText("Layout");
        picture.setLeftTopPosX(10);
        picture.setLeftTopPosY(15);
        picture.setHeight(20);
        return picture;
    }

    private static final class RecordingFont extends Font {
        private final float width;
        private DrawTextStruct layout;

        RecordingFont(GameManager manager) {
            this(manager, 40);
        }

        RecordingFont(GameManager manager, float width) {
            super(manager.getResourceManager(), ResourceInfo.of(Font.class, Font.STRING_TTF_FILE, "layout-test.ttc"));
            this.width = width;
        }

        @Override
        public float getMaxCharHeight() {
            return 20;
        }

        @Override
        public TextMetrics measureText(String text, float characterSpace) {
            return new TextMetrics(width, 20);
        }

        @Override
        void paintTextLeftTop(DrawTextStruct prepared) {
            layout = prepared;
        }
    }
}
