package com.xenoamess.cyan_potion.base.game_window_components.controllable_game_window_components;

import com.xenoamess.cyan_potion.base.GameManager;
import com.xenoamess.cyan_potion.base.GameWindow;
import com.xenoamess.cyan_potion.base.memory.ResourceInfo;
import com.xenoamess.cyan_potion.base.render.Texture;
import org.joml.Vector4f;
import org.joml.Vector4fc;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RadioButtonAppearanceTest {
    @Test
    void singleTextureKeepsTheSameBrightnessAcrossFrames() {
        try (var manager = new GameManager()) {
            var texture = texture(manager, "single");
            var button = new RadioButton(new GameWindow(manager), new RadioButtonGroup(), texture);
            var picture = button.getButtonPicture();
            var colors = new ArrayList<Vector4fc>();

            for (int frame = 0; frame < 3; frame++) {
                assertTrue(button.update());
                assertSame(texture, picture.getCurrentBindable());
                colors.add(picture.getColorScale());
            }

            assertTrue(button.select());
            assertTrue(button.update());
            colors.add(picture.getColorScale());

            assertTrue(button.deselect());
            for (int frame = 0; frame < 2; frame++) {
                assertTrue(button.update());
                colors.add(picture.getColorScale());
            }

            var dimmed = new Vector4f(0.5F, 0.5F, 0.5F, 1F);
            var full = new Vector4f(1F, 1F, 1F, 1F);
            assertEquals(List.of(dimmed, dimmed, dimmed, full, dimmed, dimmed), colors);
        }
    }

    @Test
    void distinctTexturesSwitchWithoutOverwritingThePictureTint() {
        try (var manager = new GameManager()) {
            var selected = texture(manager, "selected");
            var deselected = texture(manager, "deselected");
            var button = new RadioButton(new GameWindow(manager), new RadioButtonGroup(), selected, deselected);
            var picture = button.getButtonPicture();
            var tint = new Vector4f(0.8F, 0.6F, 0.4F, 0.75F);
            picture.setColorScale(tint);

            assertTrue(button.update());
            assertSame(deselected, picture.getCurrentBindable());
            assertEquals(tint, picture.getColorScale());

            assertTrue(button.select());
            assertTrue(button.update());
            assertSame(selected, picture.getCurrentBindable());
            assertEquals(tint, picture.getColorScale());
        }
    }

    private static Texture texture(GameManager manager, String name) {
        return ResourceInfo.of(Texture.class, "appearance-test", "radio-button-" + name + ".png")
                .fetchResource(manager.getResourceManager());
    }
}
