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

package com.xenoamess.cyan_potion.base.visual;

import com.xenoamess.cyan_potion.base.GameManager;
import com.xenoamess.cyan_potion.base.GameWindow;
import com.xenoamess.cyan_potion.base.game_window_components.AbstractScene;
import com.xenoamess.cyan_potion.base.math.FrameFloat;
import lombok.AccessLevel;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.Setter;
import lombok.ToString;

import java.util.ArrayList;
import java.util.List;

/**
 * <p>Animation class.</p>
 *
 * @author XenoAmess
 * @version 0.162.3
 */
@EqualsAndHashCode(callSuper = true)
@ToString
public class Animation extends AbstractPicture {

    @Getter
    @Setter
    private float texturePointer;

    @Getter
    @Setter
    private float fps;

    @Getter
    @Setter
    private FrameFloat fpsFrameFloat;

    @Getter(AccessLevel.PROTECTED)
    private final List<AbstractPictureInterface> frames = new ArrayList<>();


    /**
     * <p>Constructor for Animation.</p>
     *
     * @param fps a int.
     */
    public Animation(int fps) {
        this.setTexturePointer(0);
        this.setFps(fps);
    }


    /**
     * {@inheritDoc}
     */
    @SuppressWarnings("unused")
    @Override
    public void draw(GameWindow gameWindow) {
        if (getFrameNum() == 0) {
            return;
        }
        AbstractPictureInterface pictureInterface = this.getCurrentPicture(gameWindow.getGameManager());
        pictureInterface.cover(this);
        pictureInterface.draw(gameWindow);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public void draw(AbstractScene scene) {
        if (getFrameNum() == 0) {
            return;
        }
        AbstractPictureInterface pictureInterface = this.getCurrentPicture(scene.getGameManager());
        pictureInterface.cover(this);
        pictureInterface.draw(scene);
    }

    /**
     * Advances playback by the current update duration and returns the selected frame.
     *
     * @param gameManager the manager that supplies the update duration
     * @return the selected frame
     * @throws IllegalStateException if there are no frames or playback produces a nonfinite pointer
     */
    public AbstractPictureInterface getCurrentPicture(GameManager gameManager) {
        advancePlayback(gameManager);
        return getFrame(getIndex());
    }

    /**
     * Advances playback by one game update without reading or drawing a picture.
     *
     * @param gameManager the manager that supplies the update duration
     */
    protected void advancePlayback(GameManager gameManager) {
        int frameCount = requireFrameCount();
        if (this.getFpsFrameFloat() == null || this.getFpsFrameFloat().getGameManager() != gameManager) {
            this.setFpsFrameFloat(new FrameFloat(gameManager, this.getFps()));
        }
        if (this.getFpsFrameFloat().getValueFor1Second() != this.getFps()) {
            this.getFpsFrameFloat().setValueFor1Second(this.getFps());
        }
        float nextPointer = getTexturePointer() + this.getFpsFrameFloat().getValue();
        setTexturePointer(wrapPointer(nextPointer, frameCount));
    }

    public int getFrameNum() {
        return this.getFrames().size();
    }

    /**
     * Returns the frame at the supplied index.
     *
     * @throws IllegalStateException if there are no frames
     * @throws IndexOutOfBoundsException if the index is outside the available frames
     */
    public AbstractPictureInterface getFrame(int index) {
        requireFrameCount();
        return this.getFrames().get(index);
    }

    /**
     * Returns the frame index corresponding to the current playback pointer without advancing it.
     *
     * @throws IllegalStateException if there are no frames or the pointer is nonfinite
     */
    public int getIndex() {
        int frameCount = requireFrameCount();
        int frameIndex = (int) Math.floor(pointerRemainder(getTexturePointer(), frameCount));
        return Math.floorMod(frameIndex, frameCount);
    }

    private int requireFrameCount() {
        int frameCount = getFrameNum();
        if (frameCount == 0) {
            throw new IllegalStateException("Animation has no frames");
        }
        return frameCount;
    }

    private static float wrapPointer(float pointer, int frameCount) {
        double wrapped = pointerRemainder(pointer, frameCount);
        float normalized = (float) (wrapped < 0 ? wrapped + frameCount : wrapped);
        // A negative remainder close to zero can round up to frameCount.
        return (double) normalized < frameCount ? normalized : Math.nextDown((float) frameCount);
    }

    private static double pointerRemainder(float pointer, int frameCount) {
        if (!Float.isFinite(pointer)) {
            throw new IllegalStateException("Animation frame pointer must be finite");
        }
        return (double) pointer % frameCount;
    }
}
