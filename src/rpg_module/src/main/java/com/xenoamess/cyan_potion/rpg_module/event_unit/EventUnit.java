/*
 * MIT License
 *
 * Copyright (c) 2020 XenoAmess
 *
 * Permission is hereby granted, free of charge, to any person obtaining a copy
 * of this software and associated documentation files (the "Software"), to deal
 * in the Software without restriction, including without limitation the rights
 * to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
 * copies of the Software, and to permit persons to whom the Software is
 * furnished to do so, subject to the following conditions:
 *
 * The above copyright notice and this permission notice shall be included in all
 * copies or substantial portions of the Software.
 *
 * THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
 * IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
 * FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
 * AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
 * LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
 * OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
 * SOFTWARE.
 */

package com.xenoamess.cyan_potion.rpg_module.event_unit;

import com.xenoamess.cyan_potion.base.render.Bindable;
import com.xenoamess.cyan_potion.base.visual.Picture;
import com.xenoamess.cyan_potion.coordinate.AbstractEntityScene;
import com.xenoamess.cyan_potion.rpg_module.RpgModuleDataCenter;
import com.xenoamess.cyan_potion.rpg_module.game_map.GameTileset;
import com.xenoamess.cyan_potion.rpg_module.jsons.EventUnitJson;
import com.xenoamess.cyan_potion.rpg_module.jsons.ImageJson;
import com.xenoamess.cyan_potion.rpg_module.jsons.PageJson;
import com.xenoamess.cyan_potion.rpg_module.units.Unit;
import com.xenoamess.cyan_potion.rpg_module.world.World;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.Setter;
import lombok.ToString;

import java.util.ArrayList;
import java.util.List;

/**
 * <p>EventUnit class.</p>
 *
 * @author XenoAmess
 * @version 0.162.3
 */
@EqualsAndHashCode(callSuper = true)
@ToString
public class EventUnit extends Unit {

    @Getter
    @Setter
    private EventUnitJson eventUnitJson;

    @Getter
    @Setter
    private List<EventPage> eventPages = new ArrayList<>();

    /**
     * <p>Constructor for EventUnit.</p>
     *
     * @param scene         a {@link com.xenoamess.cyan_potion.coordinate.AbstractEntityScene} object.
     * @param eventUnitJson eventUnitJson
     */
    public EventUnit(AbstractEntityScene scene, EventUnitJson eventUnitJson) {
        this(scene, eventUnitJson, null);
    }

    @Override
    protected boolean shouldRegisterShapeWhenAbsent() {
        return getScene() instanceof World world && world.isActiveMapEvent(this);
    }

    /**
     * Builds an event with the owning map's tileset available for its page image.
     *
     * @param scene the scene in which the event is created
     * @param eventUnitJson the event data
     * @param tileset the map's tileset, or null for an event created without one
     */
    public EventUnit(AbstractEntityScene scene, EventUnitJson eventUnitJson, GameTileset tileset) {
        //todo
        super(scene,
                (long) eventUnitJson.x * RpgModuleDataCenter.TILE_SIZE,
                (long) eventUnitJson.y * RpgModuleDataCenter.TILE_SIZE,
                RpgModuleDataCenter.TILE_SIZE,
                RpgModuleDataCenter.TILE_SIZE,
                Unit.DEFAULT_UNIT_LAYER,
                null
        );
        this.setEventUnitJson(eventUnitJson);
        PageJson firstPage = null;
        for (PageJson pageJson : eventUnitJson.pages) {
            getEventPages().add(new EventPage(pageJson, this));
            if (firstPage == null) {
                firstPage = pageJson;
            }
        }
        if (firstPage == null) {
            return;
        }
        switch (firstPage.priorityType) {
            case 0 -> this.setLayer(DEFAULT_UNIT_LAYER - 1);
            case 2 -> this.setLayer(DEFAULT_UNIT_LAYER + 1);
        }
        if (firstPage.through) {
            this.setShape(null);
        }
        ImageJson imageJson = firstPage.image;
        if (imageJson != null) {
            Bindable bindable = imageJson.tileId > 0 && tileset != null
                    ? tileset.getGameTilesetTextureByID(imageJson.tileId)
                    : imageJson.getBindable(scene.getGameWindow().getGameManager().getResourceManager());
            this.setPicture(new Picture(bindable));
        }
    }

    @SuppressWarnings("unused")
    void initFromEventUnitJson(EventUnitJson eventUnitJson) {
        if (this.getEventUnitJson() != eventUnitJson) {
            this.setEventUnitJson(eventUnitJson);
        }
    }
}
