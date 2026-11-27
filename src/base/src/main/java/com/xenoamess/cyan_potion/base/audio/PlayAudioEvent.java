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

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.xenoamess.commons.main_thread_only.MainThreadOnly;
import com.xenoamess.cyan_potion.base.GameManager;
import com.xenoamess.cyan_potion.base.events.EmptyEvent;
import com.xenoamess.cyan_potion.base.events.Event;
import com.xenoamess.cyan_potion.base.events.MainThreadEvent;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.ToString;
import org.joml.Vector3f;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Objects;
import java.util.Set;

/**
 * it is a little complex.
 * if this.source==null, then will get a source from AudioManager.
 * if this.waveData==null, then will use source.getCurrentWaveData() as waveData
 *
 * @author XenoAmess
 * @version 0.162.3
 */
@Data
public class PlayAudioEvent implements MainThreadEvent {
    @JsonIgnore
    private static final transient Logger LOGGER =
            LoggerFactory.getLogger(PlayAudioEvent.class);

    private static class EmptyPlayAudioEvent extends PlayAudioEvent implements EmptyEvent {
        EmptyPlayAudioEvent() {
            super(null, null, null, null);
        }

        @Override
        public Set<Event> apply(GameManager gameManager) {
            return null;
        }
    }

    /**
     * use this instead of null for safety.
     *
     * @see EmptyEvent
     */
    public static final PlayAudioEvent EMPTY = new PlayAudioEvent.EmptyPlayAudioEvent();

    @EqualsAndHashCode.Exclude
    @ToString.Exclude
    private AudioManager audioManager;
    /**
     * the WaveData that will be played.
     * if this.waveData==null then will play this.source.waveData instead.
     */
    private final WaveData waveData;
    /**
     * source.
     * A null source borrows a temporary source and binds the requested audio.
     */
    private final Source source;

    private float volume;
    private float pitch;
    private Vector3f position;
    private Vector3f velocity;
    private boolean relative;
    private float rollOffFactor;
    private boolean looping;

    /**
     * an event that will be inserted into the eventList (by source)
     * when this WaveData is played over.
     *
     * @see Source#playOverEvent
     */
    private Event playOverEvent;

    /** Stores a copy of the configured position for playback. */
    public void setPosition(Vector3f position) {
        this.position = position == null ? null : new Vector3f(position);
    }

    /** Stores a copy of the configured velocity for playback. */
    public void setVelocity(Vector3f velocity) {
        this.velocity = velocity == null ? null : new Vector3f(velocity);
    }

    /**
     * <p>Constructor for Source.</p>
     */
    public void init() {
        if (getSource() == null) {
            this.setVolume(1);
            this.setPitch(1);
            this.setPosition(new Vector3f(0, 0, 0));
            this.setVelocity(new Vector3f(0, 0, 0));
            this.setRelative(true);
            this.setRollOffFactor(0.0f);
            this.setLooping(false);
        } else {
            this.setVolume(source.getVolume());
            this.setPitch(source.getPitch());
            this.setPosition(source.getPosition());
            this.setVelocity(source.getVelocity());
            this.setRelative(source.isRelative());
            this.setRollOffFactor(source.getRollOffFactor());
            this.setLooping(source.isLooping());
        }
    }


    /**
     * <p>Constructor for PlayAudioEvent.</p>
     *
     * @param audioManager a {@link com.xenoamess.cyan_potion.base.audio.AudioManager} object.
     * @param waveData     a {@link com.xenoamess.cyan_potion.base.audio.WaveData} object.
     */
    public PlayAudioEvent(AudioManager audioManager, WaveData waveData) {
        this(audioManager, waveData, null);
    }

    /**
     * <p>Constructor for PlayAudioEvent.</p>
     *
     * @param audioManager  a {@link com.xenoamess.cyan_potion.base.audio.AudioManager} object.
     * @param waveData      a {@link com.xenoamess.cyan_potion.base.audio.WaveData} object.
     * @param playOverEvent a {@link com.xenoamess.cyan_potion.base.events.Event} object.
     */
    public PlayAudioEvent(AudioManager audioManager, WaveData waveData, Event playOverEvent) {
        this(audioManager, null, waveData, playOverEvent);
    }

    /**
     * <p>Constructor for PlayAudioEvent.</p>
     *
     * @param audioManager  a {@link com.xenoamess.cyan_potion.base.audio.AudioManager} object.
     * @param source        a {@link com.xenoamess.cyan_potion.base.audio.Source} object.
     * @param playOverEvent a {@link com.xenoamess.cyan_potion.base.events.Event} object.
     */
    public PlayAudioEvent(AudioManager audioManager, Source source, Event playOverEvent) {
        this(audioManager, source, null, playOverEvent);
    }

    /**
     * <p>Constructor for PlayAudioEvent.</p>
     *
     * @param audioManager  a {@link com.xenoamess.cyan_potion.base.audio.AudioManager} object.
     * @param source        a {@link com.xenoamess.cyan_potion.base.audio.Source} object.
     * @param waveData      a {@link com.xenoamess.cyan_potion.base.audio.WaveData} object.
     * @param playOverEvent a {@link com.xenoamess.cyan_potion.base.events.Event} object.
     */
    public PlayAudioEvent(AudioManager audioManager, Source source, WaveData waveData, Event playOverEvent) {
        this.setAudioManager(audioManager);
        this.source = source;
        this.waveData = waveData;
        this.setPlayOverEvent(playOverEvent);
        this.init();
    }

    /**
     * {@inheritDoc}
     */
    @Override
    @MainThreadOnly
    public Set<Event> apply(GameManager gameManager) {
        if (gameManager.getDataCenter().getGameSettings().isDebug()) {
            LOGGER.debug("{}", this);
        }
        float volume = this.getVolume();
        Source.requireFiniteNonNegative(volume, "Audio gain");
        Source.requireFiniteNonNegative(this.getPitch(), "Audio pitch");
        Source.requireFiniteNonNegative(this.getRollOffFactor(), "Audio rolloff factor");
        Source.requireFiniteVector(this.getPosition(), "Audio position");
        Source.requireFiniteVector(this.getVelocity(), "Audio velocity");

        AudioManager manager = getAudioManager();
        if (manager == null) {
            startPlayback(null, volume);
        } else {
            manager.runWithOpenAlContext(() -> startPlayback(manager, volume));
        }
        return null;
    }

    private void startPlayback(AudioManager manager, float volume) {
        Source usedSource = this.getSource();
        if (usedSource == null) {
            WaveData requested = Objects.requireNonNull(this.waveData, "No wave data is attached to the source");
            usedSource = Objects.requireNonNull(manager, "A playback manager is required to borrow a source")
                    .useSource(requested);
        } else {
            if (usedSource.isClosed()) {
                throw new IllegalStateException("Cannot play audio on a closed source");
            }
            usedSource.requireCurrentContext();
            if (this.waveData != null) {
                usedSource.setCurrentWaveData(this.waveData);
            } else {
                usedSource.requireAttachedWaveData();
            }
        }

        usedSource.setVolume(volume);
        usedSource.setPitch(this.getPitch());
        usedSource.setPosition(this.getPosition());
        usedSource.setVelocity(this.getVelocity());
        usedSource.setRelative(this.isRelative());
        usedSource.setRollOffFactor(this.getRollOffFactor());
        usedSource.setLooping(this.isLooping());
        usedSource.setPlayOverEvent(this.getPlayOverEvent());
        usedSource.play();
    }
}
