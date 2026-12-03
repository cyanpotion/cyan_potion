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

package com.xenoamess.cyan_potion.rpg_module.game_map;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.xenoamess.cyan_potion.base.DataCenter;
import com.xenoamess.cyan_potion.base.io.VfsInputStreams;
import com.xenoamess.cyan_potion.base.memory.ResourceManager;
import com.xenoamess.cyan_potion.base.render.Texture;
import com.xenoamess.cyan_potion.rpg_module.event_unit.EventUnit;
import com.xenoamess.cyan_potion.rpg_module.jsons.EventUnitJson;
import com.xenoamess.cyan_potion.rpg_module.jsons.GameMapInfoJson;
import com.xenoamess.cyan_potion.rpg_module.jsons.GameMapJson;
import com.xenoamess.cyan_potion.rpg_module.world.World;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.Setter;
import lombok.ToString;
import org.apache.commons.vfs2.FileObject;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * <p>GameMap class.</p>
 *
 * @author XenoAmess
 * @version 0.162.3
 */
@EqualsAndHashCode
@ToString
public class GameMap {
    @JsonIgnore
    private static final transient Logger LOGGER = LoggerFactory.getLogger(GameMap.class);

    @EqualsAndHashCode.Exclude
    @ToString.Exclude
    @Getter
    @Setter
    private World world;

    @Getter
    @Setter
    private GameMapJson gameMapJson;

    @Getter
    @Setter
    private GameMapInfoJson gameMapInfoJson;

    @Getter
    private final ArrayList<GameTile> gameTiles = new ArrayList<>();

    @Getter
    private final ArrayList<EventUnit> eventUnits = new ArrayList<>();

    private static String gameMapInfoNameToGameMapJsonURI(World world, String gameMapInfoName) {
        return world.getGameManager().getDataCenter().getGameSettings().getDefaultResourcesFolderPath()
                + "www/data/" + gameMapInfoName + ".json";
    }

    private GameMap(World world, GameMapInfoJson gameMapInfoJson) {
        this.setWorld(world);
        this.setGameMapInfoJson(gameMapInfoJson);

        int id = gameMapInfoJson.getId();
        String mapName = "Map" + (id > 99 ? "" : "0") + (id > 9 ? "" : "0") + id;
        String mapUri = gameMapInfoNameToGameMapJsonURI(world, mapName);
        LOGGER.debug("Loading RPG map {} from {}", id, mapUri);
        GameMapJson mapJson = GameMapJson.getGameMapJson(DataCenter.getObjectMapper(), ResourceManager.resolveFile(mapUri));
        initFromGameMapJson(mapJson, mapUri);
        LOGGER.debug("Loaded RPG map {} ({} x {})", id, mapJson.width, mapJson.height);
    }

    private void initFromGameMapJson(GameMapJson gameMapJson, String mapUri) {
        int tilesetId = gameMapJson.tilesetId;
        List<GameTileset> tilesets = getWorld().getRpgModuleDataCenter().getGameTilesets();
        GameTileset tileset = tilesetId >= 0 && tilesetId < tilesets.size() ? tilesets.get(tilesetId) : null;
        if (tileset == null) {
            throw new IllegalStateException("RPG map " + mapUri + " references missing tilesetId " + tilesetId
                    + " in Tilesets.json");
        }
        this.setGameMapJson(gameMapJson);

        int tileCount = gameMapJson.width * gameMapJson.height;
        int layerCount = gameMapJson.data.size() / tileCount;
        gameTiles.clear();
        gameTiles.ensureCapacity(tileCount);
        for (int i = 0; i < tileCount; i++) {
            gameTiles.add(new GameTile(layerCount));
        }

        int previousTileId = 0;
        Texture previousTexture = null;
        for (int offset = 0; offset < gameMapJson.data.size(); offset += tileCount) {
            for (int i = 0; i < tileCount; i++) {
                int tileId = gameMapJson.data.getPrimitive(offset + i);
                if (tileId != previousTileId) {
                    // RPG Maker reserves map tile ID 0 for an empty layer.
                    previousTexture = tileId == 0 ? null : tileset.getGameTilesetTextureByID(tileId);
                    previousTileId = tileId;
                }
                gameTiles.get(i).addBindable(previousTexture);
            }
        }

        for (EventUnitJson eventUnitJson : this.getGameMapJson().events) {
            if (eventUnitJson == null) {
                continue;
            }
            this.getEventUnits().add(new EventUnit(getWorld(), eventUnitJson, tileset));
        }
    }

    /**
     * Reads the map index, preserving empty slots.
     *
     * @param objectMapper     a {@link com.fasterxml.jackson.databind.ObjectMapper} object.
     * @param gameMapInfosFile gameMapInfosFile
     * @return the map index rows
     * @throws IllegalStateException if the source cannot be resolved or read as an array
     */
    public static List<GameMapInfoJson> getGameMapInfoJsons(ObjectMapper objectMapper, FileObject gameMapInfosFile) {
        if (gameMapInfosFile == null) {
            throw new IllegalStateException("Cannot resolve RPG MapInfos.json location");
        }
        try (InputStream inputStream = VfsInputStreams.open(gameMapInfosFile)) {
            List<GameMapInfoJson> rows = objectMapper.readerFor(new TypeReference<List<GameMapInfoJson>>() {})
                    .with(DeserializationFeature.FAIL_ON_TRAILING_TOKENS).readValue(inputStream);
            if (rows == null) {
                throw new IOException("Expected a map index array");
            }
            return rows;
        } catch (IOException failure) {
            throw new IllegalStateException("Cannot load RPG map index " + gameMapInfosFile.getName().getURI(),
                    failure);
        }
    }

    static List<GameMap> getGameMaps(World world) {
        String resourcesPath = world.getGameManager().getDataCenter().getGameSettings().getDefaultResourcesFolderPath();
        FileObject mapInfosFile = ResourceManager.resolveFile(resourcesPath + "www/data/MapInfos.json");
        List<GameMapInfoJson> gameMapInfoJsons =
                getGameMapInfoJsons(DataCenter.getObjectMapper(), mapInfosFile);

        Map<Integer, Integer> slotsById = new HashMap<>();
        for (int slot = 0; slot < gameMapInfoJsons.size(); slot++) {
            GameMapInfoJson mapInfo = gameMapInfoJsons.get(slot);
            if (mapInfo == null) {
                continue;
            }
            int id = mapInfo.getId();
            Integer firstSlot = slotsById.putIfAbsent(id, slot);
            if (firstSlot != null) {
                throw new IllegalStateException("RPG map index " + mapInfosFile.getName().getURI()
                        + " has duplicate map ID " + id + " at slots " + firstSlot + " and " + slot);
            }
        }

        ArrayList<GameMap> gameMaps = new ArrayList<>();
        for (GameMapInfoJson au : gameMapInfoJsons) {
            if (au == null) {
                gameMaps.add(null);
                continue;
            }
            gameMaps.add(new GameMap(world, au));
        }
        return gameMaps;
    }

    /**
     * <p>init.</p>
     *
     * @param world world
     */
    public static void init(World world) {
        //        GameMapInfoJson
        List<GameMap> gameMaps = getGameMaps(world);
        Map<Integer, GameMap> idGameMapMap = new TreeMap<>();
        int maxID = 0;
        for (GameMap au : gameMaps) {
            if (au == null) {
                continue;
            }
            maxID = Math.max(maxID, au.getID());
            idGameMapMap.put(au.getID(), au);
        }
        world.getRpgModuleDataCenter().setGameMaps(new ArrayList<>());
        for (int i = 0; i <= maxID; i++) {
            world.getRpgModuleDataCenter().getGameMaps().add(idGameMapMap.get(i));
        }
    }

    /**
     * <p>getGameTileset.</p>
     *
     * @return return
     */
    public GameTileset getGameTileset() {
        return this.getWorld()
                .getRpgModuleDataCenter()
                .getGameTileset(
                        this.getGameMapJson()
                        .tilesetId
                );
    }

    /**
     * <p>getID.</p>
     *
     * @return a int.
     */
    public int getID() {
        return getGameMapInfoJson().getId();
    }

    /**
     * <p>getHeight.</p>
     *
     * @return a int.
     */
    public int getHeight() {
        return getGameMapJson().height;
    }

    /**
     * <p>getWidth.</p>
     *
     * @return a int.
     */
    public int getWidth() {
        return getGameMapJson().width;
    }

}
