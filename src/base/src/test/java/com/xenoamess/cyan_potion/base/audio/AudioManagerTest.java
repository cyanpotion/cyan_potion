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

import com.xenoamess.cyan_potion.base.GameManager;
import com.xenoamess.cyan_potion.base.events.Event;
import com.xenoamess.cyan_potion.base.memory.ResourceInfo;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.junit.jupiter.api.io.TempDir;
import org.lwjgl.openal.AL;
import org.lwjgl.openal.AL10;
import org.lwjgl.openal.ALC;
import org.lwjgl.openal.ALC10;
import org.lwjgl.openal.SOFTLoopback;
import org.lwjgl.system.MemoryStack;

import java.nio.ByteBuffer;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Unit tests for AudioManager and audio-related classes.
 *
 * @author XenoAmess
 * @version 0.167.4
 */
public class AudioManagerTest {

    @Test
    public void testSourceCreation() {
        // Test that Source class exists and can be referenced
        assertNotNull(Source.class);
    }

    @Test
    public void testWaveDataCreation() {
        // Test that WaveData class exists and can be referenced
        assertNotNull(WaveData.class);
    }

    @Test
    public void testPlayAudioEventCreation() {
        // Test that PlayAudioEvent class exists
        assertNotNull(PlayAudioEvent.class);
    }

    @Test
    public void testAudioManagerClassExists() {
        // Test that AudioManager class exists
        assertNotNull(AudioManager.class);
    }

    @Test
    public void testSourceMethodsExist() {
        // Test that Source has the expected methods
        try {
            Source.class.getMethod("getState");
            Source.class.getMethod("isPlaying");
            Source.class.getMethod("isPaused");
            Source.class.getMethod("isStopped");
            Source.class.getMethod("play");
            Source.class.getMethod("pause");
            Source.class.getMethod("stop");
            Source.class.getMethod("setVolume", float.class);
            Source.class.getMethod("setPitch", float.class);
            Source.class.getMethod("setLooping", boolean.class);
        } catch (NoSuchMethodException e) {
            fail("Source should have standard audio methods: " + e.getMessage());
        }
    }

    @Test
    public void testSourceCloseable() {
        // Source should implement Closeable
        assertTrue(java.io.Closeable.class.isAssignableFrom(Source.class));
    }

    @Test
    @EnabledIfEnvironmentVariable(named = "CYAN_POTION_NATIVE_AUDIO_TESTS", matches = "true")
    void recyclesSourcesAndDetachesTheirBuffers(@TempDir Path directory) {
        long device = SOFTLoopback.alcLoopbackOpenDeviceSOFT((ByteBuffer) null);
        assertNotEquals(0L, device);
        try (MemoryStack stack = MemoryStack.stackPush()) {
            var deviceCapabilities = ALC.createCapabilities(device);
            long context = ALC10.alcCreateContext(device, stack.ints(
                    SOFTLoopback.ALC_FORMAT_CHANNELS_SOFT, SOFTLoopback.ALC_STEREO_SOFT,
                    SOFTLoopback.ALC_FORMAT_TYPE_SOFT, SOFTLoopback.ALC_SHORT_SOFT,
                    ALC10.ALC_FREQUENCY, 48000, 0));
            assertNotEquals(0L, context);
            try {
                assertTrue(ALC10.alcMakeContextCurrent(context));
                AL.createCapabilities(deviceCapabilities);
                checkSourceRecycling(directory, stack);
            } finally {
                ALC10.alcMakeContextCurrent(0L);
                AL.setCurrentProcess(null);
                ALC10.alcDestroyContext(context);
            }
        } finally {
            boolean closed = ALC10.alcCloseDevice(device);
            ALC.setCapabilities(null);
            assertTrue(closed);
        }
    }

    private void checkSourceRecycling(Path directory, MemoryStack stack) {
        List<Event> completions = new ArrayList<>();
        GameManager game = new GameManager() {
            @Override
            public void eventListAdd(Event event) {
                if (event != null) {
                    completions.add(event);
                }
            }
        };
        AudioManager audio = game.getAudioManager();
        Event completion = ignored -> null;
        var resources = game.getResourceManager();
        WaveData waveData = resources.fetchResource(WaveData.class, ResourceInfo.of(WaveData.class,
                WaveData.STRING_MUSIC, directory.resolve("clip.wav").toUri().toString()));
        waveData.bake(stack.shorts((short) 300, (short) 400), AL10.AL_FORMAT_MONO16, 48000);
        int buffer = waveData.getAlBufferInt();
        try (Source source = audio.useSource()) {
            source.setPlayOverEvent(completion);
            assertTrue(source.isInitial());
            audio.gc();
            assertTrue(completions.isEmpty());
            assertNull(source.getPlayOverEvent());

            assertSame(source, audio.useSource(waveData));
            source.setPlayOverEvent(completion);
            source.play();
            assertTrue(source.isPlaying());
            audio.pauseAll();
            assertTrue(source.isPaused());
            waveData.setLastUsedFrameIndex(Long.MIN_VALUE);
            audio.gc();
            assertEquals(game.getNowFrameIndex(), waveData.getLastUsedFrameIndex());
            assertTrue(completions.isEmpty());
            audio.resumeAll();
            assertTrue(source.isPlaying());
            assertEquals(buffer, AL10.alGetSourcei(source.getAlSourceInt(), AL10.AL_BUFFER));
            assertEquals(AL10.AL_NO_ERROR, AL10.alGetError());

            audio.stopAll();
            audio.gc();
            assertEquals(0, AL10.alGetSourcei(source.getAlSourceInt(), AL10.AL_BUFFER));
            assertNull(source.getCurrentWaveData());
            assertNull(source.getPlayOverEvent());
            assertEquals(List.of(completion), completions);

            waveData.close();
            assertFalse(AL10.alIsBuffer(buffer));
            assertEquals(AL10.AL_NO_ERROR, AL10.alGetError());

            assertSame(source, audio.useSource());
            source.setPlayOverEvent(completion);
            assertTrue(source.isInitial());
            audio.gc();
            assertEquals(List.of(completion), completions);
        } finally {
            waveData.close();
            game.getScheduledExecutorService().shutdownNow();
        }
    }
}
