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

package com.xenoamess.cyan_potion.rpg_module.jsons;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.xenoamess.commons.primitive.collections.lists.array_lists.IntArrayList;
import lombok.Data;
import org.apache.commons.vfs2.FileObject;

import java.io.IOException;
import java.io.InputStream;
import java.io.Serializable;
import java.util.ArrayList;

/**
 * <p>GameMapJson class.</p>
 *
 * @author XenoAmess
 * @version 0.162.3
 */
@Data
public class GameMapJson implements Serializable {
    /*
     * basic
     */

    public String displayName;
    public int tilesetId;

    public int width;
    public int height;

    public boolean disableDashing;
    public String note;


    public GameMusicJson bgm;
    public boolean autoplayBgm;
    public GameMusicJson bgs;
    public boolean autoplayBgs;



    /*
     * battle
     */

    public ArrayList encounterList;
    public int encounterStep;
    public String battleback1Name;
    public String battleback2Name;
    public boolean specifyBattleback;




    /*
     * parallax
     */

    public boolean parallaxLoopX;
    public boolean parallaxLoopY;
    public String parallaxName;
    public boolean parallaxShow;

    public int parallaxSx;
    public int parallaxSy;
    public int scrollType;

    /*
     * content
     */

    public IntArrayList data;
    public ArrayList<EventUnitJson> events;


    /**
     * Reads an RPG map with positive dimensions and complete tile layers.
     *
     * @param objectMapper      objectMapper
     * @param gameMapFileObject gameMapFileObject
     * @return the validated map
     */
    public static GameMapJson getGameMapJson(ObjectMapper objectMapper,
                                             FileObject gameMapFileObject) {
        if (gameMapFileObject == null) {
            throw new IllegalStateException("Cannot resolve RPG map location");
        }
        try (InputStream inputStream = gameMapFileObject.getContent().getInputStream()) {
            GameMapJson map = objectMapper.readerFor(GameMapJson.class)
                    .with(DeserializationFeature.FAIL_ON_TRAILING_TOKENS).readValue(inputStream);
            if (map == null) {
                throw new IOException("Missing map object");
            }
            long tileCount = (long) map.width * map.height;
            if (map.width <= 0 || map.height <= 0 || tileCount > Integer.MAX_VALUE) {
                throw new IOException("Invalid map dimensions " + map.width + " × " + map.height);
            }
            if (map.data == null || map.data.size() < tileCount || map.data.size() % tileCount != 0) {
                throw new IOException("Expected one or more complete tile layers of " + tileCount + " tiles");
            }
            if (map.events == null) {
                map.events = new ArrayList<>();
            }
            return map;
        } catch (IOException failure) {
            throw new IllegalStateException("Cannot load RPG map " + gameMapFileObject.getName().getURI(), failure);
        }
    }
}
