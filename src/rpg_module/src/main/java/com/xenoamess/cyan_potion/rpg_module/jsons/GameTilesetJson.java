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

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.xenoamess.commons.primitive.collections.lists.array_lists.IntArrayList;
import com.xenoamess.cyan_potion.base.io.VfsInputStreams;

import lombok.Data;
import org.apache.commons.vfs2.FileObject;

import java.io.IOException;
import java.io.InputStream;
import java.io.Serializable;
import java.util.ArrayList;
import java.util.List;

/**
 * <p>GameTilesetJson class.</p>
 *
 * @author XenoAmess
 * @version 0.162.3
 */
@Data
public class GameTilesetJson implements Serializable {
    public int id;
    public IntArrayList flags;
    public int mode;
    public String name;
    public String note;
    public ArrayList<String> tilesetNames;


    /**
     * Reads the tileset table, preserving empty slots.
     *
     * @param objectMapper           a {@link com.fasterxml.jackson.databind.ObjectMapper} object.
     * @param gameTileSetsFileObject gameTileSetsFileObject
     * @return the tileset rows
     * @throws IllegalStateException if the source cannot be resolved or read as an array
     */
    public static List<GameTilesetJson> getGameTileSetJsons(
            ObjectMapper objectMapper,
            FileObject gameTileSetsFileObject
    ) {
        if (gameTileSetsFileObject == null) {
            throw new IllegalStateException("Cannot resolve RPG Tilesets.json location");
        }
        try (InputStream inputStream = VfsInputStreams.open(gameTileSetsFileObject)) {
            List<GameTilesetJson> rows = objectMapper.readerFor(new TypeReference<List<GameTilesetJson>>() {})
                    .with(DeserializationFeature.FAIL_ON_TRAILING_TOKENS).readValue(inputStream);
            if (rows == null) {
                throw new IOException("Expected a tileset array");
            }
            return rows;
        } catch (IOException failure) {
            throw new IllegalStateException("Cannot load RPG tilesets " + gameTileSetsFileObject.getName().getURI(),
                    failure);
        }
    }
}
