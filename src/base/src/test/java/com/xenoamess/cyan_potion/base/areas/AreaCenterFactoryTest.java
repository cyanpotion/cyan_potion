package com.xenoamess.cyan_potion.base.areas;

import com.xenoamess.cyan_potion.base.GameManager;
import com.xenoamess.cyan_potion.base.GameWindow;
import com.xenoamess.cyan_potion.base.game_window_components.controllable_game_window_components.Button;
import com.xenoamess.cyan_potion.base.io.input.mouse.MouseButtonEvent;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.lwjgl.glfw.GLFW.GLFW_MOUSE_BUTTON_LEFT;
import static org.lwjgl.glfw.GLFW.GLFW_PRESS;
import static org.lwjgl.glfw.GLFW.GLFW_RELEASE;

class AreaCenterFactoryTest {
    @Test
    void bothFactoriesCenterNonSquareAreasOnTheRequestedPoint() {
        assertAll(
                () -> verifyBounds(Areas.generateImmutableAreaFromArea(120, 100, 80, 20)),
                () -> verifyBounds(Areas.generateMutableAreaFromArea(120, 100, 80, 20))
        );
    }

    @Test
    void centeredAreasPlaceButtonMouseHitsAtTheIntendedCoordinates() {
        try (var manager = new GameManager()) {
            var window = new GameWindow(manager);
            window.setLogicWindowSize(200, 160);
            manager.getKeymap().put("GLFW_MOUSE_BUTTON_LEFT", "XENOAMESS_MOUSE_BUTTON_LEFT");

            assertAll(
                    () -> verifyButton(window, Areas.generateImmutableAreaFromArea(120, 100, 80, 20), 100),
                    () -> verifyButton(window, Areas.generateMutableAreaFromArea(120, 100, 80, 20), 70)
            );
        }
    }

    private static void verifyBounds(AbstractArea area) {
        assertAll(
                () -> assertEquals(120f, area.getCenterPosX()),
                () -> assertEquals(100f, area.getCenterPosY()),
                () -> assertEquals(80f, area.getLeftPosX()),
                () -> assertEquals(90f, area.getTopPosY()),
                () -> assertEquals(160f, area.getRightPosX()),
                () -> assertEquals(110f, area.getBottomPosY()),
                () -> assertTrue(area.ifPosInArea(80, 90)),
                () -> assertTrue(area.ifPosInArea(160, 110)),
                () -> assertFalse(area.ifPosInArea(175, 100))
        );
    }

    private static void verifyButton(GameWindow window, AbstractArea area, float outsideY) {
        var button = new Button(window);
        button.cover(area);
        List<MouseButtonEvent> presses = new ArrayList<>();
        button.registerOnMouseButtonLeftDownCallback(event -> {
            presses.add(event);
            return null;
        });
        var inside = new MouseButtonEvent(0, GLFW_MOUSE_BUTTON_LEFT, GLFW_PRESS, 0, 85, 100);
        var outside = new MouseButtonEvent(0, GLFW_MOUSE_BUTTON_LEFT, GLFW_PRESS, 0, 175, outsideY);
        var insideResult = button.process(inside);
        button.process(new MouseButtonEvent(0, GLFW_MOUSE_BUTTON_LEFT, GLFW_RELEASE, 0, 85, 100));
        var outsideResult = button.process(outside);

        assertAll(
                () -> assertNull(insideResult),
                () -> assertSame(outside, outsideResult),
                () -> assertEquals(List.of(inside), presses)
        );
    }
}
