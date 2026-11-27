package com.xenoamess.cyan_potion.base.visual;

import com.xenoamess.cyan_potion.base.GameManager;
import com.xenoamess.cyan_potion.base.GameWindow;
import com.xenoamess.cyan_potion.base.game_window_components.AbstractScene;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

class AnimationTest {
    @Test
    void changesFrameAtThePlaybackIntervalWithoutEarlyDurationRounding() {
        try (var manager = new GameManager()) {
            var animation = new Animation(50);
            var first = new Picture();
            var second = new Picture();
            animation.getFrames().add(first);
            animation.getFrames().add(second);

            manager.setTimeToLastUpdate(19_999_999 / 1_000_000_000.0);
            assertSame(first, animation.getCurrentPicture(manager));
            assertEquals(Math.nextDown(1f), animation.getTexturePointer());

            animation.setTexturePointer(0f);
            manager.setTimeToLastUpdate(20_000_000 / 1_000_000_000.0);
            assertSame(second, animation.getCurrentPicture(manager));
        }
    }

    @Test
    void emptyAnimationSkipsDrawingAndRejectsQueriesUntilAFrameIsAdded() {
        GameManager manager = new GameManager();
        GameWindow window = new GameWindow(manager);
        AbstractScene scene = new AbstractScene(window) { };
        Animation animation = new Animation(4);

        assertDoesNotThrow(() -> animation.draw(window));
        assertDoesNotThrow(() -> animation.draw(scene));
        assertThrows(IllegalStateException.class, () -> animation.getCurrentPicture(manager));
        assertThrows(IllegalStateException.class, animation::getIndex);
        assertThrows(IllegalStateException.class, () -> animation.getFrame(0));
        assertNull(animation.getFpsFrameFloat());
        assertEquals(0f, animation.getTexturePointer());

        Picture first = new Picture();
        animation.getFrames().add(first);

        assertSame(first, animation.getFrame(0));
        assertSame(first, animation.getCurrentPicture(manager));
        assertEquals(0, animation.getIndex());
    }

    @Test
    void wrapsPlaybackAtTheFrameBoundaryInBothDirections() {
        GameManager manager = new GameManager();
        manager.setTimeToLastUpdate(0.125);
        Animation animation = new Animation(4);
        Picture first = new Picture();
        Picture middle = new Picture();
        Picture last = new Picture();
        animation.getFrames().add(first);
        animation.getFrames().add(middle);
        animation.getFrames().add(last);

        animation.setTexturePointer(2.5f);
        assertSame(first, animation.getCurrentPicture(manager));
        assertEquals(0f, animation.getTexturePointer());

        animation.setFps(-4);
        assertSame(last, animation.getCurrentPicture(manager));
        assertEquals(2.5f, animation.getTexturePointer());

        animation.setTexturePointer(-0.5f);
        assertEquals(2, animation.getIndex());
        assertEquals(-0.5f, animation.getTexturePointer());
        animation.setTexturePointer(-Float.MIN_VALUE);
        assertEquals(2, animation.getIndex());

        animation.setTexturePointer(7f);
        assertEquals(1, animation.getIndex());
        animation.setTexturePointer(Float.POSITIVE_INFINITY);
        assertThrows(IllegalStateException.class, animation::getIndex);
    }
}
