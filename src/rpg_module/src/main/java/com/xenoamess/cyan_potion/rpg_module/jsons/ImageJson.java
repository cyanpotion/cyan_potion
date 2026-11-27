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

import com.fasterxml.jackson.annotation.JsonSetter;
import com.fasterxml.jackson.annotation.Nulls;
import com.xenoamess.cyan_potion.base.memory.ResourceManager;
import com.xenoamess.cyan_potion.base.render.Bindable;
import com.xenoamess.cyan_potion.base.render.Texture;
import lombok.Data;
import org.apache.commons.vfs2.provider.UriParser;

import java.io.Serializable;

import static com.xenoamess.cyan_potion.rpg_module.render.TextureUtils.STRING_CHARACTER;

/**
 * <p>ImageJson class.</p>
 *
 * @author XenoAmess
 * @version 0.162.3
 */
@Data
public class ImageJson implements Serializable {
    private static final int FRAMES_PER_DIRECTION = 3;
    private static final int MIDDLE_FRAME_COLUMN = 1;

    public int tileId;
    public String characterName;
    @JsonSetter(nulls = Nulls.SKIP)
    public int direction = 2;
    @JsonSetter(nulls = Nulls.SKIP)
    public int pattern = MIDDLE_FRAME_COLUMN;
    public int characterIndex;

    /**
     * Resolves the character frame for this image.
     *
     * @param resourceManager resourceManager
     * @return the character texture, or null for an empty character name
     */
    public Bindable getBindable(ResourceManager resourceManager) {
        if (this.characterName == null || this.characterName.isEmpty()) {
            return null;
        } else {
            int patternColumn = this.pattern < FRAMES_PER_DIRECTION ? this.pattern : MIDDLE_FRAME_COLUMN;
            int frame = ((this.direction >> 1) - 1) * FRAMES_PER_DIRECTION + patternColumn;
            String resourceRoot = resourceManager.getGameManager().getDataCenter().getGameSettings()
                    .getDefaultResourcesFolderPath();
            return resourceManager.fetchResource(
                    Texture.class,
                    STRING_CHARACTER,
                    resourceRoot + "www/img/characters/" + UriParser.encode(this.characterName) + ".png",
                    Integer.toString(this.characterIndex),
                    Integer.toString(frame)
            );
        }
    }
}
