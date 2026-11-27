package com.xenoamess.cyan_potion.rpg_module.world;

import com.xenoamess.cyan_potion.coordinate.AbstractEntityScene;
import com.xenoamess.cyan_potion.coordinate.entity.AbstractEntity;

import java.util.ArrayList;
import java.util.List;
import java.util.TreeMap;

final class EntityDrawOrder {
    private final TreeMap<Integer, ArrayList<AbstractEntity>> layers = new TreeMap<>();
    private boolean drawing;

    void draw(AbstractEntityScene scene) {
        if (drawing) {
            new EntityDrawOrder().draw(scene);
            return;
        }
        drawing = true;
        try {
            collect(scene.getStaticEntitySetList());
            collect(scene.getDynamicEntityList());
            layers.values().removeIf(List::isEmpty);
            for (ArrayList<AbstractEntity> layer : layers.values()) {
                for (int index = 0; index < layer.size(); index++) {
                    layer.get(index).draw(scene);
                }
            }
        } finally {
            for (ArrayList<AbstractEntity> layer : layers.values()) {
                layer.clear();
            }
            drawing = false;
        }
    }

    private void collect(List<? extends AbstractEntity> entities) {
        for (AbstractEntity entity : entities) {
            layers.computeIfAbsent(entity.getLayer(), layer -> new ArrayList<>()).add(entity);
        }
    }
}
