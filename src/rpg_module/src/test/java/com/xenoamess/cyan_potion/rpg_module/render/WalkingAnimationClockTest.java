package com.xenoamess.cyan_potion.rpg_module.render;

import com.xenoamess.cyan_potion.base.GameManager;
import com.xenoamess.cyan_potion.base.GameWindow;
import com.xenoamess.cyan_potion.base.setting_file.GameSettings;
import com.xenoamess.cyan_potion.base.visual.Picture;
import com.xenoamess.cyan_potion.coordinate.AbstractEntityScene;
import com.xenoamess.cyan_potion.coordinate.physic.shapes.AbstractShape;
import com.xenoamess.cyan_potion.rpg_module.units.Unit;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;

class WalkingAnimationClockTest {
    @Test
    void drawingFrequencyDoesNotChangeAUnitsAnimation() {
        try (GameManager manager = new GameManager()) {
            manager.getDataCenter().setGameSettings(new GameSettings(null));
            manager.setTimeToLastUpdate(0.125);
            var frequent = walkingUnit(manager);
            var delayed = walkingUnit(manager);

            for (int i = 0; i < 4; i++) {
                frequent.getUnit().update();
                frequent.getCurrentPicture(manager);
                delayed.getUnit().update();
            }
            assertEquals(4, delayed.getUnit().getCenterPosX());
            assertEquals(frequent.getUnit().getCenterPosX(), delayed.getUnit().getCenterPosX());
            assertEquals(2, delayed.getIndex());
            var lastPicture = frequent.getCurrentPicture(manager);
            assertSame(lastPicture, frequent.getCurrentPicture(manager));
            assertSame(frequent.getFrame(2), lastPicture);
            assertSame(delayed.getFrame(2), delayed.getCurrentPicture(manager));

            delayed.getUnit().setMovement(0, 0);
            delayed.getUnit().update();
            assertSame(delayed.getFrame(1), delayed.getCurrentPicture(manager));
            assertEquals(1, delayed.getTexturePointer());
        }
    }

    private static WalkingAnimation4Dirs walkingUnit(GameManager manager) {
        var scene = new AbstractEntityScene(new GameWindow(manager)) {
            @Override
            protected void initProcessors() {
            }
        };
        var unit = new Unit(scene, 0, 0, 4, 4, 0, null, (AbstractShape) null);
        var animation = new WalkingAnimation4Dirs(4, unit, null, manager.getResourceManager()) {
            @Override
            public boolean load() {
                return true;
            }
        };
        animation.getFaceDirFrameMap().put(90, List.of(new Picture(), new Picture(), new Picture()));
        unit.setPicture(animation);
        unit.setMovement(1, 0);
        return animation;
    }
}
