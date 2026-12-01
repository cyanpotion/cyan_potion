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
import com.xenoamess.cyan_potion.base.GameWindow;
import com.xenoamess.cyan_potion.base.events.Event;
import com.xenoamess.cyan_potion.base.memory.ResourceInfo;
import com.xenoamess.cyan_potion.base.setting_file.GameSettings;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.junit.jupiter.api.io.TempDir;
import org.lwjgl.openal.AL;
import org.lwjgl.openal.AL10;
import org.lwjgl.openal.ALC;
import org.lwjgl.openal.ALC10;
import org.lwjgl.openal.EXTThreadLocalContext;
import org.lwjgl.openal.SOFTLoopback;
import org.lwjgl.system.MemoryStack;

import javax.sound.sampled.AudioFileFormat;
import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioInputStream;
import javax.sound.sampled.AudioSystem;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;
import java.util.function.IntConsumer;
import java.util.function.LongSupplier;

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
    void playlistUsesTheTracksPresentAtTheSnapshot(@TempDir Path directory) {
        try (var game = new GameManager()) {
            AudioManager audio = game.getAudioManager();
            WaveData first = lookupWave(game, directory.resolve("first"));
            WaveData second = lookupWave(game, directory.resolve("second"));

            assertAll(
                    () -> {
                        PlayAudioEvent event = snapshotChangedPlaylist(audio, List.of(first), clips -> clips.add(second));
                        assertSame(first, event.getWaveData());
                        var next = assertInstanceOf(PlayAudioEvent.class, event.getPlayOverEvent());
                        assertSame(second, next.getWaveData());
                        assertNull(next.getPlayOverEvent());
                    },
                    () -> {
                        PlayAudioEvent event = snapshotChangedPlaylist(audio, List.of(first, second),
                                clips -> clips.remove(second));
                        assertSame(first, event.getWaveData());
                        assertNull(event.getPlayOverEvent());
                    },
                    () -> assertNull(audio.generatePlayAudioEvent(List.of())));
        }
    }

    private static PlayAudioEvent snapshotChangedPlaylist(AudioManager audio, List<WaveData> initial,
                                                          Consumer<List<WaveData>> change) {
        var copying = new CompletableFuture<Void>();
        var changed = new CompletableFuture<Void>();
        List<WaveData> playlist = new CopyOnWriteArrayList<>(initial) {
            @Override
            public <T> T[] toArray(T[] destination) {
                copying.complete(null);
                changed.orTimeout(10, TimeUnit.SECONDS).join();
                return super.toArray(destination);
            }
        };
        var writer = copying.thenRunAsync(() -> {
            change.accept(playlist);
            changed.complete(null);
        });
        PlayAudioEvent event = audio.generatePlayAudioEvent(playlist);
        writer.orTimeout(10, TimeUnit.SECONDS).join();
        return event;
    }

    @Test
    @EnabledIfEnvironmentVariable(named = "CYAN_POTION_NATIVE_AUDIO_TESTS", matches = "true")
    void recyclesSourcesAndDetachesTheirBuffers(@TempDir Path directory) throws IOException {
        withLoopback(stack -> {
            checkSourceRecycling(directory, stack);
            checkInvalidFileCanBeRetried(directory, stack);
        });
    }

    @Test
    @EnabledIfEnvironmentVariable(named = "CYAN_POTION_NATIVE_AUDIO_TESTS", matches = "true")
    void incompleteWavCanBeRetriedAfterTheCopyCompletes(@TempDir Path directory) throws IOException {
        byte[] pcm = {10, 0, 20, 0, 30, 0, 40, 0};
        var format = new AudioFormat(48_000, 16, 1, true, false);
        var output = new ByteArrayOutputStream();
        try (var samples = new AudioInputStream(new ByteArrayInputStream(pcm), format, pcm.length / Short.BYTES)) {
            assertTrue(AudioSystem.write(samples, AudioFileFormat.Type.WAVE, output) > 0);
        }
        byte[] complete = output.toByteArray();
        byte[] interrupted = Arrays.copyOf(complete, complete.length - 2 * Short.BYTES);
        Path file = Files.write(directory.resolve("copy.wav"), interrupted);

        withLoopback(ignored -> {
            try (var game = new GameManager()) {
                WaveData.PUT_WAVEDATA_LOADER_MUSIC.apply(game);
                WaveData clip = game.getResourceManager().fetchResource(WaveData.class, WaveData.STRING_MUSIC,
                        file.toUri().toString());
                assertAll(
                        () -> assertFalse(clip.load()),
                        () -> assertFalse(clip.isInMemory()),
                        () -> assertEquals(-1, clip.getAlBufferInt()),
                        () -> assertEquals(AL10.AL_NO_ERROR, AL10.alGetError()));

                Files.write(file, complete);
                Source source = game.getAudioManager().useSource(clip);
                source.play();
                assertAll(
                        () -> assertTrue(source.isPlaying()),
                        () -> assertEquals(pcm.length, AL10.alGetBufferi(clip.getAlBufferInt(), AL10.AL_SIZE)),
                        () -> assertEquals(AL10.AL_NO_ERROR, AL10.alGetError()));
            }
        });
    }

    @Test
    @EnabledIfEnvironmentVariable(named = "CYAN_POTION_NATIVE_AUDIO_TESTS", matches = "true")
    void doesNotPublishAnInvalidNativeUpload(@TempDir Path directory) throws IOException {
        withLoopback(stack -> {
            try (var game = new GameManager()) {
                var wave = lookupWave(game, directory);
                assertThrows(IllegalStateException.class,
                        () -> wave.bake(stack.bytes((byte) 1), AL10.AL_FORMAT_MONO16, 48000));
                assertEquals(-1, wave.getAlBufferInt());
                assertFalse(wave.isInMemory());
                assertEquals(0L, game.getResourceManager().getTotalMemorySize());
                assertEquals(AL10.AL_NO_ERROR, AL10.alGetError());

                wave.bake(stack.shorts((short) 1), AL10.AL_FORMAT_MONO16, 48000);
                assertTrue(AL10.alIsBuffer(wave.getAlBufferInt()));
                assertEquals(2L, game.getResourceManager().getTotalMemorySize());
            }
        });
    }

    @Test
    @EnabledIfEnvironmentVariable(named = "CYAN_POTION_NATIVE_AUDIO_TESTS", matches = "true")
    void accountsForTheUploadedSliceAndReplacesAnUnboundBuffer(@TempDir Path directory) throws IOException {
        withLoopback(stack -> {
            try (var game = new GameManager()) {
                var wave = lookupWave(game, directory);
                var pcm = stack.shorts((short) 0, (short) 1, (short) 2, (short) 3, (short) 4);
                pcm.position(1).limit(4);
                wave.bake(pcm, AL10.AL_FORMAT_MONO16, 48000);
                int old = wave.getAlBufferInt();
                int uploadedSize = AL10.alGetBufferi(old, AL10.AL_SIZE);
                long trackedSize = game.getResourceManager().getTotalMemorySize();
                wave.bake(stack.shorts((short) 1, (short) 2), AL10.AL_FORMAT_MONO16, 44100);

                assertAll(
                        () -> assertEquals(6, uploadedSize),
                        () -> assertEquals(6L, trackedSize),
                        () -> assertFalse(AL10.alIsBuffer(old)),
                        () -> assertTrue(AL10.alIsBuffer(wave.getAlBufferInt())),
                        () -> assertEquals(44100, wave.getSampleRate()),
                        () -> assertEquals(4L, game.getResourceManager().getTotalMemorySize()),
                        () -> assertEquals(AL10.AL_NO_ERROR, AL10.alGetError()));
            }
        });
    }

    @Test
    @EnabledIfEnvironmentVariable(named = "CYAN_POTION_NATIVE_AUDIO_TESTS", matches = "true")
    void preservesAnAttachedBufferWhenReplacementOrCloseFails(@TempDir Path directory) throws IOException {
        withLoopback(stack -> {
            try (var game = new GameManager(); var source = new Source()) {
                var manager = game.getResourceManager();
                var key = ResourceInfo.of(WaveData.class, WaveData.STRING_MUSIC,
                        directory.resolve("buffer.wav").toUri().toString());
                var wave = manager.fetchResource(key);
                wave.bake(stack.shorts((short) 1, (short) 2), AL10.AL_FORMAT_MONO16, 48000);
                int old = wave.getAlBufferInt();
                source.setLooping(true);
                source.play(wave);

                assertThrows(IllegalStateException.class,
                        () -> wave.bake(stack.shorts((short) 3), AL10.AL_FORMAT_MONO16, 44100));
                assertThrows(IllegalStateException.class, wave::close);
                assertFalse(manager.unregisterIfUnused(key, wave));
                assertSame(wave, manager.getResource(key));
                assertEquals(old, wave.getAlBufferInt());
                assertEquals(old, AL10.alGetSourcei(source.getAlSourceInt(), AL10.AL_BUFFER));
                assertTrue(source.isPlaying());
                assertTrue(wave.isInMemory());
                assertEquals(48000, wave.getSampleRate());
                assertEquals(4L, game.getResourceManager().getTotalMemorySize());
                assertEquals(AL10.AL_NO_ERROR, AL10.alGetError());

                source.detachWaveData();
                wave.bake(stack.shorts((short) 3), AL10.AL_FORMAT_MONO16, 44100);
                assertFalse(AL10.alIsBuffer(old));
                wave.close();
                assertTrue(manager.unregisterIfUnused(key, wave));
                assertFalse(wave.isInMemory());
                assertEquals(0L, game.getResourceManager().getTotalMemorySize());
                assertEquals(AL10.AL_NO_ERROR, AL10.alGetError());
            }
        });
    }

    @Test
    @EnabledIfEnvironmentVariable(named = "CYAN_POTION_NATIVE_AUDIO_TESTS", matches = "true")
    void transientLoopbackBuffersReleaseNativeHandlesAndRegistrations(@TempDir Path directory) throws IOException {
        withLoopback(stack -> {
            try (var game = new GameManager()) {
                var manager = game.getResourceManager();
                var pcm = stack.callocShort(1024);
                for (int i = 0; i < 128; i++) {
                    var key = ResourceInfo.of(WaveData.class, WaveData.STRING_MUSIC,
                            directory.resolve("transient-" + i + ".wav").toUri().toString());
                    var wave = manager.fetchResource(key);
                    int handle;
                    try (wave) {
                        wave.bake(pcm, AL10.AL_FORMAT_MONO16, 48000);
                        handle = wave.getAlBufferInt();
                        assertTrue(AL10.alIsBuffer(handle));
                        assertEquals(2048, manager.usage().residentBytes());
                    }
                    assertFalse(AL10.alIsBuffer(handle));
                    assertTrue(manager.unregisterIfUnused(key, wave));
                    assertEquals(0, manager.usage().residentResources());
                }
                assertEquals(0, manager.usage().registeredResourceKeys());
                assertEquals(AL10.AL_NO_ERROR, AL10.alGetError());
            }
        });
    }

    @Test
    @EnabledIfEnvironmentVariable(named = "CYAN_POTION_NATIVE_AUDIO_TESTS", matches = "true")
    void evictionSkipsAnAttachedBufferAndCanRetryAfterDetach(@TempDir Path directory) throws IOException {
        withLoopback(stack -> {
            try (var game = new GameManager(); var source = new Source()) {
                var manager = game.getResourceManager();
                var attached = lookupWave(game, directory.resolve("attached"));
                var unbound = lookupWave(game, directory.resolve("unbound"));
                long reportedSize = 4L * 1024 * 1024 * 1024;
                attached.bake(stack.shorts((short) 1, (short) 2), AL10.AL_FORMAT_MONO16, 48000);
                int heldBuffer = attached.getAlBufferInt();
                attached.setMemorySize(reportedSize);
                manager.load(attached);
                source.setLooping(true);
                source.play(attached);

                game.setNowFrameIndex(1);
                unbound.bake(stack.shorts((short) 3, (short) 4), AL10.AL_FORMAT_MONO16, 48000);
                int unboundBuffer = unbound.getAlBufferInt();
                unbound.setMemorySize(reportedSize);
                manager.load(unbound);
                game.setNowFrameIndex(4_000);

                manager.forceGc();

                assertTrue(source.isPlaying());
                assertTrue(attached.isInMemory());
                assertTrue(AL10.alIsBuffer(heldBuffer));
                assertFalse(unbound.isInMemory());
                assertFalse(AL10.alIsBuffer(unboundBuffer));
                assertEquals(reportedSize, manager.getTotalMemorySize());
                assertEquals(AL10.AL_NO_ERROR, AL10.alGetError());

                source.detachWaveData();
                manager.forceGc();
                assertFalse(attached.isInMemory());
                assertFalse(AL10.alIsBuffer(heldBuffer));
                assertEquals(0L, manager.getTotalMemorySize());
                assertEquals(AL10.AL_NO_ERROR, AL10.alGetError());
            }
        });
    }

    @Test
    @EnabledIfEnvironmentVariable(named = "CYAN_POTION_NATIVE_AUDIO_TESTS", matches = "true")
    void playbackEventPreservesDistinctNativePositionAndVelocity(@TempDir Path directory) throws IOException {
        withLoopback(stack -> {
            try (var game = new GameManager(); var source = new Source()) {
                game.getDataCenter().setGameSettings(new GameSettings(null));
                var wave = lookupWave(game, directory);
                wave.bake(stack.shorts((short) 100, (short) 200), AL10.AL_FORMAT_MONO16, 48_000);
                var position = new Vector3f(4, -7, 1.5f);
                var velocity = new Vector3f(-0.5f, 2, 0.75f);
                var event = new PlayAudioEvent(game.getAudioManager(), source, wave, null);
                event.setPosition(position);
                event.setVelocity(velocity);
                event.setRelative(false);
                event.setLooping(true);

                event.apply(game);

                assertAll(
                        () -> assertEquals(position, readSourceVector(stack, source, AL10.AL_POSITION)),
                        () -> assertEquals(velocity, readSourceVector(stack, source, AL10.AL_VELOCITY)),
                        () -> assertTrue(source.isPlaying()),
                        () -> assertEquals(AL10.AL_NO_ERROR, AL10.alGetError()));

                source.clean();
                assertEquals(new Vector3f(), readSourceVector(stack, source, AL10.AL_POSITION));
                assertEquals(new Vector3f(), readSourceVector(stack, source, AL10.AL_VELOCITY));
                assertEquals(AL10.AL_NO_ERROR, AL10.alGetError());
            }
        });
    }

    @Test
    @EnabledIfEnvironmentVariable(named = "CYAN_POTION_NATIVE_AUDIO_TESTS", matches = "true")
    void rejectedPlaybackRebindPreservesThePreviouslyPlayingSource(@TempDir Path directory) throws IOException {
        withLoopback(stack -> {
            try (var game = new GameManager(); var source = new Source()) {
                game.getDataCenter().setGameSettings(new GameSettings(null));
                var playing = lookupWave(game, directory.resolve("playing"));
                var replacement = lookupWave(game, directory.resolve("replacement"));
                playing.bake(stack.shorts((short) 10, (short) 20), AL10.AL_FORMAT_MONO16, 48_000);
                replacement.bake(stack.shorts((short) 30, (short) 40), AL10.AL_FORMAT_MONO16, 48_000);
                int sourceName = source.getAlSourceInt();
                int playingBuffer = playing.getAlBufferInt();
                source.setVolume(0.75f);
                source.setLooping(true);
                source.setPlayOverEvent(Event.EMPTY);
                source.play(playing);

                var playback = new PlayAudioEvent(game.getAudioManager(), source, replacement, null);
                playback.setVolume(0.25f);

                assertAll(
                        () -> assertThrows(IllegalStateException.class, () -> playback.apply(game)),
                        () -> assertEquals(AL10.AL_NO_ERROR, AL10.alGetError()),
                        () -> assertSame(playing, source.getCurrentWaveData()),
                        () -> assertEquals(playingBuffer, AL10.alGetSourcei(sourceName, AL10.AL_BUFFER)),
                        () -> assertEquals(0.75f, source.getVolume()),
                        () -> assertEquals(0.75f, AL10.alGetSourcef(sourceName, AL10.AL_GAIN)),
                        () -> assertSame(Event.EMPTY, source.getPlayOverEvent()),
                        () -> assertTrue(source.isPlaying()));

                source.stop();
                playback.apply(game);

                assertSame(replacement, source.getCurrentWaveData());
                assertEquals(replacement.getAlBufferInt(), AL10.alGetSourcei(sourceName, AL10.AL_BUFFER));
                assertEquals(0.25f, AL10.alGetSourcef(sourceName, AL10.AL_GAIN));
                assertNull(source.getPlayOverEvent());
                assertTrue(source.isPlaying());
                playing.close();
                assertFalse(AL10.alIsBuffer(playingBuffer));
                assertEquals(AL10.AL_NO_ERROR, AL10.alGetError());
            }
        });
    }

    @Test
    @EnabledIfEnvironmentVariable(named = "CYAN_POTION_NATIVE_AUDIO_TESTS", matches = "true")
    void resumesPlaybackWithTheAlreadyAttachedWaveData(@TempDir Path directory) throws IOException {
        withLoopback(stack -> {
            try (var game = new GameManager(); var source = new Source()) {
                var wave = lookupWave(game, directory);
                wave.bake(stack.shorts((short) 10, (short) 20), AL10.AL_FORMAT_MONO16, 48_000);
                source.setLooping(true);
                source.play(wave);
                source.pause();
                assertTrue(source.isPaused());

                source.play(wave);

                assertTrue(source.isPlaying());
                assertSame(wave, source.getCurrentWaveData());
                assertEquals(wave.getAlBufferInt(), AL10.alGetSourcei(source.getAlSourceInt(), AL10.AL_BUFFER));
                assertEquals(AL10.AL_NO_ERROR, AL10.alGetError());
            }
        });
    }

    @Test
    @EnabledIfEnvironmentVariable(named = "CYAN_POTION_NATIVE_AUDIO_TESTS", matches = "true")
    void retriesPoolAllocationAfterNativeSourceExhaustion(@TempDir Path directory) throws IOException {
        withLoopback(stack -> {
            try (var game = new GameManager()) {
                var pool = game.getAudioManager();
                var wave = lookupWave(game, directory);
                wave.bake(stack.shorts((short) 10, (short) 20), AL10.AL_FORMAT_MONO16, 48_000);
                Source playing = pool.useSource();
                playing.setLooping(true);
                playing.play(wave);

                List<Integer> occupied = new ArrayList<>();
                try {
                    while (true) {
                        int source = AL10.alGenSources();
                        int error = AL10.alGetError();
                        if (error != AL10.AL_NO_ERROR) {
                            assertEquals(AL10.AL_OUT_OF_MEMORY, error);
                            break;
                        }
                        occupied.add(source);
                    }
                    assertFalse(occupied.isEmpty());

                    for (int attempt = 0; attempt < 2; attempt++) {
                        assertAll(
                                () -> assertThrows(IllegalStateException.class, () -> {
                                    Source unexpected = pool.useSource();
                                    assertTrue(AL10.alIsSource(unexpected.getAlSourceInt()),
                                            "Invalid native source " + unexpected.getAlSourceInt() + " issued by pool");
                                }),
                                () -> assertEquals(AL10.AL_NO_ERROR, AL10.alGetError()),
                                () -> assertTrue(playing.isPlaying()));
                    }

                    AL10.alDeleteSources(occupied.remove(occupied.size() - 1));
                    Source recovered = pool.useSource();
                    assertTrue(AL10.alIsSource(recovered.getAlSourceInt()));
                    assertTrue(playing.isPlaying());

                    pool.gc();
                    assertSame(recovered, pool.useSource());
                    assertEquals(AL10.AL_NO_ERROR, AL10.alGetError());
                } finally {
                    occupied.forEach(AL10::alDeleteSources);
                }
            }
        });
    }

    @Test
    @EnabledIfEnvironmentVariable(named = "CYAN_POTION_NATIVE_AUDIO_TESTS", matches = "true")
    void poolSkipsAnExplicitlyClosedCheckedOutSource(@TempDir Path directory) throws IOException {
        withLoopback(stack -> {
            try (var game = new GameManager(); var audio = game.getAudioManager()) {
                WaveData wave = lookupWave(game, directory);
                wave.bake(stack.shorts((short) 100, (short) 200), AL10.AL_FORMAT_MONO16, 48_000);
                Source closed = audio.useSource(wave);
                closed.play();
                assertTrue(closed.isPlaying());
                int oldName = closed.getAlSourceInt();
                closed.close();
                assertFalse(AL10.alIsSource(oldName));
                audio.pauseAll();
                audio.resumeAll();
                audio.stopAll();
                int controlError = AL10.alGetError();

                assertAll(
                        () -> assertEquals(AL10.AL_NO_ERROR, controlError),
                        () -> assertEquals(AL10.AL_STOPPED, closed.getState()),
                        () -> assertTrue(closed.isStopped()),
                        () -> assertFalse(closed.isPlaying()),
                        () -> assertFalse(closed.isPaused()),
                        () -> assertFalse(closed.isInitial()),
                        () -> {
                            Source replacement = audio.useSource(wave);
                            assertNotSame(closed, replacement);
                            assertTrue(AL10.alIsSource(replacement.getAlSourceInt()));
                            replacement.play();
                            assertTrue(replacement.isPlaying());
                            assertEquals(AL10.AL_NO_ERROR, AL10.alGetError());
                        });
            }
        });
    }

    @Test
    @EnabledIfEnvironmentVariable(named = "CYAN_POTION_NATIVE_AUDIO_TESTS", matches = "true")
    void poolDiscardsAClosedSourceThatWasAlreadyReturned() throws IOException {
        withLoopback(stack -> {
            try (var game = new GameManager(); var audio = game.getAudioManager()) {
                Source returned = audio.useSource();
                audio.gc();
                returned.close();

                Source replacement = audio.useSource();

                assertAll(
                        () -> assertNotSame(returned, replacement),
                        () -> assertTrue(AL10.alIsSource(replacement.getAlSourceInt())),
                        () -> assertEquals(AL10.AL_NO_ERROR, AL10.alGetError()));
                audio.gc();
                assertSame(replacement, audio.useSource());
                assertEquals(AL10.AL_NO_ERROR, AL10.alGetError());
            }
        });
    }

    @Test
    @EnabledIfEnvironmentVariable(named = "CYAN_POTION_NATIVE_AUDIO_TESTS", matches = "true")
    void directlySettingAnInvalidGainPreservesTheJavaAndOpenAlValues() throws IOException {
        withLoopback(stack -> {
            try (var game = new GameManager(); var audio = game.getAudioManager()) {
                Source source = audio.useSource();
                int name = source.getAlSourceInt();
                source.setVolume(0.75f);

                for (float invalid : new float[]{-1, Float.NaN, Float.POSITIVE_INFINITY}) {
                    assertAll(
                            () -> assertThrows(IllegalArgumentException.class, () -> source.setVolume(invalid)),
                            () -> assertEquals(0.75f, source.getVolume()),
                            () -> assertEquals(0.75f, AL10.alGetSourcef(name, AL10.AL_GAIN)),
                            () -> assertEquals(AL10.AL_NO_ERROR, AL10.alGetError()));
                }

                source.setVolume(0);
                assertEquals(0f, AL10.alGetSourcef(name, AL10.AL_GAIN));
                source.setVolume(2);
                assertEquals(2f, AL10.alGetSourcef(name, AL10.AL_GAIN));
                assertEquals(AL10.AL_NO_ERROR, AL10.alGetError());
            }
        });
    }

    @Test
    @EnabledIfEnvironmentVariable(named = "CYAN_POTION_NATIVE_AUDIO_TESTS", matches = "true")
    void invalidPlaybackGainLeavesAnActiveSourceAndLaterPlaybackIntact(@TempDir Path directory) throws IOException {
        withLoopback(stack -> {
            try (var game = new GameManager(); var audio = game.getAudioManager()) {
                game.getDataCenter().setGameSettings(new GameSettings(null));
                var wave = lookupWave(game, directory);
                wave.bake(stack.shorts((short) 100, (short) 200), AL10.AL_FORMAT_MONO16, 48_000);
                Source source = audio.useSource(wave);
                var position = new Vector3f(1, 2, 3);
                source.setPosition(position);
                source.setVolume(0.75f);
                source.setLooping(true);
                source.setPlayOverEvent(Event.EMPTY);
                source.play();

                var invalid = new PlayAudioEvent(audio, source, wave, null);
                invalid.setVolume(Float.NaN);
                invalid.setPosition(new Vector3f(4, 5, 6));
                invalid.setLooping(false);

                assertAll(
                        () -> assertThrows(IllegalArgumentException.class, () -> invalid.apply(game)),
                        () -> assertEquals(AL10.AL_NO_ERROR, AL10.alGetError()),
                        () -> assertEquals(0.75f, source.getVolume()),
                        () -> assertEquals(0.75f, AL10.alGetSourcef(source.getAlSourceInt(), AL10.AL_GAIN)),
                        () -> assertEquals(position, readSourceVector(stack, source, AL10.AL_POSITION)),
                        () -> assertTrue(source.isLooping()),
                        () -> assertSame(Event.EMPTY, source.getPlayOverEvent()),
                        () -> assertTrue(source.isPlaying()));

                Source next = audio.useSource();
                var playback = new PlayAudioEvent(audio, next, wave, null);
                playback.setVolume(-1);
                assertThrows(IllegalArgumentException.class, () -> playback.apply(game));
                assertNull(next.getCurrentWaveData());
                assertEquals(0, AL10.alGetSourcei(next.getAlSourceInt(), AL10.AL_BUFFER));

                playback.setVolume(2);
                playback.apply(game);
                assertEquals(2f, AL10.alGetSourcef(next.getAlSourceInt(), AL10.AL_GAIN));
                assertEquals(AL10.AL_NO_ERROR, AL10.alGetError());
                assertTrue(source.isPlaying());
                assertTrue(next.isPlaying());
            }
        });
    }

    @Test
    @EnabledIfEnvironmentVariable(named = "CYAN_POTION_NATIVE_AUDIO_TESTS", matches = "true")
    void invalidPlaybackParametersLeaveTheSourceAndFollowingRequestIntact(@TempDir Path directory) {
        try (var game = new GameManager() {
            private final GameWindow window = new GameWindow(this) {
                @Override
                public void pollEvents() {
                }
            };

            @Override
            public GameWindow getGameWindow() {
                return window;
            }
        }; var stack = MemoryStack.stackPush()) {
            game.getDataCenter().setGameSettings(new GameSettings(null));
            AudioManager audio = game.getAudioManager();
            openLoopbackAudio(audio, stack, false);
            Source playing = playLoopingSource(game, directory, stack);
            WaveData wave = playing.getCurrentWaveData();
            playing.setVolume(0.75f);
            Event completion = ignored -> null;
            playing.setPlayOverEvent(completion);
            Source next = audio.useSource();

            for (Consumer<PlayAudioEvent> invalidation : List.<Consumer<PlayAudioEvent>>of(
                    event -> event.setPitch(-1f),
                    event -> event.setPitch(Float.NaN),
                    event -> event.setRollOffFactor(-1f),
                    event -> event.setRollOffFactor(Float.POSITIVE_INFINITY),
                    event -> event.setPosition(new Vector3f(Float.NaN, 0, 0)),
                    event -> event.setVelocity(new Vector3f(0, Float.NEGATIVE_INFINITY, 0)),
                    event -> event.setPosition(null),
                    event -> event.setVelocity(null))) {
                var invalid = new PlayAudioEvent(audio, playing, null);
                invalid.setVolume(0.25f);
                invalidation.accept(invalid);
                audio.play(invalid);
            }
            audio.playWaveData(wave);
            game.solveEvents();

            assertAll(
                    () -> assertTrue(playing.isPlaying()),
                    () -> assertTrue(playing.isLooping()),
                    () -> assertSame(wave, playing.getCurrentWaveData()),
                    () -> assertSame(completion, playing.getPlayOverEvent()),
                    () -> assertEquals(0.75f, playing.getVolume()),
                    () -> assertEquals(0.75f, AL10.alGetSourcef(playing.getAlSourceInt(), AL10.AL_GAIN)),
                    () -> assertEquals(1f, playing.getPitch()),
                    () -> assertEquals(1f, AL10.alGetSourcef(playing.getAlSourceInt(), AL10.AL_PITCH)),
                    () -> assertEquals(new Vector3f(), readSourceVector(stack, playing, AL10.AL_POSITION)),
                    () -> assertEquals(new Vector3f(), readSourceVector(stack, playing, AL10.AL_VELOCITY)),
                    () -> assertTrue(next.isPlaying()),
                    () -> assertSame(wave, next.getCurrentWaveData()),
                    () -> assertEquals(AL10.AL_NO_ERROR, AL10.alGetError()));

            assertAll(
                    () -> assertThrows(IllegalArgumentException.class, () -> next.setPitch(-1f)),
                    () -> assertThrows(IllegalArgumentException.class, () -> next.setPitch(Float.POSITIVE_INFINITY)),
                    () -> assertThrows(IllegalArgumentException.class, () -> next.setRollOffFactor(-1f)),
                    () -> assertThrows(IllegalArgumentException.class, () -> next.setRollOffFactor(Float.NaN)),
                    () -> assertThrows(IllegalArgumentException.class, () -> next.setPosition(new Vector3f(Float.NaN))),
                    () -> assertThrows(IllegalArgumentException.class, () -> next.setVelocity(null)),
                    () -> assertEquals(1f, next.getPitch()),
                    () -> assertEquals(0f, next.getRollOffFactor()),
                    () -> assertEquals(new Vector3f(), next.getPosition()),
                    () -> assertEquals(new Vector3f(), next.getVelocity()),
                    () -> assertEquals(AL10.AL_NO_ERROR, AL10.alGetError()));

            for (float supportedPitch : new float[]{0f, 0.25f, 4f}) {
                next.setPitch(supportedPitch);
                assertEquals(supportedPitch, AL10.alGetSourcef(next.getAlSourceInt(), AL10.AL_PITCH));
            }
            assertEquals(AL10.AL_NO_ERROR, AL10.alGetError());
        }
    }

    @Test
    @EnabledIfEnvironmentVariable(named = "CYAN_POTION_NATIVE_AUDIO_TESTS", matches = "true")
    void queuedPlaybackWithoutAWavePreservesTheUnboundSource(@TempDir Path directory) {
        try (var game = new GameManager() {
            private final GameWindow window = new GameWindow(this) {
                @Override
                public void pollEvents() {
                }
            };

            @Override
            public GameWindow getGameWindow() {
                return window;
            }
        }; var stack = MemoryStack.stackPush()) {
            game.getDataCenter().setGameSettings(new GameSettings(null));
            AudioManager audio = game.getAudioManager();
            openLoopbackAudio(audio, stack, false);
            Source source = audio.useSource();
            var position = new Vector3f(1, 2, 3);
            Event completion = ignored -> null;
            source.setVolume(0.75f);
            source.setPitch(1.25f);
            source.setPosition(position);
            source.setPlayOverEvent(completion);

            var missing = new PlayAudioEvent(audio, source, Event.EMPTY);
            missing.setVolume(0.25f);
            missing.setPitch(1.5f);
            missing.setPosition(new Vector3f(4, 5, 6));
            audio.play(missing);
            game.solveEvents();

            int sourceName = source.getAlSourceInt();
            assertAll(
                    () -> assertTrue(source.isInitial()),
                    () -> assertNull(source.getCurrentWaveData()),
                    () -> assertEquals(AL10.AL_NONE, AL10.alGetSourcei(sourceName, AL10.AL_BUFFER)),
                    () -> assertEquals(0.75f, source.getVolume()),
                    () -> assertEquals(0.75f, AL10.alGetSourcef(sourceName, AL10.AL_GAIN)),
                    () -> assertEquals(1.25f, source.getPitch()),
                    () -> assertEquals(1.25f, AL10.alGetSourcef(sourceName, AL10.AL_PITCH)),
                    () -> assertEquals(position, source.getPosition()),
                    () -> assertEquals(position, readSourceVector(stack, source, AL10.AL_POSITION)),
                    () -> assertSame(completion, source.getPlayOverEvent()),
                    () -> assertEquals(AL10.AL_NO_ERROR, AL10.alGetError()));

            WaveData wave = lookupWave(game, directory);
            wave.bake(stack.shorts((short) 100, (short) 200), AL10.AL_FORMAT_MONO16, 48_000);
            audio.play(new PlayAudioEvent(audio, source, wave, completion));
            game.solveEvents();
            assertAll(
                    () -> assertTrue(source.isPlaying()),
                    () -> assertSame(wave, source.getCurrentWaveData()),
                    () -> assertEquals(0.75f, AL10.alGetSourcef(sourceName, AL10.AL_GAIN)),
                    () -> assertEquals(AL10.AL_NO_ERROR, AL10.alGetError()));
        }
    }

    @Test
    @EnabledIfEnvironmentVariable(named = "CYAN_POTION_NATIVE_AUDIO_TESTS", matches = "true")
    void queuedPlaybackOnAClosedSourceDoesNotBreakTheNextRequest(@TempDir Path directory) {
        try (var game = new GameManager() {
            private final GameWindow window = new GameWindow(this) {
                @Override
                public void pollEvents() {
                }
            };

            @Override
            public GameWindow getGameWindow() {
                return window;
            }
        }; var stack = MemoryStack.stackPush()) {
            game.getDataCenter().setGameSettings(new GameSettings(null));
            var audio = game.getAudioManager();
            openLoopbackAudio(audio, stack, false);
            var wave = lookupWave(game, directory);
            wave.bake(stack.shorts((short) 100, (short) 200), AL10.AL_FORMAT_MONO16, 48_000);

            Source retired = audio.useSource(wave);
            retired.play();
            assertTrue(retired.isPlaying());
            var stale = new PlayAudioEvent(audio, retired, Event.EMPTY);
            stale.setVolume(0.25f);
            audio.play(stale);
            int retiredName = retired.getAlSourceInt();
            retired.close();
            assertFalse(AL10.alIsSource(retiredName));
            assertEquals(AL10.AL_NO_ERROR, AL10.alGetError());

            Source live = audio.useSource();
            audio.play(new PlayAudioEvent(audio, live, wave, null));
            game.solveEvents();

            assertAll(
                    () -> assertEquals(AL10.AL_NO_ERROR, AL10.alGetError()),
                    () -> assertEquals(1f, retired.getVolume()),
                    () -> assertNull(retired.getPlayOverEvent()),
                    () -> assertSame(wave, live.getCurrentWaveData()),
                    () -> assertEquals(wave.getAlBufferInt(),
                            AL10.alGetSourcei(live.getAlSourceInt(), AL10.AL_BUFFER)),
                    () -> assertTrue(live.isPlaying()));
        }
    }

    @Test
    @EnabledIfEnvironmentVariable(named = "CYAN_POTION_NATIVE_AUDIO_TESTS", matches = "true")
    void anInvalidQueuedClipDoesNotRecycleTheSourceOfAnotherQueuedPlayback(@TempDir Path directory)
            throws IOException {
        try (var game = new GameManager() {
            private final GameWindow window = new GameWindow(this) {
                @Override
                public void pollEvents() {
                }
            };

            @Override
            public GameWindow getGameWindow() {
                return window;
            }
        }; var stack = MemoryStack.stackPush()) {
            game.getDataCenter().setGameSettings(new GameSettings(null));
            var audio = game.getAudioManager();
            openLoopbackAudio(audio, stack, false);
            WaveData previous = lookupWave(game, directory.resolve("previous"));
            previous.bake(stack.shorts((short) 100, (short) 200), AL10.AL_FORMAT_MONO16, 48_000);
            WaveData valid = lookupWave(game, directory.resolve("valid"));
            valid.bake(stack.shorts((short) 300, (short) 400), AL10.AL_FORMAT_MONO16, 48_000);
            Path brokenFile = Files.writeString(directory.resolve("broken.wav"), "not an audio file");
            WaveData.PUT_WAVEDATA_LOADER_MUSIC.apply(game);
            WaveData broken = game.getResourceManager().fetchResource(WaveData.class, WaveData.STRING_MUSIC,
                    brokenFile.toUri().toString());

            Source originalSource = audio.useSource(previous);
            originalSource.play();
            Source spare = audio.useSource();
            assertNotSame(originalSource, spare);
            audio.gc();

            var completions = new AtomicInteger();
            Event completion = ignored -> {
                completions.incrementAndGet();
                return null;
            };
            originalSource.setPlayOverEvent(completion);
            originalSource.stop();
            audio.playWaveData(broken);
            audio.playWaveData(valid);
            audio.play(new PlayAudioEvent(audio, originalSource, completion));

            game.solveEvents();
            game.solveEvents();

            assertAll(
                    () -> assertSame(previous, originalSource.getCurrentWaveData()),
                    () -> assertSame(valid, spare.getCurrentWaveData()),
                    () -> assertTrue(originalSource.isPlaying()),
                    () -> assertTrue(spare.isPlaying()),
                    () -> assertEquals(0, completions.get()),
                    () -> assertEquals(AL10.AL_NO_ERROR, AL10.alGetError()));

            originalSource.stop();
            audio.update();
            game.solveEvents();
            assertEquals(1, completions.get());
        }
    }

    @Test
    @EnabledIfEnvironmentVariable(named = "CYAN_POTION_NATIVE_AUDIO_TESTS", matches = "true")
    void queuedPlaybackUsesTheVectorsConfiguredForEachRequest(@TempDir Path directory) throws IOException {
        withLoopback(stack -> {
            try (var game = new GameManager() {
                private final GameWindow window = new GameWindow(this) {
                    @Override
                    public void pollEvents() {
                    }
                };

                @Override
                public GameWindow getGameWindow() {
                    return window;
                }
            }; var first = new Source(); var second = new Source()) {
                game.getDataCenter().setGameSettings(new GameSettings(null));
                var audio = game.getAudioManager();
                var wave = lookupWave(game, directory);
                wave.bake(stack.shorts((short) 100, (short) 200), AL10.AL_FORMAT_MONO16, 48_000);

                var firstPosition = new Vector3f(1, 2, 3);
                var firstVelocity = new Vector3f(-1, 0.5f, 2);
                var secondPosition = new Vector3f(4, 5, 6);
                var secondVelocity = new Vector3f(3, -2, 1);
                var position = new Vector3f(firstPosition);
                var velocity = new Vector3f(firstVelocity);
                var firstPlayback = new PlayAudioEvent(audio, first, wave, null);
                firstPlayback.setPosition(position);
                firstPlayback.setVelocity(velocity);
                audio.play(firstPlayback);

                position.set(secondPosition);
                velocity.set(secondVelocity);
                var secondPlayback = new PlayAudioEvent(audio, second, wave, null);
                secondPlayback.setPosition(position);
                secondPlayback.setVelocity(velocity);
                audio.play(secondPlayback);

                position.set(7, 8, 9);
                velocity.set(4, 5, 6);
                game.solveEvents();

                assertAll(
                        () -> assertEquals(firstPosition, readSourceVector(stack, first, AL10.AL_POSITION)),
                        () -> assertEquals(firstVelocity, readSourceVector(stack, first, AL10.AL_VELOCITY)),
                        () -> assertEquals(secondPosition, readSourceVector(stack, second, AL10.AL_POSITION)),
                        () -> assertEquals(secondVelocity, readSourceVector(stack, second, AL10.AL_VELOCITY)),
                        () -> assertTrue(first.isPlaying()),
                        () -> assertTrue(second.isPlaying()),
                        () -> assertEquals(AL10.AL_NO_ERROR, AL10.alGetError()));
            }
        });
    }

    @Test
    @EnabledIfEnvironmentVariable(named = "CYAN_POTION_NATIVE_AUDIO_TESTS", matches = "true")
    void sourceReplayUsesTheLastSubmittedSpatialValues(@TempDir Path directory) {
        try (var game = new GameManager() {
            private final GameWindow window = new GameWindow(this) {
                @Override
                public void pollEvents() {
                }
            };

            @Override
            public GameWindow getGameWindow() {
                return window;
            }
        }; var stack = MemoryStack.stackPush()) {
            game.getDataCenter().setGameSettings(new GameSettings(null));
            AudioManager audio = game.getAudioManager();
            openLoopbackAudio(audio, stack, false);
            Source source = playLoopingSource(game, directory, stack);
            var originalPosition = new Vector3f(1, 2, 3);
            var originalVelocity = new Vector3f(4, 5, 6);
            var position = new Vector3f(originalPosition);
            var velocity = new Vector3f(originalVelocity);
            source.setPosition(position);
            source.setVelocity(velocity);

            position.set(7, 8, 9);
            velocity.set(10, 11, 12);
            source.getPosition().set(13, 14, 15);
            source.getVelocity().set(16, 17, 18);
            Runnable checkOriginal = () -> assertAll(
                    () -> assertEquals(originalPosition, source.getPosition()),
                    () -> assertEquals(originalVelocity, source.getVelocity()),
                    () -> assertEquals(originalPosition, readSourceVector(stack, source, AL10.AL_POSITION)),
                    () -> assertEquals(originalVelocity, readSourceVector(stack, source, AL10.AL_VELOCITY)));
            checkOriginal.run();

            audio.play(new PlayAudioEvent(audio, source, null));
            game.solveEvents();
            checkOriginal.run();
            assertTrue(source.isPlaying());

            source.setPosition(position);
            source.setVelocity(velocity);
            assertAll(
                    () -> assertEquals(position, source.getPosition()),
                    () -> assertEquals(velocity, source.getVelocity()),
                    () -> assertEquals(position, readSourceVector(stack, source, AL10.AL_POSITION)),
                    () -> assertEquals(velocity, readSourceVector(stack, source, AL10.AL_VELOCITY)),
                    () -> assertEquals(AL10.AL_NO_ERROR, AL10.alGetError()));
        }
    }

    private static Vector3f readSourceVector(MemoryStack stack, Source source, int property) {
        var values = stack.mallocFloat(3);
        AL10.alGetSourcefv(source.getAlSourceInt(), property, values);
        return new Vector3f(values.get(0), values.get(1), values.get(2));
    }

    private static WaveData lookupWave(GameManager game, Path directory) {
        return game.getResourceManager().fetchResource(WaveData.class, WaveData.STRING_MUSIC,
                directory.resolve("buffer.wav").toUri().toString());
    }

    @FunctionalInterface
    private interface LoopbackTest {
        void run(MemoryStack stack) throws IOException;
    }

    private static void withLoopback(LoopbackTest test) throws IOException {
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
                test.run(stack);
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

    private void checkInvalidFileCanBeRetried(Path directory, MemoryStack stack) throws IOException {
        Path file = Files.writeString(directory.resolve("retry.wav"), "not an audio file");
        try (var game = new GameManager(); var audio = game.getAudioManager()) {
            WaveData activeClip = lookupWave(game, directory);
            activeClip.bake(stack.shorts((short) 100, (short) 200), AL10.AL_FORMAT_MONO16, 48_000);
            Source other = audio.useSource(activeClip);
            other.play();
            assertTrue(other.isPlaying());
            Source source = audio.useSource();
            assertNotSame(other, source);
            WaveData wave = game.getResourceManager().fetchResource(WaveData.class, WaveData.STRING_MUSIC,
                    file.toUri().toString());
            WaveData.PUT_WAVEDATA_LOADER_MUSIC.apply(game);

            assertFalse(wave.load());
            assertFalse(wave.isInMemory());
            assertEquals(-1, wave.getAlBufferInt());
            assertThrows(IllegalStateException.class, () -> source.setCurrentWaveData(wave));
            assertNull(source.getCurrentWaveData());
            assertEquals(AL10.AL_NO_ERROR, AL10.alGetError());

            audio.gc();
            assertThrows(IllegalStateException.class, () -> audio.useSource(wave));
            assertNull(source.getCurrentWaveData());
            assertEquals(AL10.AL_NO_ERROR, AL10.alGetError());

            other.setPlayOverEvent(Event.EMPTY);
            other.stop();
            assertTrue(other.isStopped());

            AudioFormat format = new AudioFormat(48_000, 16, 1, true, false);
            try (var samples = new AudioInputStream(new ByteArrayInputStream(new byte[16]), format, 8)) {
                assertTrue(AudioSystem.write(samples, AudioFileFormat.Type.WAVE, file.toFile()) > 0);
            }
            Source recovered = audio.useSource(wave);
            assertAll(
                    () -> assertSame(source, recovered),
                    () -> assertSame(Event.EMPTY, other.getPlayOverEvent()),
                    () -> assertTrue(other.isStopped()));
            assertTrue(wave.isInMemory());
            assertTrue(AL10.alIsBuffer(wave.getAlBufferInt()));
            assertSame(wave, source.getCurrentWaveData());
            assertEquals(wave.getAlBufferInt(), AL10.alGetSourcei(source.getAlSourceInt(), AL10.AL_BUFFER));
            source.play();
            assertTrue(source.isPlaying());
            assertEquals(AL10.AL_NO_ERROR, AL10.alGetError());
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

    @Test
    @EnabledIfEnvironmentVariable(named = "CYAN_POTION_NATIVE_AUDIO_TESTS", matches = "true")
    void closesPlayingSourcesAndBuffersBeforeDestroyingTheirContext(@TempDir Path directory) {
        checkShutdownOrder(directory, false);
        checkShutdownOrder(directory, true);
    }

    @Test
    @EnabledIfEnvironmentVariable(named = "CYAN_POTION_NATIVE_AUDIO_TESTS", matches = "true")
    void closingAnInactiveAudioManagerPreservesTheCurrentProcessContext(@TempDir Path directory) {
        checkForeignAudioContextSurvives(directory, false);
    }

    @Test
    @EnabledIfEnvironmentVariable(named = "CYAN_POTION_NATIVE_AUDIO_TESTS", matches = "true")
    void closingAnInactiveAudioManagerPreservesTheCurrentThreadContext(@TempDir Path directory) {
        checkForeignAudioContextSurvives(directory, true);
    }

    @Test
    @EnabledIfEnvironmentVariable(named = "CYAN_POTION_NATIVE_AUDIO_TESTS", matches = "true")
    void bulkPlaybackControlsPreserveTheCurrentProcessContext(@TempDir Path directory) {
        checkBulkPlaybackControls(directory, false);
    }

    @Test
    @EnabledIfEnvironmentVariable(named = "CYAN_POTION_NATIVE_AUDIO_TESTS", matches = "true")
    void bulkPlaybackControlsPreserveTheCurrentThreadContext(@TempDir Path directory) {
        checkBulkPlaybackControls(directory, true);
    }

    @Test
    @EnabledIfEnvironmentVariable(named = "CYAN_POTION_NATIVE_AUDIO_TESTS", matches = "true")
    void recyclesOnlyItsOwnFinishedSoundAndDispatchesCompletionOnce(@TempDir Path directory) {
        checkRecyclingUsesTheOwnedContext(directory.resolve("process"), false);
        checkRecyclingUsesTheOwnedContext(directory.resolve("thread"), true);
    }

    @Test
    @EnabledIfEnvironmentVariable(named = "CYAN_POTION_NATIVE_AUDIO_TESTS", matches = "true")
    void gameCleanupReleasesOnlyItsOwnSourcesAndAudioBuffers(@TempDir Path directory) {
        try (var retiring = new GameManager(); var active = new GameManager(); var stack = MemoryStack.stackPush()) {
            AudioManager retiringAudio = retiring.getAudioManager();
            AudioManager activeAudio = active.getAudioManager();
            openLoopbackAudio(retiringAudio, stack, true);
            var retiringWave = lookupWave(retiring, directory.resolve("retiring"));
            retiringWave.bake(stack.shorts((short) 100, (short) 200), AL10.AL_FORMAT_MONO16, 48_000);
            Source retiringSource = retiringAudio.useSource(retiringWave);

            openLoopbackAudio(activeAudio, stack, false);
            var liveWave = lookupWave(active, directory.resolve("active"));
            liveWave.bake(stack.shorts((short) 300, (short) 400), AL10.AL_FORMAT_MONO16, 48_000);
            Source live = activeAudio.useSource(liveWave);
            live.setLooping(true);
            live.play();
            long activeContext = activeAudio.getOpenalContext();
            int activeBuffer = liveWave.getAlBufferInt();
            var activeDeviceCapabilities = ALC.getCapabilities();
            var activeCapabilities = AL.getCapabilities();
            assertEquals(retiringSource.getAlSourceInt(), live.getAlSourceInt());
            assertEquals(retiringWave.getAlBufferInt(), activeBuffer);

            retiring.close();
            retiring.close();

            assertAll(
                    () -> assertEquals(-1, retiringSource.getAlSourceInt()),
                    () -> assertEquals(-1, retiringWave.getAlBufferInt()),
                    () -> assertFalse(retiringWave.isInMemory()),
                    () -> assertEquals(0L, retiring.getResourceManager().getTotalMemorySize()),
                    () -> assertEquals(activeContext, ALC10.alcGetCurrentContext()),
                    () -> assertSame(activeDeviceCapabilities, ALC.getCapabilities()),
                    () -> assertSame(activeCapabilities, AL.getCapabilities()),
                    () -> assertTrue(AL10.alIsBuffer(activeBuffer)),
                    () -> assertTrue(live.isPlaying()),
                    () -> assertEquals(AL10.AL_NO_ERROR, AL10.alGetError()));
        }
    }

    @Test
    @EnabledIfEnvironmentVariable(named = "CYAN_POTION_NATIVE_AUDIO_TESTS", matches = "true")
    void directAudioCloseReleasesOwnedBuffersBeforeTheGameCloses(@TempDir Path directory) {
        try (var retiring = new GameManager(); var active = new GameManager(); var stack = MemoryStack.stackPush()) {
            AudioManager retiringAudio = retiring.getAudioManager();
            AudioManager activeAudio = active.getAudioManager();
            openLoopbackAudio(retiringAudio, stack, true);
            var retiringWave = lookupWave(retiring, directory.resolve("retiring"));
            retiringWave.bake(stack.shorts((short) 100, (short) 200), AL10.AL_FORMAT_MONO16, 48_000);
            Source playing = retiringAudio.useSource(retiringWave);
            playing.setLooping(true);
            playing.play();
            assertTrue(playing.isPlaying());

            openLoopbackAudio(activeAudio, stack, false);
            var activeWave = lookupWave(active, directory.resolve("active"));
            activeWave.bake(stack.shorts((short) 300, (short) 400), AL10.AL_FORMAT_MONO16, 48_000);
            long activeContext = activeAudio.getOpenalContext();
            int activeBuffer = activeWave.getAlBufferInt();
            assertEquals(retiringWave.getAlBufferInt(), activeBuffer);
            assertTrue(AL10.alIsBuffer(activeBuffer));
            assertThrows(IllegalStateException.class, () -> retiringWave.bake(
                    stack.shorts((short) 500), AL10.AL_FORMAT_MONO16, 48_000));
            assertEquals(activeBuffer, retiringWave.getAlBufferInt());
            assertTrue(AL10.alIsBuffer(activeBuffer));
            assertEquals(AL10.AL_NO_ERROR, AL10.alGetError());

            retiringAudio.close();
            retiringAudio.close();
            int retiredBuffer = retiringWave.getAlBufferInt();
            boolean stillResident = retiringWave.isInMemory();
            long bytesAfterAudioClose = retiring.getResourceManager().getTotalMemorySize();
            retiring.close();

            assertAll(
                    () -> assertEquals(-1, playing.getAlSourceInt()),
                    () -> assertEquals(-1, retiredBuffer),
                    () -> assertFalse(stillResident),
                    () -> assertEquals(0L, bytesAfterAudioClose),
                    () -> assertEquals(activeContext, ALC10.alcGetCurrentContext()),
                    () -> assertTrue(activeWave.isInMemory()),
                    () -> assertTrue(AL10.alIsBuffer(activeBuffer)),
                    () -> assertEquals(AL10.AL_NO_ERROR, AL10.alGetError()));
        }
    }

    private static void checkBulkPlaybackControls(Path directory, boolean threadLocal) {
        try (var owner = new GameManager(); var caller = new GameManager(); var stack = MemoryStack.stackPush()) {
            AudioManager ownerAudio = owner.getAudioManager();
            AudioManager callerAudio = caller.getAudioManager();
            openLoopbackAudio(ownerAudio, stack, true);
            Source owned = playLoopingSource(owner, directory.resolve("owner"), stack);
            openLoopbackAudio(callerAudio, stack, threadLocal);
            Source unrelated = playLoopingSource(caller, directory.resolve("caller"), stack);
            assertEquals(owned.getAlSourceInt(), unrelated.getAlSourceInt());

            long callerContext = callerAudio.getOpenalContext();
            var callerDeviceCapabilities = ALC.getCapabilities();
            var callerAudioCapabilities = AL.getCapabilities();
            IntConsumer checkSources = expectedOwnerState -> {
                assertAll(
                        () -> assertEquals(callerContext, ALC10.alcGetCurrentContext()),
                        () -> assertEquals(threadLocal ? callerContext : 0L, EXTThreadLocalContext.alcGetThreadContext()),
                        () -> assertSame(callerDeviceCapabilities, ALC.getCapabilities()),
                        () -> assertSame(callerAudioCapabilities, AL.getCapabilities()),
                        () -> assertTrue(unrelated.isPlaying()),
                        () -> assertEquals(AL10.AL_NO_ERROR, AL10.alGetError()));
                ownerAudio.runWithOpenAlContext(() -> assertAll(
                        () -> assertEquals(expectedOwnerState, owned.getState()),
                        () -> assertEquals(AL10.AL_NO_ERROR, AL10.alGetError())));
            };

            ownerAudio.pauseAll();
            checkSources.accept(AL10.AL_PAUSED);
            ownerAudio.resumeAll();
            checkSources.accept(AL10.AL_PLAYING);
            ownerAudio.stopAll();
            checkSources.accept(AL10.AL_STOPPED);

            AL10.alGetSourcei(0, AL10.AL_SOURCE_STATE);
            ownerAudio.stopAll();
            assertEquals(AL10.AL_INVALID_NAME, AL10.alGetError());
            checkSources.accept(AL10.AL_STOPPED);
        }
    }

    private static void checkRecyclingUsesTheOwnedContext(Path directory, boolean threadLocal) {
        try (var owner = new GameManager() {
            private final GameWindow window = new GameWindow(this) {
                @Override
                public void pollEvents() {
                }
            };

            @Override
            public GameWindow getGameWindow() {
                return window;
            }
        }; var caller = new GameManager(); var stack = MemoryStack.stackPush()) {
            owner.getDataCenter().setGameSettings(new GameSettings(null));
            AudioManager ownerAudio = owner.getAudioManager();
            AudioManager callerAudio = caller.getAudioManager();
            openLoopbackAudio(ownerAudio, stack, true);
            var ownedWave = lookupWave(owner, directory.resolve("owner"));
            ownedWave.bake(stack.shorts((short) 100, (short) 200), AL10.AL_FORMAT_MONO16, 48_000);
            Source owned = ownerAudio.useSource(ownedWave);
            AtomicInteger completions = new AtomicInteger();
            owned.setPlayOverEvent(ignored -> {
                completions.incrementAndGet();
                return null;
            });
            owned.play();
            assertTrue(owned.isPlaying());

            openLoopbackAudio(callerAudio, stack, threadLocal);
            Source unrelated = playLoopingSource(caller, directory.resolve("caller"), stack);
            unrelated.stop();
            assertEquals(owned.getAlSourceInt(), unrelated.getAlSourceInt());
            int callerBuffer = unrelated.getCurrentWaveData().getAlBufferInt();
            long callerContext = callerAudio.getOpenalContext();
            Runnable checkCaller = () -> assertAll(
                    () -> assertEquals(callerContext, ALC10.alcGetCurrentContext()),
                    () -> assertEquals(threadLocal ? callerContext : 0L, EXTThreadLocalContext.alcGetThreadContext()),
                    () -> assertTrue(unrelated.isStopped()),
                    () -> assertEquals(callerBuffer, AL10.alGetSourcei(unrelated.getAlSourceInt(), AL10.AL_BUFFER)),
                    () -> assertEquals(AL10.AL_NO_ERROR, AL10.alGetError()));

            ownerAudio.update();
            owner.solveEvents();
            assertAll(checkCaller::run,
                    () -> assertSame(ownedWave, owned.getCurrentWaveData()),
                    () -> assertEquals(0, completions.get()));

            ownerAudio.runWithOpenAlContext(() -> {
                assertTrue(owned.isPlaying());
                SOFTLoopback.alcRenderSamplesSOFT(ownerAudio.getOpenalDevice(), stack.mallocShort(2 * 64), 64);
                assertTrue(owned.isStopped());
            });
            ownerAudio.update();
            owner.solveEvents();
            assertAll(checkCaller::run,
                    () -> assertNull(owned.getCurrentWaveData()),
                    () -> assertEquals(1, completions.get()));
            ownerAudio.runWithOpenAlContext(() -> assertAll(
                    () -> assertEquals(0, AL10.alGetSourcei(owned.getAlSourceInt(), AL10.AL_BUFFER)),
                    () -> assertEquals(AL10.AL_NO_ERROR, AL10.alGetError())));

            ownerAudio.update();
            owner.solveEvents();
            assertEquals(1, completions.get());
        }
    }

    private static Source playLoopingSource(GameManager game, Path directory, MemoryStack stack) {
        WaveData wave = lookupWave(game, directory);
        wave.bake(stack.shorts((short) 100, (short) 200), AL10.AL_FORMAT_MONO16, 48_000);
        Source source = game.getAudioManager().useSource(wave);
        source.setLooping(true);
        source.play();
        assertTrue(source.isPlaying());
        return source;
    }

    @Test
    @EnabledIfEnvironmentVariable(named = "CYAN_POTION_NATIVE_AUDIO_TESTS", matches = "true")
    void anEmptyPoolRejectsBorrowingInAnotherOpenAlContext(@TempDir Path directory) {
        checkSynchronousBorrowContext(directory, false, false);
        checkSynchronousBorrowContext(directory, true, false);
    }

    @Test
    @EnabledIfEnvironmentVariable(named = "CYAN_POTION_NATIVE_AUDIO_TESTS", matches = "true")
    void aRecycledSourceRejectsBorrowingInAnotherOpenAlContext(@TempDir Path directory) {
        checkSynchronousBorrowContext(directory, false, true);
        checkSynchronousBorrowContext(directory, true, true);
    }

    private static void checkSynchronousBorrowContext(Path directory, boolean threadLocal, boolean pooled) {
        try (var owner = new GameManager(); var caller = new GameManager(); var stack = MemoryStack.stackPush()) {
            AudioManager ownerAudio = owner.getAudioManager();
            AudioManager callerAudio = caller.getAudioManager();
            openLoopbackAudio(ownerAudio, stack, true);
            WaveData ownedWave = lookupWave(owner, directory.resolve("owner"));
            ownedWave.bake(stack.shorts((short) 300, (short) 400), AL10.AL_FORMAT_MONO16, 48_000);
            Source recycled = pooled ? ownerAudio.useSource() : null;
            ownerAudio.gc();

            openLoopbackAudio(callerAudio, stack, threadLocal);
            Source unrelated = playLoopingSource(caller, directory.resolve("caller"), stack);
            unrelated.setVolume(0.25f);
            int callerSource = unrelated.getAlSourceInt();
            int callerBuffer = unrelated.getCurrentWaveData().getAlBufferInt();
            long callerContext = callerAudio.getOpenalContext();
            var callerDeviceCapabilities = ALC.getCapabilities();
            var callerAudioCapabilities = AL.getCapabilities();
            Runnable checkCaller = () -> assertAll(
                    () -> assertEquals(callerContext, ALC10.alcGetCurrentContext()),
                    () -> assertEquals(threadLocal ? callerContext : 0L, EXTThreadLocalContext.alcGetThreadContext()),
                    () -> assertSame(callerDeviceCapabilities, ALC.getCapabilities()),
                    () -> assertSame(callerAudioCapabilities, AL.getCapabilities()),
                    () -> assertTrue(unrelated.isPlaying()),
                    () -> assertEquals(0.25f, AL10.alGetSourcef(callerSource, AL10.AL_GAIN)),
                    () -> assertEquals(callerBuffer, AL10.alGetSourcei(callerSource, AL10.AL_BUFFER)),
                    () -> assertEquals(AL10.AL_NO_ERROR, AL10.alGetError()));
            if (pooled) {
                assertEquals(callerSource, recycled.getAlSourceInt());
                assertThrows(IllegalStateException.class, () -> ownerAudio.useSource(ownedWave));
            } else {
                assertThrows(IllegalStateException.class, () -> ownerAudio.useSource().close());
            }
            checkCaller.run();

            ownerAudio.runWithOpenAlContext(() -> {
                Source owned = ownerAudio.useSource(ownedWave);
                if (pooled) {
                    assertSame(recycled, owned);
                }
                owned.play();
                assertAll(
                        () -> assertTrue(owned.isPlaying()),
                        () -> assertEquals(ownedWave.getAlBufferInt(),
                                AL10.alGetSourcei(owned.getAlSourceInt(), AL10.AL_BUFFER)),
                        () -> assertEquals(AL10.AL_NO_ERROR, AL10.alGetError()));
            });
            checkCaller.run();
        }
    }

    @Test
    @EnabledIfEnvironmentVariable(named = "CYAN_POTION_NATIVE_AUDIO_TESTS", matches = "true")
    void queuedPlaybackRejectsForeignHandlesAndRetriesInItsOwnContext(@TempDir Path directory) {
        checkQueuedPlaybackContext(directory.resolve("process"), false);
        checkQueuedPlaybackContext(directory.resolve("thread"), true);
    }

    private static void checkQueuedPlaybackContext(Path directory, boolean threadLocal) {
        try (var owner = new GameManager() {
            private final GameWindow window = new GameWindow(this) {
                @Override
                public void pollEvents() {
                }
            };

            @Override
            public GameWindow getGameWindow() {
                return window;
            }
        }; var caller = new GameManager(); var stack = MemoryStack.stackPush()) {
            owner.getDataCenter().setGameSettings(new GameSettings(null));
            AudioManager ownerAudio = owner.getAudioManager();
            AudioManager callerAudio = caller.getAudioManager();
            openLoopbackAudio(ownerAudio, stack, true);
            var wave = lookupWave(owner, directory.resolve("owner"));
            wave.bake(stack.shorts((short) 100, (short) 200), AL10.AL_FORMAT_MONO16, 48_000);
            Source owned = ownerAudio.useSource();

            openLoopbackAudio(callerAudio, stack, threadLocal);
            Source unrelated = playLoopingSource(caller, directory.resolve("caller"), stack);
            WaveData otherWave = unrelated.getCurrentWaveData();
            otherWave.setLastUsedFrameIndex(17);
            assertEquals(owned.getAlSourceInt(), unrelated.getAlSourceInt());
            assertEquals(wave.getAlBufferInt(), otherWave.getAlBufferInt());
            long callerContext = callerAudio.getOpenalContext();
            var callerCapabilities = AL.getCapabilities();
            var callerDeviceCapabilities = ALC.getCapabilities();
            Runnable checkCaller = () -> assertAll(
                    () -> assertEquals(callerContext, ALC10.alcGetCurrentContext()),
                    () -> assertEquals(threadLocal ? callerContext : 0L, EXTThreadLocalContext.alcGetThreadContext()),
                    () -> assertSame(callerCapabilities, AL.getCapabilities()),
                    () -> assertSame(callerDeviceCapabilities, ALC.getCapabilities()),
                    () -> assertTrue(unrelated.isPlaying()),
                    () -> assertEquals(1f, unrelated.getVolume()),
                    () -> assertEquals(1f, AL10.alGetSourcef(unrelated.getAlSourceInt(), AL10.AL_GAIN)),
                    () -> assertEquals(17L, otherWave.getLastUsedFrameIndex()),
                    () -> assertEquals(otherWave.getAlBufferInt(), AL10.alGetSourcei(unrelated.getAlSourceInt(), AL10.AL_BUFFER)),
                    () -> assertEquals(AL10.AL_NO_ERROR, AL10.alGetError()));

            ownerAudio.playWaveData(otherWave);
            var rejectedSource = new PlayAudioEvent(ownerAudio, unrelated, null);
            rejectedSource.setVolume(0.25f);
            ownerAudio.play(rejectedSource);
            owner.solveEvents();
            checkCaller.run();
            ownerAudio.runWithOpenAlContext(() -> assertAll(
                    () -> assertTrue(owned.isInitial()),
                    () -> assertNull(owned.getCurrentWaveData()),
                    () -> assertEquals(0, AL10.alGetSourcei(owned.getAlSourceInt(), AL10.AL_BUFFER)),
                    () -> assertEquals(AL10.AL_NO_ERROR, AL10.alGetError())));

            ownerAudio.playWaveData(wave);
            owner.solveEvents();
            checkCaller.run();
            ownerAudio.runWithOpenAlContext(() -> assertAll(
                    () -> assertTrue(owned.isPlaying()),
                    () -> assertSame(wave, owned.getCurrentWaveData()),
                    () -> assertEquals(wave.getAlBufferInt(), AL10.alGetSourcei(owned.getAlSourceInt(), AL10.AL_BUFFER)),
                    () -> assertEquals(AL10.AL_NO_ERROR, AL10.alGetError())));

            var explicitRetry = new PlayAudioEvent(ownerAudio, owned, null);
            explicitRetry.setVolume(0.5f);
            ownerAudio.play(explicitRetry);
            owner.solveEvents();
            checkCaller.run();
            ownerAudio.runWithOpenAlContext(() -> assertAll(
                    () -> assertTrue(owned.isPlaying()),
                    () -> assertEquals(0.5f, AL10.alGetSourcef(owned.getAlSourceInt(), AL10.AL_GAIN)),
                    () -> assertEquals(AL10.AL_NO_ERROR, AL10.alGetError())));
        }
    }

    @Test
    @EnabledIfEnvironmentVariable(named = "CYAN_POTION_NATIVE_AUDIO_TESTS", matches = "true")
    void directBufferBindingRequiresTheSourceContext(@TempDir Path directory) {
        checkDirectBufferBindingContext(directory.resolve("process"), false);
        checkDirectBufferBindingContext(directory.resolve("thread"), true);
    }

    private static void checkDirectBufferBindingContext(Path directory, boolean threadLocal) {
        try (var owner = new GameManager(); var caller = new GameManager(); var stack = MemoryStack.stackPush()) {
            var ownerAudio = owner.getAudioManager();
            var callerAudio = caller.getAudioManager();
            openLoopbackAudio(ownerAudio, stack, true);
            Source owned = playLoopingSource(owner, directory.resolve("owner"), stack);
            WaveData ownedWave = owned.getCurrentWaveData();

            openLoopbackAudio(callerAudio, stack, threadLocal);
            WaveData callerWave = lookupWave(caller, directory.resolve("caller"));
            callerWave.bake(stack.shorts((short) 200, (short) 300), AL10.AL_FORMAT_MONO16, 48_000);
            Source callerSource = callerAudio.useSource(callerWave);
            WaveData replacement = lookupWave(caller, directory.resolve("replacement"));
            replacement.bake(stack.shorts((short) 400, (short) 500), AL10.AL_FORMAT_MONO16, 48_000);
            int sourceName = owned.getAlSourceInt();
            assertEquals(sourceName, callerSource.getAlSourceInt());
            long callerContext = callerAudio.getOpenalContext();

            assertAll(
                    () -> assertThrows(IllegalStateException.class, () -> owned.setCurrentWaveData(replacement)),
                    () -> assertSame(ownedWave, owned.getCurrentWaveData()),
                    () -> assertSame(callerWave, callerSource.getCurrentWaveData()),
                    () -> assertEquals(callerWave.getAlBufferInt(), AL10.alGetSourcei(sourceName, AL10.AL_BUFFER)),
                    () -> assertTrue(callerSource.isInitial()),
                    () -> assertEquals(AL10.AL_NO_ERROR, AL10.alGetError()));

            ownerAudio.runWithOpenAlContext(() -> {
                assertTrue(owned.isPlaying());
                assertEquals(ownedWave.getAlBufferInt(), AL10.alGetSourcei(sourceName, AL10.AL_BUFFER));
                WaveData retry = lookupWave(owner, directory.resolve("retry"));
                retry.bake(stack.shorts((short) 600, (short) 700), AL10.AL_FORMAT_MONO16, 48_000);
                owned.stop();
                owned.play(retry);
                assertTrue(owned.isPlaying());
                assertSame(retry, owned.getCurrentWaveData());
                assertEquals(retry.getAlBufferInt(), AL10.alGetSourcei(sourceName, AL10.AL_BUFFER));
                assertEquals(AL10.AL_NO_ERROR, AL10.alGetError());
            });
            assertAll(
                    () -> assertEquals(callerContext, ALC10.alcGetCurrentContext()),
                    () -> assertEquals(threadLocal ? callerContext : 0L, EXTThreadLocalContext.alcGetThreadContext()),
                    () -> assertEquals(callerWave.getAlBufferInt(), AL10.alGetSourcei(sourceName, AL10.AL_BUFFER)),
                    () -> assertEquals(AL10.AL_NO_ERROR, AL10.alGetError()));
        }
    }

    @Test
    @EnabledIfEnvironmentVariable(named = "CYAN_POTION_NATIVE_AUDIO_TESTS", matches = "true")
    void sourceCloseRejectsTheWrongContextAndCanBeRetried(@TempDir Path directory) {
        checkSourceCloseContext(directory.resolve("process"), false);
        checkSourceCloseContext(directory.resolve("thread"), true);
    }

    private static void checkSourceCloseContext(Path directory, boolean threadLocal) {
        try (var owner = new GameManager(); var caller = new GameManager(); var stack = MemoryStack.stackPush()) {
            AudioManager ownerAudio = owner.getAudioManager();
            AudioManager callerAudio = caller.getAudioManager();
            openLoopbackAudio(ownerAudio, stack, true);
            Source own = playLoopingSource(owner, directory.resolve("owner"), stack);
            Source pooled = playLoopingSource(owner, directory.resolve("bulk"), stack);
            Event completion = ignored -> null;
            own.setPlayOverEvent(completion);
            pooled.setPlayOverEvent(completion);
            int ownerName = own.getAlSourceInt();
            int pooledName = pooled.getAlSourceInt();
            WaveData ownerWave = own.getCurrentWaveData();

            openLoopbackAudio(callerAudio, stack, threadLocal);
            Source unrelated = playLoopingSource(caller, directory.resolve("caller"), stack);
            assertEquals(ownerName, unrelated.getAlSourceInt());
            long callerContext = callerAudio.getOpenalContext();
            var callerDeviceCapabilities = ALC.getCapabilities();
            var callerAudioCapabilities = AL.getCapabilities();
            int callerBuffer = unrelated.getCurrentWaveData().getAlBufferInt();
            Runnable checkCaller = () -> assertAll(
                    () -> assertEquals(callerContext, ALC10.alcGetCurrentContext()),
                    () -> assertEquals(threadLocal ? callerContext : 0L, EXTThreadLocalContext.alcGetThreadContext()),
                    () -> assertSame(callerDeviceCapabilities, ALC.getCapabilities()),
                    () -> assertSame(callerAudioCapabilities, AL.getCapabilities()),
                    () -> assertTrue(AL10.alIsSource(ownerName)),
                    () -> assertTrue(unrelated.isPlaying()),
                    () -> assertEquals(callerBuffer, AL10.alGetSourcei(ownerName, AL10.AL_BUFFER)),
                    () -> assertEquals(AL10.AL_NO_ERROR, AL10.alGetError()));

            AL10.alGetSourcei(0, AL10.AL_SOURCE_STATE);
            assertThrows(IllegalStateException.class, own::close);
            assertEquals(AL10.AL_INVALID_NAME, AL10.alGetError());
            checkCaller.run();
            ownerAudio.runWithOpenAlContext(() -> {
                assertAll(
                        () -> assertEquals(ownerName, own.getAlSourceInt()),
                        () -> assertSame(ownerWave, own.getCurrentWaveData()),
                        () -> assertSame(completion, own.getPlayOverEvent()),
                        () -> assertTrue(own.isPlaying()),
                        () -> assertEquals(ownerWave.getAlBufferInt(), AL10.alGetSourcei(ownerName, AL10.AL_BUFFER)));
                own.close();
                assertAll(
                        () -> assertTrue(own.isClosed()),
                        () -> assertNull(own.getCurrentWaveData()),
                        () -> assertNull(own.getPlayOverEvent()),
                        () -> assertFalse(AL10.alIsSource(ownerName)),
                        () -> assertTrue(AL10.alIsBuffer(ownerWave.getAlBufferInt())),
                        () -> assertTrue(pooled.isPlaying()),
                        () -> assertEquals(AL10.AL_NO_ERROR, AL10.alGetError()));
            });
            own.close();
            checkCaller.run();

            ownerAudio.closeSources();
            checkCaller.run();
            ownerAudio.runWithOpenAlContext(() -> assertAll(
                    () -> assertTrue(pooled.isClosed()),
                    () -> assertNull(pooled.getCurrentWaveData()),
                    () -> assertNull(pooled.getPlayOverEvent()),
                    () -> assertFalse(AL10.alIsSource(pooledName)),
                    () -> assertEquals(AL10.AL_NO_ERROR, AL10.alGetError())));
        }
    }

    private static void checkForeignAudioContextSurvives(Path directory, boolean threadLocal) {
        try (var retiring = new GameManager(); var active = new GameManager(); var stack = MemoryStack.stackPush()) {
            AudioManager retiringAudio = retiring.getAudioManager();
            AudioManager activeAudio = active.getAudioManager();
            openLoopbackAudio(retiringAudio, stack, true);
            Source retiringSource = retiringAudio.useSource();
            openLoopbackAudio(activeAudio, stack, threadLocal);
            var wave = lookupWave(active, directory);
            wave.bake(stack.shorts((short) 300, (short) 400), AL10.AL_FORMAT_MONO16, 48_000);
            Source live = activeAudio.useSource(wave);
            live.setLooping(true);
            live.play();
            int sharedName = live.getAlSourceInt();
            long activeContext = activeAudio.getOpenalContext();
            var activeDeviceCapabilities = ALC.getCapabilities();
            var activeCapabilities = AL.getCapabilities();
            assertNotEquals(retiringAudio.getOpenalContext(), activeContext);
            assertEquals(retiringSource.getAlSourceInt(), sharedName);
            assertTrue(live.isPlaying());

            retiringAudio.close();
            retiringAudio.close();

            assertAll(
                    () -> assertEquals(-1, retiringSource.getAlSourceInt()),
                    () -> assertEquals(-1, retiringAudio.getOpenalContext()),
                    () -> assertEquals(-1, retiringAudio.getOpenalDevice()),
                    () -> assertEquals(activeContext, ALC10.alcGetCurrentContext()),
                    () -> assertEquals(threadLocal ? activeContext : 0, EXTThreadLocalContext.alcGetThreadContext()),
                    () -> assertSame(activeDeviceCapabilities, ALC.getCapabilities()),
                    () -> assertSame(activeCapabilities, AL.getCapabilities()),
                    () -> assertTrue(AL10.alIsSource(sharedName)),
                    () -> assertTrue(live.isPlaying()),
                    () -> assertEquals(AL10.AL_NO_ERROR, AL10.alGetError()));

            activeAudio.pauseAll();
            assertTrue(live.isPaused());
            activeAudio.resumeAll();
            SOFTLoopback.alcRenderSamplesSOFT(activeAudio.getOpenalDevice(), stack.mallocShort(2 * 64), 64);
            assertTrue(live.isPlaying());
            assertTrue(AL10.alIsSource(activeAudio.useSource().getAlSourceInt()));
            assertEquals(AL10.AL_NO_ERROR, AL10.alGetError());
        }
    }

    @Test
    @EnabledIfEnvironmentVariable(named = "CYAN_POTION_NATIVE_AUDIO_TESTS", matches = "true")
    void listenerUpdatesUseTheirOwnOpenAlContext() {
        checkListenerUpdates(false);
        checkListenerUpdates(true);
    }

    private static void checkListenerUpdates(boolean threadLocal) {
        try (var owner = new GameManager(); var caller = new GameManager(); var stack = MemoryStack.stackPush()) {
            AudioManager ownerAudio = owner.getAudioManager();
            AudioManager callerAudio = caller.getAudioManager();
            openLoopbackAudio(ownerAudio, stack, true);
            ownerAudio.setListenerPosition(new Vector3f(1, 2, 3));
            ownerAudio.setListenerVelocity(new Vector3f(4, 5, 6));

            openLoopbackAudio(callerAudio, stack, threadLocal);
            var callerPosition = new Vector3f(7, 8, 9);
            var callerVelocity = new Vector3f(10, 11, 12);
            callerAudio.setListenerPosition(callerPosition);
            callerAudio.setListenerVelocity(callerVelocity);
            long callerContext = callerAudio.getOpenalContext();
            var callerDeviceCapabilities = ALC.getCapabilities();
            var callerAudioCapabilities = AL.getCapabilities();

            var ownerPosition = new Vector3f(13, 14, 15);
            var ownerVelocity = new Vector3f(16, 17, 18);
            ownerAudio.setListenerPosition(ownerPosition);
            ownerAudio.setListenerVelocity(ownerVelocity);
            var projectedPosition = ownerAudio.getListenerPosition().add(100, 0, 0);
            var projectedVelocity = ownerAudio.getListenerVelocity().add(0, 100, 0);
            assertAll(
                    () -> assertEquals(new Vector3f(113, 14, 15), projectedPosition),
                    () -> assertEquals(new Vector3f(16, 117, 18), projectedVelocity),
                    () -> assertEquals(callerContext, ALC10.alcGetCurrentContext()),
                    () -> assertEquals(threadLocal ? callerContext : 0L, EXTThreadLocalContext.alcGetThreadContext()),
                    () -> assertSame(callerDeviceCapabilities, ALC.getCapabilities()),
                    () -> assertSame(callerAudioCapabilities, AL.getCapabilities()),
                    () -> assertEquals(callerPosition, callerAudio.getListenerPosition()),
                    () -> assertEquals(callerVelocity, callerAudio.getListenerVelocity()),
                    () -> assertEquals(callerPosition, readListenerVector(stack, AL10.AL_POSITION)),
                    () -> assertEquals(callerVelocity, readListenerVector(stack, AL10.AL_VELOCITY)),
                    () -> assertEquals(AL10.AL_NO_ERROR, AL10.alGetError()));

            ownerAudio.runWithOpenAlContext(() -> assertAll(
                    () -> assertNotSame(ownerPosition, ownerAudio.getListenerPosition()),
                    () -> assertNotSame(ownerVelocity, ownerAudio.getListenerVelocity()),
                    () -> assertEquals(ownerPosition, ownerAudio.getListenerPosition()),
                    () -> assertEquals(ownerVelocity, ownerAudio.getListenerVelocity()),
                    () -> assertEquals(ownerPosition, readListenerVector(stack, AL10.AL_POSITION)),
                    () -> assertEquals(ownerVelocity, readListenerVector(stack, AL10.AL_VELOCITY)),
                    () -> assertEquals(AL10.AL_NO_ERROR, AL10.alGetError())));
        }
    }

    private static Vector3f readListenerVector(MemoryStack stack, int property) {
        var values = stack.mallocFloat(3);
        AL10.alGetListenerfv(property, values);
        return new Vector3f(values.get(0), values.get(1), values.get(2));
    }

    @Test
    @EnabledIfEnvironmentVariable(named = "CYAN_POTION_NATIVE_AUDIO_TESTS", matches = "true")
    void nonFiniteListenerUpdatesPreserveTheNextPlayback(@TempDir Path directory) {
        checkNonFiniteListenerUpdates(directory, false);
        checkNonFiniteListenerUpdates(directory, true);
    }

    private static void checkNonFiniteListenerUpdates(Path directory, boolean threadLocal) {
        try (var owner = new GameManager(); var caller = new GameManager(); var stack = MemoryStack.stackPush()) {
            AudioManager listener = owner.getAudioManager();
            AudioManager unrelated = caller.getAudioManager();
            openLoopbackAudio(listener, stack, true);
            var position = new Vector3f(1, 2, 3);
            var velocity = new Vector3f(4, 5, 6);
            listener.setListenerPosition(position);
            listener.setListenerVelocity(velocity);
            WaveData wave = lookupWave(owner, directory);
            wave.bake(stack.shorts((short) 100, (short) 200), AL10.AL_FORMAT_MONO16, 48_000);

            openLoopbackAudio(unrelated, stack, threadLocal);
            var callerPosition = new Vector3f(7, 8, 9);
            var callerVelocity = new Vector3f(10, 11, 12);
            unrelated.setListenerPosition(callerPosition);
            unrelated.setListenerVelocity(callerVelocity);
            long callerContext = unrelated.getOpenalContext();
            assertAll(
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> listener.setListenerPosition(new Vector3f(Float.NaN, 2, 3))),
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> listener.setListenerVelocity(new Vector3f(4, Float.NEGATIVE_INFINITY, 6))),
                    () -> assertEquals(position, listener.getListenerPosition()),
                    () -> assertEquals(velocity, listener.getListenerVelocity()),
                    () -> listener.runWithOpenAlContext(() -> {
                        assertEquals(position, readListenerVector(stack, AL10.AL_POSITION));
                        assertEquals(velocity, readListenerVector(stack, AL10.AL_VELOCITY));
                        Source source = listener.useSource(wave);
                        source.play();
                        assertTrue(source.isPlaying());
                        assertEquals(AL10.AL_NO_ERROR, AL10.alGetError());
                    }));

            var nextPosition = new Vector3f(13, 14, 15);
            listener.setListenerPosition(nextPosition);
            listener.runWithOpenAlContext(() -> assertEquals(nextPosition, readListenerVector(stack, AL10.AL_POSITION)));
            assertAll(
                    () -> assertEquals(nextPosition, listener.getListenerPosition()),
                    () -> assertEquals(callerContext, ALC10.alcGetCurrentContext()),
                    () -> assertEquals(threadLocal ? callerContext : 0L, EXTThreadLocalContext.alcGetThreadContext()),
                    () -> assertEquals(callerPosition, readListenerVector(stack, AL10.AL_POSITION)),
                    () -> assertEquals(callerVelocity, readListenerVector(stack, AL10.AL_VELOCITY)),
                    () -> assertEquals(AL10.AL_NO_ERROR, AL10.alGetError()));
        }
    }

    @Test
    @EnabledIfEnvironmentVariable(named = "CYAN_POTION_NATIVE_AUDIO_TESTS", matches = "true")
    void failedInitializationReleasesItsDeviceAndRestoresTheCaller(@TempDir Path directory) {
        checkFailedInitialization(directory.resolve("process"), false);
        checkFailedInitialization(directory.resolve("thread"), true);
    }

    private static void checkFailedInitialization(Path directory, boolean threadLocal) {
        try (var caller = new GameManager(); var stack = MemoryStack.stackPush()) {
            AudioManager callerAudio = caller.getAudioManager();
            openLoopbackAudio(callerAudio, stack, threadLocal);
            Source playing = playLoopingSource(caller, directory, stack);
            long callerContext = callerAudio.getOpenalContext();
            var callerDeviceCapabilities = ALC.getCapabilities();
            var callerAudioCapabilities = AL.getCapabilities();
            var expected = new IllegalStateException("test listener initialization failure");
            var startup = new AudioManager(null) {
                private boolean listenerFailureTriggered;

                @Override
                public void setListenerVelocity(Vector3f value) {
                    if (!listenerFailureTriggered) {
                        listenerFailureTriggered = true;
                        throw expected;
                    }
                    super.setListenerVelocity(value);
                }
            };
            try {
                RuntimeException failure = assertThrows(RuntimeException.class, startup::init);
                assertAll(
                        () -> assertEquals(-1L, startup.getOpenalContext()),
                        () -> assertEquals(-1L, startup.getOpenalDevice()),
                        () -> assertNull(startup.getListenerPosition()),
                        () -> assertNull(startup.getListenerVelocity()),
                        () -> assertEquals(callerContext, ALC10.alcGetCurrentContext()),
                        () -> assertEquals(threadLocal ? callerContext : 0L, EXTThreadLocalContext.alcGetThreadContext()),
                        () -> assertSame(callerDeviceCapabilities, ALC.getCapabilities()),
                        () -> assertSame(callerAudioCapabilities, AL.getCapabilities()),
                        () -> assertTrue(playing.isPlaying()),
                        () -> assertEquals(AL10.AL_NO_ERROR, AL10.alGetError()));

                if (startup.listenerFailureTriggered) {
                    assertSame(expected, failure);
                    startup.init();
                    assertEquals(startup.getOpenalContext(), ALC10.alcGetCurrentContext());
                    assertTrue(AL10.alIsSource(startup.useSource().getAlSourceInt()));
                    assertEquals(AL10.AL_NO_ERROR, AL10.alGetError());
                }
            } finally {
                startup.close();
            }
        }
    }

    private static void openLoopbackAudio(AudioManager audio, MemoryStack stack, boolean threadLocal) {
        long device = SOFTLoopback.alcLoopbackOpenDeviceSOFT((ByteBuffer) null);
        assertNotEquals(0, device);
        audio.setOpenalDevice(device);
        var deviceCapabilities = ALC.createCapabilities(device);
        long context = ALC10.alcCreateContext(device, stack.ints(
                SOFTLoopback.ALC_FORMAT_CHANNELS_SOFT, SOFTLoopback.ALC_STEREO_SOFT,
                SOFTLoopback.ALC_FORMAT_TYPE_SOFT, SOFTLoopback.ALC_SHORT_SOFT,
                ALC10.ALC_FREQUENCY, 48_000, 0));
        assertNotEquals(0, context);
        audio.setOpenalContext(context);
        assertTrue(threadLocal ? EXTThreadLocalContext.alcSetThreadContext(context)
                : ALC10.alcMakeContextCurrent(context));
        AL.createCapabilities(deviceCapabilities);
    }

    private void checkShutdownOrder(Path directory, boolean threadLocal) {
        GameManager game = new GameManager();
        AudioManager audio = game.getAudioManager();
        long device = SOFTLoopback.alcLoopbackOpenDeviceSOFT((ByteBuffer) null);
        assertNotEquals(0L, device);
        var library = ALC.getFunctionProvider();
        audio.setOpenalDevice(device);
        try (MemoryStack stack = MemoryStack.stackPush()) {
            var deviceCapabilities = ALC.createCapabilities(device);
            long context = ALC10.alcCreateContext(device, stack.ints(
                    SOFTLoopback.ALC_FORMAT_CHANNELS_SOFT, SOFTLoopback.ALC_STEREO_SOFT,
                    SOFTLoopback.ALC_FORMAT_TYPE_SOFT, SOFTLoopback.ALC_SHORT_SOFT,
                    ALC10.ALC_FREQUENCY, 48000, 0));
            assertNotEquals(0L, context);
            audio.setOpenalContext(context);
            assertTrue(threadLocal ? EXTThreadLocalContext.alcSetThreadContext(context)
                    : ALC10.alcMakeContextCurrent(context));
            AL.createCapabilities(deviceCapabilities);
            LongSupplier currentContext = threadLocal ? EXTThreadLocalContext::alcGetThreadContext
                    : ALC10::alcGetCurrentContext;

            var resources = game.getResourceManager();
            var key = ResourceInfo.of(WaveData.class, WaveData.STRING_MUSIC,
                    directory.resolve("playing.wav").toUri().toString());
            int[] releaseEvidence = {0, -1, -1};
            WaveData waveData = new WaveData(resources, key) {
                @Override
                public void forceClose() {
                    releaseEvidence[0]++;
                    if (currentContext.getAsLong() == context) {
                        int buffer = getAlBufferInt();
                        super.forceClose();
                        releaseEvidence[1] = AL10.alGetError();
                        releaseEvidence[2] = AL10.alIsBuffer(buffer) ? 1 : 0;
                    }
                }
            };
            resources.putResource(key, waveData);
            waveData.bake(stack.shorts((short) 300, (short) 400), AL10.AL_FORMAT_MONO16, 48000);
            Source source = audio.useSource(waveData);
            source.setLooping(true);
            source.play();
            assertTrue(source.isPlaying());
            Source idle = audio.useSource();
            audio.gc();

            game.close();

            assertEquals(AL10.AL_NO_ERROR, releaseEvidence[1], "buffer must be deleted while its context is current");
            assertEquals(0, releaseEvidence[2], "the OpenAL buffer must no longer exist");
            assertEquals(1, releaseEvidence[0]);
            assertEquals(-1, source.getAlSourceInt());
            assertEquals(-1, idle.getAlSourceInt());
            assertEquals(-1, audio.getOpenalContext());
            assertEquals(-1, audio.getOpenalDevice());
            assertSame(library, ALC.getFunctionProvider());
            assertEquals(0, ALC10.alcGetCurrentContext());
            assertThrows(IllegalStateException.class, AL::getCapabilities);
        } finally {
            if (audio.getOpenalDevice() != -1) {
                game.close();
            }
            AL.setCurrentProcess(null);
        }
    }
}
