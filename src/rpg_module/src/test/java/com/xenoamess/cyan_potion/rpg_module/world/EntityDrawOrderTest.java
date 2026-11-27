package com.xenoamess.cyan_potion.rpg_module.world;

import com.xenoamess.cyan_potion.base.GameManager;
import com.xenoamess.cyan_potion.base.GameWindow;
import com.xenoamess.cyan_potion.base.setting_file.GameSettings;
import com.xenoamess.cyan_potion.coordinate.AbstractEntityScene;
import com.xenoamess.cyan_potion.coordinate.entity.AbstractDynamicEntity;
import com.xenoamess.cyan_potion.coordinate.entity.StaticEntity;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

class EntityDrawOrderTest {
    private final GameManager manager = new GameManager();
    private final AbstractEntityScene scene = createScene();
    private final EntityDrawOrder order = new EntityDrawOrder();
    private final List<String> drawn = new ArrayList<>();

    @Test
    void preservesLayerAndInsertionOrderAndReflectsChangesOnTheNextDraw() {
        scene.getStaticEntitySetList().addAll(List.of(
                staticEntity(12, () -> drawn.add("wall")),
                staticEntity(Integer.MIN_VALUE, () -> drawn.add("background")),
                staticEntity(12, () -> drawn.add("tree"))));
        var moving = dynamicEntity(0, () -> drawn.add("moving"));
        var actor = dynamicEntity(12, () -> drawn.add("actor"));
        scene.getDynamicEntityList().addAll(List.of(moving, actor));

        order.draw(scene);

        assertEquals(List.of("background", "moving", "wall", "tree", "actor"), drawn);

        drawn.clear();
        moving.setLayer(Integer.MAX_VALUE);
        scene.getDynamicEntityList().remove(actor);
        order.draw(scene);

        assertEquals(List.of("background", "wall", "tree", "moving"), drawn);
    }

    @Test
    void releasesCollectedEntitiesAfterDrawingThrows() {
        var failure = new IllegalStateException("draw failed");
        scene.getStaticEntitySetList().add(staticEntity(0, () -> { throw failure; }));
        scene.getDynamicEntityList().add(dynamicEntity(0, () -> drawn.add("actor")));

        assertSame(failure, assertThrows(IllegalStateException.class, () -> order.draw(scene)));

        scene.getStaticEntitySetList().clear();
        order.draw(scene);
        assertEquals(List.of("actor"), drawn);
    }

    @Test
    void skipsEntitiesWithoutPicturesAndContinuesDrawingTheirLayer() {
        var hiddenWall = new StaticEntity(scene, 0, 0, 1, 1, 0, null, null);
        hiddenWall.setPicture(null);
        scene.getStaticEntitySetList().addAll(List.of(
                staticEntity(0, () -> drawn.add("background")), hiddenWall));
        scene.getDynamicEntityList().add(dynamicEntity(0, () -> drawn.add("actor")));

        order.draw(scene);

        assertEquals(List.of("background", "actor"), drawn);
    }

    @Test
    void nestedDrawingKeepsTheOuterFrameOrder() {
        AtomicBoolean entered = new AtomicBoolean();
        scene.getStaticEntitySetList().add(staticEntity(0, () -> {
            if (entered.compareAndSet(false, true)) {
                drawn.add("outer");
                order.draw(scene);
            } else {
                drawn.add("nested");
            }
        }));
        scene.getDynamicEntityList().add(dynamicEntity(0, () -> drawn.add("actor")));

        order.draw(scene);

        assertEquals(List.of("outer", "nested", "actor", "actor"), drawn);
    }

    @AfterEach
    void closeManager() {
        manager.close();
    }

    private AbstractEntityScene createScene() {
        manager.getDataCenter().setGameSettings(new GameSettings(null));
        return new AbstractEntityScene(new GameWindow(manager)) {
            @Override
            protected void initProcessors() {
            }
        };
    }

    private StaticEntity staticEntity(int layer, Runnable draw) {
        return new StaticEntity(scene, 0, 0, 1, 1, layer, null, null) {
            @Override
            public void draw(AbstractEntityScene target) {
                draw.run();
            }
        };
    }

    private AbstractDynamicEntity dynamicEntity(int layer, Runnable draw) {
        return new AbstractDynamicEntity(scene, 0, 0, 1, 1, layer, null, null) {
            @Override
            public void draw(AbstractEntityScene target) {
                draw.run();
            }

            @Override
            public void update() {
            }
        };
    }
}
