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

package com.xenoamess.cyan_potion.base.audio;

import com.xenoamess.commons.main_thread_only.MainThreadOnly;
import com.xenoamess.cyan_potion.base.events.Event;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.Setter;
import lombok.ToString;
import org.joml.Vector3f;
import org.lwjgl.openal.AL10;
import org.lwjgl.openal.ALC10;

import java.io.Closeable;
import java.util.Objects;

import static org.lwjgl.openal.AL10.AL_FALSE;
import static org.lwjgl.openal.AL10.AL_TRUE;
import static org.lwjgl.openal.AL10.alSourcef;
import static org.lwjgl.openal.AL10.alSourcei;

/**
 * <p>Source class.</p>
 *
 * @author XenoAmess
 * @version 0.162.3
 */
@EqualsAndHashCode(onlyExplicitlyIncluded = true)
@ToString
public class Source implements Closeable {

    @EqualsAndHashCode.Include
    @Getter
    @Setter
    private int alSourceInt = -1;

    @ToString.Exclude
    private final long openAlContext;

    @Getter
    @Setter
    private WaveData currentWaveData = null;

    /**
     * an event that will be inserted into the eventList (by source)
     * when this WaveData is played over.
     */
    @Getter
    @Setter
    private Event playOverEvent = null;

    @Getter
    @Setter
    private float volume;

    @Getter
    @Setter
    private float pitch;

    private Vector3f position;

    private Vector3f velocity;

    @Getter
    @Setter
    private boolean relative;

    @Getter
    @Setter
    private float rollOffFactor;

    @Getter
    @Setter
    private boolean looping;

    /**
     * <p>Constructor for Source.</p>
     */
    public Source() {
        requireNoOpenAlError("Check OpenAL before allocating a source");
        int source = AL10.alGenSources();
        int error = AL10.alGetError();
        if (error == AL10.AL_OUT_OF_MEMORY) {
            throw new SourceLimitException();
        }
        if (error != AL10.AL_NO_ERROR || source == 0) {
            throw new IllegalStateException("Could not allocate an OpenAL source. Source: " + source
                    + ", OpenAL error 0x" + Integer.toHexString(error));
        }

        this.alSourceInt = source;
        this.openAlContext = ALC10.alcGetCurrentContext();
        boolean initialized = false;
        try {
            this.clean();
            requireNoOpenAlError("Initialize audio source");
            initialized = true;
        } finally {
            if (!initialized) {
                AL10.alDeleteSources(source);
            }
        }
    }

    void requireCurrentContext() {
        if (openAlContext != ALC10.alcGetCurrentContext()) {
            throw new IllegalStateException("Audio source belongs to another OpenAL context");
        }
    }

    static final class SourceLimitException extends IllegalStateException {
        SourceLimitException() {
            super("Could not allocate another OpenAL source. OpenAL error 0x"
                    + Integer.toHexString(AL10.AL_OUT_OF_MEMORY));
        }
    }


    /**
     * <p>Constructor for Source.</p>
     */
    public void clean() {
        this.stop();
        this.setVolume(1);
        this.setPitch(1);
        this.setPosition(new Vector3f(0, 0, 0));
        this.setVelocity(new Vector3f(0, 0, 0));
        this.setRelative(true);
        this.setRollOffFactor(0.0f);
        this.setLooping(false);
        this.setPlayOverEvent(null);
    }

    /**
     * <p>Setter for the field <code>currentWaveData</code>.</p>
     *
     * @param waveData waveData
     * @throws IllegalStateException if binding is attempted outside the source's OpenAL context or loading fails
     */
    @MainThreadOnly
    public void setCurrentWaveData(WaveData waveData) {
        Objects.requireNonNull(waveData, "waveData");
        requireCurrentContext();
        if (!waveData.loadForBinding() || waveData.getAlBufferInt() == -1) {
            throw new IllegalStateException("Cannot load audio resource " + waveData.getResourceInfo());
        }
        requireNoOpenAlError("Check OpenAL before attaching audio");
        int source = this.getAlSourceInt();
        int buffer = waveData.getAlBufferInt();
        if (this.currentWaveData == waveData && AL10.alGetSourcei(source, AL10.AL_BUFFER) == buffer) {
            return;
        }
        AL10.alSourcei(source, AL10.AL_BUFFER, buffer);
        requireNoOpenAlError("Attach audio buffer");
        this.currentWaveData = waveData;
    }

    private void requireNoOpenAlError(String operation) {
        int error = AL10.alGetError();
        if (error != AL10.AL_NO_ERROR) {
            throw new IllegalStateException(operation + " failed for source " + this.getAlSourceInt()
                    + " with OpenAL error 0x" + Integer.toHexString(error));
        }
    }

    @MainThreadOnly
    void detachWaveData() {
        this.stop();
        AL10.alSourcei(this.getAlSourceInt(), AL10.AL_BUFFER, AL10.AL_NONE);
        AL10.alSourceRewind(this.getAlSourceInt());
        this.currentWaveData = null;
    }

    /**
     * <p>Setter for the field <code>relative</code>.</p>
     *
     * @param relative a boolean.
     */
    @MainThreadOnly
    public void setRelative(boolean relative) {
        this.relative = relative;
        alSourcei(this.getAlSourceInt(), AL10.AL_SOURCE_RELATIVE, relative ? AL_TRUE : AL_FALSE);
    }

    /**
     * <p>Setter for the field <code>rollOffFactor</code>.</p>
     *
     * @param rollOffFactor a float.
     */
    @MainThreadOnly
    public void setRollOffFactor(float rollOffFactor) {
        requireFiniteNonNegative(rollOffFactor, "Audio rolloff factor");
        this.rollOffFactor = rollOffFactor;
        alSourcef(this.getAlSourceInt(), AL10.AL_ROLLOFF_FACTOR, rollOffFactor);
    }

    /**
     * <p>setVolume.</p>
     *
     * @param volume a float.
     */
    @MainThreadOnly
    public void setVolume(float volume) {
        requireFiniteNonNegative(volume, "Audio gain");
        AL10.alSourcef(this.getAlSourceInt(), AL10.AL_GAIN, volume);
        this.volume = volume;
    }

    static void requireFiniteNonNegative(float value, String property) {
        if (!Float.isFinite(value) || value < 0) {
            throw new IllegalArgumentException(property + " must be finite and nonnegative, got " + value);
        }
    }

    static void requireFiniteVector(Vector3f vector, String property) {
        if (vector == null || !vector.isFinite()) {
            throw new IllegalArgumentException(property + " must contain three finite coordinates");
        }
    }

    /**
     * <p>setPitch.</p>
     *
     * @param pitch a float.
     */
    @MainThreadOnly
    public void setPitch(float pitch) {
        requireFiniteNonNegative(pitch, "Audio pitch");
        this.pitch = pitch;
        AL10.alSourcef(this.getAlSourceInt(), AL10.AL_PITCH, this.pitch);
    }

    /**
     * <p>setLooping.</p>
     *
     * @param looping a boolean.
     */
    @MainThreadOnly
    public void setLooping(boolean looping) {
        this.looping = looping;
        AL10.alSourcei(this.getAlSourceInt(), AL10.AL_LOOPING,
                this.looping ? AL_TRUE : AL10.AL_FALSE);
    }

    /** Returns a copy of the last position submitted to OpenAL. */
    public Vector3f getPosition() {
        return copySpatialVector(position);
    }

    /**
     * <p>setPosition.</p>
     *
     * @param position position
     */
    @MainThreadOnly
    public void setPosition(Vector3f position) {
        Vector3f snapshot = copySpatialVector(position);
        requireFiniteVector(snapshot, "Audio position");
        AL10.alSource3f(this.getAlSourceInt(), AL10.AL_POSITION, snapshot.x, snapshot.y, snapshot.z);
        this.position = snapshot;
    }

    /** Returns a copy of the last velocity submitted to OpenAL. */
    public Vector3f getVelocity() {
        return copySpatialVector(velocity);
    }

    /**
     * <p>setVelocity.</p>
     *
     * @param velocity velocity
     */
    @MainThreadOnly
    public void setVelocity(Vector3f velocity) {
        Vector3f snapshot = copySpatialVector(velocity);
        requireFiniteVector(snapshot, "Audio velocity");
        AL10.alSource3f(this.getAlSourceInt(), AL10.AL_VELOCITY, snapshot.x, snapshot.y, snapshot.z);
        this.velocity = snapshot;
    }

    private static Vector3f copySpatialVector(Vector3f value) {
        return value == null ? null : new Vector3f(value);
    }

    /** @return the current playback state, or {@link AL10#AL_STOPPED} after release */
    @MainThreadOnly
    public int getState() {
        if (isClosed()) {
            return AL10.AL_STOPPED;
        }
        return AL10.alGetSourcei(this.getAlSourceInt(), AL10.AL_SOURCE_STATE);
    }

    /**
     * <p>isInitial.</p>
     *
     * @return a boolean.
     */
    @SuppressWarnings("unused")
    @MainThreadOnly
    public boolean isInitial() {
        return this.getState() == AL10.AL_INITIAL;
    }

    /**
     * <p>isPlaying.</p>
     *
     * @return a boolean.
     */
    @MainThreadOnly
    public boolean isPlaying() {
        return this.getState() == AL10.AL_PLAYING;
    }

    /**
     * <p>isPaused.</p>
     *
     * @return a boolean.
     */
    @MainThreadOnly
    public boolean isPaused() {
        return this.getState() == AL10.AL_PAUSED;
    }

    /**
     * <p>isStopped.</p>
     *
     * @return a boolean.
     */
    @MainThreadOnly
    public boolean isStopped() {
        return this.getState() == AL10.AL_STOPPED;
    }

    /**
     * <p>play.</p>
     *
     * @param waveData waveData
     */
    @SuppressWarnings("unused")
    @MainThreadOnly
    public void play(WaveData waveData) {
        this.setCurrentWaveData(waveData);
        this.play();
    }

    /**
     * <p>play.</p>
     */
    @MainThreadOnly
    public void play() {
        requireAttachedWaveData();
        AL10.alSourcePlay(this.getAlSourceInt());
    }

    void requireAttachedWaveData() {
        Objects.requireNonNull(this.getCurrentWaveData(), "No wave data is attached to the source");
    }

    /**
     * <p>pause.</p>
     */
    @MainThreadOnly
    public void pause() {
        AL10.alSourcePause(this.getAlSourceInt());
    }

    /**
     * <p>stop.</p>
     */
    @MainThreadOnly
    public void stop() {
        AL10.alSourceStop(this.getAlSourceInt());
    }

    boolean isClosed() {
        return this.getAlSourceInt() == -1;
    }

    /**
     * {@inheritDoc}
     * Drops the attached wave and completion event after deleting the native source.
     *
     * @throws IllegalStateException if an open source is closed outside its OpenAL context
     */
    @MainThreadOnly
    @Override
    public void close() {
        if (!isClosed()) {
            requireCurrentContext();
            this.stop();
            AL10.alDeleteSources(getAlSourceInt());
            this.setAlSourceInt(-1);
            this.currentWaveData = null;
            this.playOverEvent = null;
        }
    }
}
