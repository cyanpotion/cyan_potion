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

package com.xenoamess.cyan_potion.rpg_module.render;

import com.xenoamess.cyan_potion.base.GameManager;
import com.xenoamess.cyan_potion.base.memory.ResourceInfo;
import com.xenoamess.cyan_potion.base.memory.ResourceManager;
import com.xenoamess.cyan_potion.base.render.Texture;
import com.xenoamess.cyan_potion.base.visual.AbstractPictureInterface;
import com.xenoamess.cyan_potion.base.visual.Animation;
import com.xenoamess.cyan_potion.base.visual.Picture;
import com.xenoamess.cyan_potion.rpg_module.units.Unit;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.Setter;
import lombok.ToString;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * <p>WalkingAnimation4Dirs class.</p>
 *
 * @author XenoAmess
 * @version 0.162.3
 */
@EqualsAndHashCode(callSuper = true)
@ToString
public class WalkingAnimation4Dirs extends Animation {
    private static final int DEFAULT_FACING = 180;
    private static final int[] ATLAS_FACINGS = {DEFAULT_FACING, 270, 90, 0};
    private static final int FRAMES_PER_TRACK = 3;
    private static final int PLAYBACK_STEPS = 4;

    @Getter
    private final ResourceInfo<WalkingAnimation4DirsResource> resourceInfo;

    @EqualsAndHashCode.Exclude
    @ToString.Exclude
    @Getter
    private final ResourceManager resourceManager;

    public boolean load() {
        if (Arrays.stream(ATLAS_FACINGS).allMatch(facing -> framesAt(facing) != null)) {
            return true;
        }
        WalkingAnimation4DirsResource walkingAnimation4DirsResource =
                this.resourceInfo.fetchResource(this.getResourceManager());
        walkingAnimation4DirsResource.load();
        List<Texture> textures = walkingAnimation4DirsResource.getWalkingTextures();
        for (int row = 0; row < ATLAS_FACINGS.length; row++) {
            int firstFrame = row * FRAMES_PER_TRACK;
            getFaceDirFrameMap().compute(ATLAS_FACINGS[row], (facing, frames) ->
                    frames == null || frames.isEmpty() ? buildTrack(textures, firstFrame) : frames);
        }
        return true;
    }

    public void close() {
        faceDirFrameMap.clear();
    }


    @EqualsAndHashCode.Exclude
    @ToString.Exclude
    @Getter
    @Setter
    private Unit unit;

    @Getter
    @Setter
    private final Map<Integer, List<AbstractPictureInterface>> faceDirFrameMap = new ConcurrentHashMap<>();

    @Getter
    @Setter
    private int drawFaceDir;

    /**
     * <p>setFaceDir.</p>
     *
     * @param faceDir a int.
     */
    public void setFaceDir(int faceDir) {
        if (isCardinal(faceDir) || framesAt(faceDir) != null) {
            this.setDrawFaceDir(faceDir);
        }
    }

    private static boolean isCardinal(int faceDir) {
        return faceDir >= 0 && faceDir < 360 && faceDir % 90 == 0;
    }

    /**
     * Updates the walking cycle from the unit's current movement and facing.
     *
     * @param gameManager the manager that supplies the update duration
     */
    public void update(GameManager gameManager) {
        setFaceDir(getUnit().getFaceDir());
        if (getUnit().isMoving()) {
            advancePlayback(gameManager);
        } else {
            setTexturePointer(1);
        }
    }

    /**
     * <p>Constructor for WalkingAnimation4Dirs.</p>
     *
     * @param fps             a int.
     * @param unit            a {@link com.xenoamess.cyan_potion.rpg_module.units.Unit} object.
     * @param resourceInfo    resourceInfo.
     * @param resourceManager resourceManager
     */
    public WalkingAnimation4Dirs(int fps, Unit unit, ResourceInfo<WalkingAnimation4DirsResource> resourceInfo,
                                 ResourceManager resourceManager) {
        super(fps);
        this.setUnit(unit);
        int initialFacing = unit == null ? DEFAULT_FACING : unit.getFaceDir();
        this.drawFaceDir = isCardinal(initialFacing) ? initialFacing : DEFAULT_FACING;
        this.resourceInfo = resourceInfo;
        this.resourceManager = resourceManager;

    }

    private List<AbstractPictureInterface> buildTrack(List<Texture> textures, int firstFrame) {
        List<AbstractPictureInterface> frames = new ArrayList<>(FRAMES_PER_TRACK);
        for (int offset = 0; offset < FRAMES_PER_TRACK; offset++) {
            Picture picture = new Picture(textures.get(firstFrame + offset));
            picture.cover(this.getUnit());
            frames.add(picture);
        }
        return frames;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public AbstractPictureInterface getCurrentPicture(GameManager gameManager) {
        return getFrame(getIndex());
    }

    @Override
    public int getFrameNum() {
        return PLAYBACK_STEPS;
    }

    @Override
    public AbstractPictureInterface getFrame(int index) {
        List<AbstractPictureInterface> list = framesForFacing();
        if (list == null) {
            this.load();
            list = framesForFacing();
        }
        if (list == null) {
            throw new IllegalStateException("No RPG walking frames for facing " + getUnit().getFaceDir());
        }
        return list.get(textureIndexForStep(index, list.size()));
    }

    private List<AbstractPictureInterface> framesForFacing() {
        int facing = getUnit().getFaceDir();
        List<AbstractPictureInterface> frames = framesAt(facing);
        if (frames != null || isCardinal(facing)) {
            return frames;
        }
        int previousFacing = this.getDrawFaceDir();
        List<AbstractPictureInterface> previousFrames = framesAt(previousFacing);
        return previousFrames != null || isCardinal(previousFacing) ? previousFrames : framesAt(DEFAULT_FACING);
    }

    private List<AbstractPictureInterface> framesAt(int facing) {
        List<AbstractPictureInterface> frames = getFaceDirFrameMap().get(facing);
        return frames == null || frames.isEmpty() ? null : frames;
    }

    @Override
    public int getIndex() {
        int step = getUnit().isMoving() ? super.getIndex() : 1;
        if (step == 0) {
            return step;
        }
        List<AbstractPictureInterface> frames = framesForFacing();
        return textureIndexForStep(step, frames == null ? FRAMES_PER_TRACK : frames.size());
    }

    private static int textureIndexForStep(int step, int trackLength) {
        if (step < 0 || step >= PLAYBACK_STEPS) {
            return step;
        }
        return switch (trackLength) {
            case 1, 2 -> step % trackLength;
            case FRAMES_PER_TRACK -> step == FRAMES_PER_TRACK ? 1 : step;
            default -> step;
        };
    }
}
