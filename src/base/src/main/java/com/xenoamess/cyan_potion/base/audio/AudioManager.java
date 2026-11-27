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
import com.xenoamess.cyan_potion.base.SubManager;
import com.xenoamess.cyan_potion.base.events.Event;
import lombok.AccessLevel;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.Setter;
import lombok.ToString;
import org.joml.Vector3f;
import org.lwjgl.openal.AL;
import org.lwjgl.openal.AL10;
import org.lwjgl.openal.ALCapabilities;
import org.lwjgl.openal.ALC;
import org.lwjgl.openal.ALC10;
import org.lwjgl.openal.ALCCapabilities;
import org.lwjgl.system.MemoryUtil;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.ByteBuffer;
import java.nio.IntBuffer;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

import static org.lwjgl.openal.ALC10.alcCloseDevice;
import static org.lwjgl.openal.ALC10.alcDestroyContext;
import static org.lwjgl.openal.ALC10.alcGetContextsDevice;
import static org.lwjgl.openal.ALC10.alcGetCurrentContext;
import static org.lwjgl.openal.ALC10.alcMakeContextCurrent;
import static org.lwjgl.openal.ALC10.alcOpenDevice;
import static org.lwjgl.openal.EXTThreadLocalContext.alcGetThreadContext;
import static org.lwjgl.openal.EXTThreadLocalContext.alcSetThreadContext;

/**
 * AudioManager class.
 * Audios Manager is manager class of some SE audio.
 *
 * @author XenoAmess
 * @version 0.162.3
 * @see #useSource()
 * @see #useSource(WaveData)
 */
@EqualsAndHashCode(callSuper = true)
@ToString
public class AudioManager extends SubManager {
    @JsonIgnore
    private static final transient Logger LOGGER =
            LoggerFactory.getLogger(AudioManager.class);
    /**
     * Initial used Source s' num.
     */
    public static final int INITIAL_TEMP_SOURCES_NUM = 128;

    /**
     * Well sometimes we just want to map some sources to some name and get them by name and reuse them.
     * For example we can cache a "BGM" and a specific Source object into this map,
     * Then use "BGM" to get this Source.
     * It is really quite boring and can be done in a more elegant way.
     * So I'm just wondering if we shall delete it?
     */
    @Getter(AccessLevel.PRIVATE)
    private final Map<String, Source> specialSources = new ConcurrentHashMap<>();

    // Track object identity because closing a Source changes its OpenAL name and hash code.
    @Getter(AccessLevel.PRIVATE)
    private final Set<Source> unusedSources = Collections.newSetFromMap(new IdentityHashMap<>());
    @Getter(AccessLevel.PRIVATE)
    private final Set<Source> usedSources = Collections.newSetFromMap(new IdentityHashMap<>());

    @Getter
    @Setter
    private long openalDevice = -1L;
    @Getter
    @Setter
    private long openalContext = -1L;

    @EqualsAndHashCode.Exclude
    @ToString.Exclude
    private ALCCapabilities deviceCapabilities;
    @EqualsAndHashCode.Exclude
    @ToString.Exclude
    private ALCapabilities audioCapabilities;

    /**
     * Position of the listener.
     */
    private Vector3f listenerPosition = null;


    /**
     * Velocity of the listener.
     */
    private Vector3f listenerVelocity = null;

    /**
     * <p>Constructor for AudioManager.</p>
     *
     * @param gameManager gameManager
     */
    public AudioManager(GameManager gameManager) {
        super(gameManager);
    }

    /**
     * <p>init.</p>
     */
    @Override
    @MainThreadOnly
    public synchronized void init() {
        this.close();
        ensureOpenAlLibrary();

        ALCCapabilities previousDevice = ALC.getCapabilities();
        long previousThreadContext = previousDevice.ALC_EXT_thread_local_context
                ? alcGetThreadContext() : MemoryUtil.NULL;
        ALCapabilities previousThreadAudio = previousThreadContext == MemoryUtil.NULL ? null : AL.getCapabilities();
        Vector3f previousListenerPosition = listenerPosition;
        Vector3f previousListenerVelocity = listenerVelocity;
        try {
            initializeDevice();
        } catch (RuntimeException | Error failure) {
            suppressCleanupFailure(failure, this::close);
            suppressCleanupFailure(failure, () -> {
                ALC.setCapabilities(previousDevice);
                if (previousThreadContext != MemoryUtil.NULL) {
                    restoreThreadContext(previousThreadContext, previousThreadAudio);
                }
            });
            listenerPosition = previousListenerPosition;
            listenerVelocity = previousListenerVelocity;
            throw failure;
        }
    }

    private void initializeDevice() {
        this.setOpenalDevice(alcOpenDevice((ByteBuffer) null));
        if (this.getOpenalDevice() == MemoryUtil.NULL) {
            throw new IllegalStateException("Failed to open the default " +
                    "device.");
        }
        deviceCapabilities = ALC.createCapabilities(this.getOpenalDevice());
        this.setOpenalContext(ALC10.alcCreateContext(this.getOpenalDevice(),
                (IntBuffer) null));
        if (this.getOpenalContext() == MemoryUtil.NULL || !alcSetThreadContext(this.getOpenalContext())) {
            throw new IllegalStateException("Failed to activate the OpenAL context");
        }
        audioCapabilities = AL.createCapabilities(deviceCapabilities);
        this.setListenerPosition(new Vector3f(0, 0, 0));
        this.setListenerVelocity(new Vector3f(0, 0, 0));

        for (int i = 0; i < INITIAL_TEMP_SOURCES_NUM; i++) {
            try {
                getUnusedSources().add(new Source());
            } catch (Source.SourceLimitException exhausted) {
                LOGGER.debug("OpenAL initialized with {} temporary sources", getUnusedSources().size());
                break;
            }
        }
    }

    private static void suppressCleanupFailure(Throwable failure, Runnable cleanup) {
        try {
            cleanup.run();
        } catch (RuntimeException | Error cleanupFailure) {
            if (cleanupFailure != failure) {
                failure.addSuppressed(cleanupFailure);
            }
        }
    }

    private static void ensureOpenAlLibrary() {
        synchronized (ALC.class) {
            try {
                ALC.getFunctionProvider();
            } catch (IllegalStateException uninitialized) {
                ALC.create();
            }
        }
    }

    /**
     * <p>update.</p>
     */
    @Override
    public void update() {
        this.gc();
    }

    /**
     * {@inheritDoc}
     */
    @Override
    @MainThreadOnly
    public synchronized void close() {
        List<WaveData> ownedBuffers = List.of();
        try {
            ownedBuffers = buffersOnDevice(getOpenalDevice());
            closeSources();
            for (WaveData buffer : ownedBuffers) {
                try {
                    buffer.close();
                } catch (RuntimeException failure) {
                    LOGGER.error("Error closing OpenAL buffer {}", buffer.getAlBufferInt(), failure);
                }
            }
        } finally {
            long context = getOpenalContext();
            long device = getOpenalDevice();
            long currentContext = isOpenAlHandle(context) || isOpenAlHandle(device)
                    ? alcGetCurrentContext() : MemoryUtil.NULL;
            setOpenalContext(-1);
            setOpenalDevice(-1);
            deviceCapabilities = null;
            audioCapabilities = null;
            try {
                if (isOpenAlHandle(context)) {
                    if (currentContext == context) {
                        if (ALC.getCapabilities().ALC_EXT_thread_local_context && alcGetThreadContext() == context) {
                            alcSetThreadContext(MemoryUtil.NULL);
                            AL.setCurrentThread(null);
                        }
                        if (alcGetCurrentContext() == context) {
                            alcMakeContextCurrent(MemoryUtil.NULL);
                            AL.setCurrentProcess(null);
                        }
                    }
                    alcDestroyContext(context);
                }
            } finally {
                if (isOpenAlHandle(device)) {
                    try {
                        if (alcCloseDevice(device)) {
                            for (WaveData buffer : ownedBuffers) {
                                buffer.discardBufferAfterDeviceClose(device);
                            }
                        }
                    } finally {
                        if (currentContext == context || currentContext == MemoryUtil.NULL) {
                            long remainingContext = alcGetCurrentContext();
                            if (remainingContext == MemoryUtil.NULL) {
                                ALC.setCapabilities(null);
                            } else {
                                ALC.createCapabilities(alcGetContextsDevice(remainingContext));
                            }
                        }
                    }
                }
            }
        }
    }

    private List<WaveData> buffersOnDevice(long device) {
        GameManager gameManager = getGameManager();
        if (!isOpenAlHandle(device) || gameManager == null) {
            return List.of();
        }
        List<WaveData> buffers = new ArrayList<>();
        for (var resource : gameManager.getResourceManager().getInMemoryResources()) {
            if (resource instanceof WaveData buffer && buffer.belongsToDevice(device)) {
                buffers.add(buffer);
            }
        }
        return buffers;
    }

    /** Releases managed sources while their context is current, before the game closes audio buffers. */
    @MainThreadOnly
    public synchronized void closeSources() {
        if (getUsedSources().isEmpty() && getUnusedSources().isEmpty() && getSpecialSources().isEmpty()) {
            return;
        }
        runWithOpenAlContext(() -> {
            closeSources(getUsedSources());
            closeSources(getUnusedSources());
            closeSources(getSpecialSources().values());
        });
    }

    @MainThreadOnly
    void runWithOpenAlContext(Runnable action) {
        long context = getOpenalContext();
        if (!isOpenAlHandle(context) || alcGetCurrentContext() == context) {
            action.run();
            return;
        }

        ALCCapabilities previousDevice = ALC.getCapabilities();
        long previousThreadContext = previousDevice.ALC_EXT_thread_local_context
                ? alcGetThreadContext() : MemoryUtil.NULL;
        ALCapabilities previousThreadAudio = previousThreadContext == MemoryUtil.NULL ? null : AL.getCapabilities();
        try {
            if (deviceCapabilities == null) {
                deviceCapabilities = ALC.createCapabilities(alcGetContextsDevice(context));
            } else {
                ALC.setCapabilities(deviceCapabilities);
            }
            if (!deviceCapabilities.ALC_EXT_thread_local_context || !alcSetThreadContext(context)) {
                throw new IllegalStateException("Failed to activate the audio manager's OpenAL context");
            }
            try {
                if (audioCapabilities == null) {
                    audioCapabilities = AL.createCapabilities(deviceCapabilities);
                } else {
                    AL.setCurrentThread(audioCapabilities);
                }
                action.run();
            } finally {
                restoreThreadContext(previousThreadContext, previousThreadAudio);
            }
        } finally {
            ALC.setCapabilities(previousDevice);
        }
    }

    private static void restoreThreadContext(long context, ALCapabilities capabilities) {
        if (!alcSetThreadContext(context)) {
            throw new IllegalStateException("Failed to restore the previous OpenAL context");
        }
        AL.setCurrentThread(capabilities);
    }

    private static boolean isOpenAlHandle(long handle) {
        return handle != -1 && handle != MemoryUtil.NULL;
    }

    private static void closeSources(Collection<Source> sources) {
        for (Source source : sources) {
            try {
                source.close();
            } catch (RuntimeException failure) {
                LOGGER.error("Error closing OpenAL source {}", source.getAlSourceInt(), failure);
            }
        }
        sources.clear();
    }

    /**
     * since gc must not happened in solveEvents(), so it is safe to do eventListAdd().
     * (now we can even do eventListAdd() in solveEvents() so this tip can be just ignored)
     */
    public synchronized void gc() {
        if (!getUsedSources().isEmpty()) {
            runWithOpenAlContext(this::recycleSources);
        }
    }

    private void recycleSources() {
        Iterator<Source> sources = getUsedSources().iterator();
        while (sources.hasNext()) {
            Source source = sources.next();
            if (source.isClosed()) {
                sources.remove();
                continue;
            }
            int state = source.getState();
            if (state == AL10.AL_INITIAL || state == AL10.AL_STOPPED) {
                Event completion = state == AL10.AL_STOPPED ? source.getPlayOverEvent() : null;
                source.detachWaveData();
                source.setPlayOverEvent(null);
                sources.remove();
                getUnusedSources().add(source);
                this.getGameManager().eventListAdd(completion);
            } else if (state == AL10.AL_PLAYING || state == AL10.AL_PAUSED) {
                WaveData waveData = source.getCurrentWaveData();
                if (waveData != null) {
                    waveData.setLastUsedFrameIndex(this.getGameManager().getNowFrameIndex());
                }
            }
        }
    }

    /**
     * Get an unused source, and then delete it from unused sources,
     * then add it to used sources, clean it, then return it.
     * <p>
     * Notice that Sources in AudioManager are auto-managed, and will be re-used when it stop playing,
     * so please never try to hold any reference to the returned Source.
     * <p>
     * Notice that please play the Source get from the function immediately,(before the next gc()),
     * or it might be reused.
     * <p>
     * When you want to run some sound effect(short, not looping), then use this.
     * When you want a full control of the source, then you shall create Source by your own.
     *
     * @return the source that we will use.
     * @throws IllegalStateException if this manager owns an OpenAL context that is not current
     */
    @MainThreadOnly
    public synchronized Source useSource() {
        long context = getOpenalContext();
        if (isOpenAlHandle(context) && alcGetCurrentContext() != context) {
            throw new IllegalStateException("Borrow audio sources with the audio manager's OpenAL context current");
        }
        Source source = takeUnusedSource();
        if (source == null) {
            this.gc();
            source = takeUnusedSource();
        }
        if (source == null) {
            source = new Source();
            LOGGER.debug("Audio source exhausted! Current num : {}",
                    this.getUsedSources().size());
        }
        getUsedSources().add(source);
        return source;
    }

    private Source takeUnusedSource() {
        Iterator<Source> sources = getUnusedSources().iterator();
        while (sources.hasNext()) {
            Source source = sources.next();
            if (source.isClosed()) {
                sources.remove();
                continue;
            }
            source.clean();
            sources.remove();
            return source;
        }
        return null;
    }


    /**
     * Get an unused source, and then delete it from unused sources,
     * then add it to used sources, clean it, then return it.
     * <p>
     * Notice that Sources in AudioManager are auto-managed, and will be re-used when it stop playing,
     * so please never try to hold any reference to the returned Source.
     * <p>
     * Notice that please play the Source get from the function immediately,(before the next gc()),
     * or it might be reused.
     * <p>
     * When you want to run some sound effect(short, not looping), then use this.
     * When you want a full control of the source, then you shall create Source by your own.
     *
     * The pool releases the reservation if loading or binding fails.
     *
     * @param waveData the WaveData you wanna play in this source.
     * @return the source that we will use.
     * @throws IllegalStateException if this manager owns an OpenAL context that is not current
     *                               or if the requested audio cannot be bound
     */
    @MainThreadOnly
    public synchronized Source useSource(WaveData waveData) {
        Source source = this.useSource();
        try {
            source.setCurrentWaveData(waveData);
            return source;
        } catch (RuntimeException | Error failure) {
            if (getUsedSources().remove(source) && !source.isClosed()) {
                getUnusedSources().add(source);
            }
            throw failure;
        }
    }

    /**
     * please just use playWaveData(WaveData waveData) instead.
     * ----------
     * Get an unused source, and then delete it from unused sources,
     * then add it to used sources, clean it, then play it, then return it.
     * <p>
     * Notice that Sources in AudioManager are auto-managed, and will be re-used when it stop playing,
     * so please never try to hold any reference to the returned Source.
     * <p>
     * Notice that please play the Source get from the function immediately,(before the next gc()),
     * or it might be reused.
     * <p>
     * When you want to run some sound effect(short, not looping), then use this.
     * When you want a full control of the source, then you shall create Source by your own.
     *
     * @param waveData the WaveData you wanna play.
     * @return the source that we will use.
     * @deprecated
     */
    @MainThreadOnly
    @Deprecated
    public synchronized Source playSource(WaveData waveData) {
        return this.playSource(waveData, null);
    }

    /**
     * please just use playWaveData(WaveData waveData, Event playOverEvent) instead.
     * ----------
     * Get an unused source, and then delete it from unused sources,
     * then add it to used sources, clean it, then play it, then return it.
     * <p>
     * Notice that Sources in AudioManager are auto-managed, and will be re-used when it stop playing,
     * so please never try to hold any reference to the returned Source.
     * <p>
     * Notice that please play the Source get from the function immediately,(before the next gc()),
     * or it might be reused.
     * <p>
     * When you want to run some sound effect(short, not looping), then use this.
     * When you want a full control of the source, then you shall create Source by your own.
     *
     * @param waveData      the WaveData you wanna play.
     * @param playOverEvent the event that will invoke after the waveData played.
     * @return the source that we will use.
     * @deprecated
     */
    @MainThreadOnly
    @Deprecated
    public synchronized Source playSource(WaveData waveData, Event playOverEvent) {
        Source source = this.useSource(waveData);
        source.setPlayOverEvent(playOverEvent);
        source.play();
        return source;
    }

    /**
     * <p>playWaveData.</p>
     *
     * @param waveData the WaveData you wanna play.
     */
    public void playWaveData(WaveData waveData) {
        this.playWaveData(waveData, null);
    }

    /**
     * <p>playWaveData.</p>
     *
     * @param waveData      the WaveData you wanna play.
     * @param playOverEvent the event that will invoke after the waveData played.
     */
    public void playWaveData(WaveData waveData, Event playOverEvent) {
        this.play(this.generatePlayAudioEvent(waveData, playOverEvent));
    }

    /**
     * <p>generatePlayAudioEvent.</p>
     *
     * @param waveData the WaveData you wanna play.
     * @return the generated {@link com.xenoamess.cyan_potion.base.audio.PlayAudioEvent} object.
     */
    @SuppressWarnings("unused")
    public PlayAudioEvent generatePlayAudioEvent(WaveData waveData) {
        return this.generatePlayAudioEvent(waveData, null);
    }

    /**
     * <p>generatePlayAudioEvent.</p>
     *
     * @param waveData      the WaveData you wanna play.
     * @param playOverEvent the event that will invoke after the waveData played.
     * @return the generated {@link com.xenoamess.cyan_potion.base.audio.PlayAudioEvent} object.
     */
    public PlayAudioEvent generatePlayAudioEvent(WaveData waveData, Event playOverEvent) {
        return new PlayAudioEvent(this, waveData, playOverEvent);
    }

    /**
     * <p>generatePlayAudioEvent.</p>
     *
     * @param waveDatas the WaveData List you wanna play, one by one
     * @return the generated {@link com.xenoamess.cyan_potion.base.audio.PlayAudioEvent} object.
     */
    @SuppressWarnings("unused")
    public PlayAudioEvent generatePlayAudioEvent(List<WaveData> waveDatas) {
        if (waveDatas == null || waveDatas.isEmpty()) {
            return null;
        }
        WaveData[] waveDatasArray = new WaveData[waveDatas.size()];
        waveDatas.toArray(waveDatasArray);
        PlayAudioEvent playAudioEvent = null;
        for (int i = waveDatasArray.length - 1; i >= 0; i--) {
            playAudioEvent = new PlayAudioEvent(this, waveDatasArray[i], playAudioEvent);
        }
        return playAudioEvent;
    }

    /**
     * add the playAudioEvent to eventList.
     * (It will play itself when apply().
     *
     * @param playAudioEvent a {@link com.xenoamess.cyan_potion.base.audio.PlayAudioEvent} object.
     */
    public void play(PlayAudioEvent playAudioEvent) {
        this.getGameManager().eventListAdd(playAudioEvent);
    }


    /**
     * pause all playing sources.
     */
    @SuppressWarnings("unused")
    @MainThreadOnly
    public synchronized void pauseAll() {
        forEachOpenUsedSource(source -> {
            if (source.isPlaying()) {
                source.pause();
            }
        });
    }

    /**
     * resume all paused sources.
     */
    @SuppressWarnings("unused")
    @MainThreadOnly
    public synchronized void resumeAll() {
        forEachOpenUsedSource(source -> {
            if (source.isPaused()) {
                source.play();
            }
        });
    }

    /**
     * stop all sources.
     */
    @SuppressWarnings("unused")
    @MainThreadOnly
    public synchronized void stopAll() {
        forEachOpenUsedSource(Source::stop);
    }

    private void forEachOpenUsedSource(Consumer<Source> action) {
        if (getUsedSources().isEmpty()) {
            return;
        }
        runWithOpenAlContext(() -> {
            for (Source source : getUsedSources()) {
                if (!source.isClosed()) {
                    action.accept(source);
                }
            }
        });
    }

    /** @return a copy of the configured listener position, or null if unset */
    public Vector3f getListenerPosition() {
        Vector3f position = listenerPosition;
        return position == null ? null : new Vector3f(position);
    }

    /** @return a copy of the configured listener velocity, or null if unset */
    public Vector3f getListenerVelocity() {
        Vector3f velocity = listenerVelocity;
        return velocity == null ? null : new Vector3f(velocity);
    }

    /**
     * <p>Setter for the field <code>listenerPosition</code>.</p>
     *
     * @param listenerPosition listenerPosition
     * @throws IllegalArgumentException if any component is nonfinite
     */
    @MainThreadOnly
    public void setListenerPosition(Vector3f listenerPosition) {
        Vector3f position = new Vector3f(listenerPosition);
        Source.requireFiniteVector(position, "Audio listener position");
        runWithOpenAlContext(() -> AL10.alListener3f(AL10.AL_POSITION, position.x, position.y, position.z));
        this.listenerPosition = position;
    }

    /**
     * <p>Setter for the field <code>listenerVelocity</code>.</p>
     *
     * @param listenerVelocity listenerVelocity
     * @throws IllegalArgumentException if any component is nonfinite
     */
    @MainThreadOnly
    public void setListenerVelocity(Vector3f listenerVelocity) {
        Vector3f velocity = new Vector3f(listenerVelocity);
        Source.requireFiniteVector(velocity, "Audio listener velocity");
        runWithOpenAlContext(() -> AL10.alListener3f(AL10.AL_VELOCITY, velocity.x, velocity.y, velocity.z));
        this.listenerVelocity = velocity;
    }
}
