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
import com.xenoamess.commons.io.FileObjectUtilsx;
import com.xenoamess.commons.main_thread_only.MainThreadOnly;
import com.xenoamess.cyan_potion.base.GameManager;
import com.xenoamess.cyan_potion.base.exceptions.FailedToOpenOggVorbisFileException;
import com.xenoamess.cyan_potion.base.exceptions.UnexpectedBufferClassTypeException;
import com.xenoamess.cyan_potion.base.io.VfsInputStreams;
import com.xenoamess.cyan_potion.base.memory.NormalResource;
import com.xenoamess.cyan_potion.base.memory.ResourceInUseException;
import com.xenoamess.cyan_potion.base.memory.ResourceInfo;
import com.xenoamess.cyan_potion.base.memory.ResourceManager;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.Setter;
import lombok.ToString;
import org.apache.commons.vfs2.FileObject;
import org.lwjgl.openal.AL10;
import org.lwjgl.openal.ALC10;
import org.lwjgl.stb.STBVorbisInfo;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.BufferedInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.Buffer;
import java.nio.ByteBuffer;
import java.nio.FloatBuffer;
import java.nio.IntBuffer;
import java.nio.ShortBuffer;
import java.util.function.Function;

import static org.lwjgl.openal.AL10.AL_FORMAT_MONO16;
import static org.lwjgl.openal.AL10.AL_FORMAT_STEREO16;
import static org.lwjgl.openal.AL10.alDeleteBuffers;
import static org.lwjgl.openal.AL10.alGenBuffers;
import static org.lwjgl.stb.STBVorbis.stb_vorbis_close;
import static org.lwjgl.stb.STBVorbis.stb_vorbis_get_info;
import static org.lwjgl.stb.STBVorbis.stb_vorbis_get_samples_short_interleaved;
import static org.lwjgl.stb.STBVorbis.stb_vorbis_open_memory;
import static org.lwjgl.stb.STBVorbis.stb_vorbis_stream_length_in_samples;

/**
 * <p>WaveData class.</p>
 *
 * @author XenoAmess
 * @version 0.162.3
 */
@EqualsAndHashCode(callSuper = true)
@ToString
public class WaveData extends NormalResource {
    @JsonIgnore
    private static final transient Logger LOGGER =
            LoggerFactory.getLogger(WaveData.class);

    @Getter
    @Setter
    private int alBufferInt = -1;

    @EqualsAndHashCode.Exclude
    @ToString.Exclude
    private long bufferDevice;

    @Getter
    @Setter
    private int format = -1;

    @Getter
    @Setter
    private int sampleRate = -1;

    /**
     * Uploads audio and publishes the new buffer once it can replace the old one.
     *
     * @param data       actual wave data
     * @param format     format of wave data
     * @param sampleRate sample rate of data
     */
    @MainThreadOnly
    public synchronized void bake(Buffer data, int format, int sampleRate) {
        requireNoOpenAlError("Check OpenAL before audio upload");
        long device = currentOpenAlDevice();
        int buffer = alGenBuffers();
        boolean published = false;
        try {
            requireNoOpenAlError("Allocate audio buffer");
            if (buffer == 0) {
                throw new IllegalStateException("OpenAL returned no buffer for " + getResourceInfo());
            }
            alBufferData(buffer, format, data, sampleRate);
            requireNoOpenAlError("Upload audio buffer");
            int bytes = AL10.alGetBufferi(buffer, AL10.AL_SIZE);
            requireNoOpenAlError("Read audio buffer size");
            if (getAlBufferInt() != -1) {
                deleteBuffer("Delete previous audio buffer", device);
            }

            setAlBufferInt(buffer);
            bufferDevice = device;
            setFormat(format);
            setSampleRate(sampleRate);
            setMemorySize(bytes);
            getResourceManager().load(this);
            published = true;
        } finally {
            if (!published && buffer != 0) {
                alDeleteBuffers(buffer);
            }
        }
    }

    /**
     * !!!NOTICE!!!
     * <p>
     * This class shall never build from this constructor directly.
     * You shall always use ResourceManager.fetchResource functions to get this instance.
     *
     * @param resourceManager resource Manager
     * @param resourceInfo    resourceInfo
     * @see ResourceManager
     */
    public WaveData(ResourceManager resourceManager, ResourceInfo<WaveData> resourceInfo) {
        super(resourceManager, resourceInfo);
    }

    /**
     * Constant <code>STRING_MUSIC="music"</code>
     */
    public static final String STRING_MUSIC = "music";
    /**
     * !!!NOTICE!!!
     * This function is used by reflection and don't delete it if you don't know about the plugin mechanism here.
     */
    @SuppressWarnings({"unused", "unchecked"})
    public static final Function<GameManager, Void> PUT_WAVEDATA_LOADER_MUSIC = (GameManager gameManager) -> {
        gameManager.getResourceManager().putResourceLoader(WaveData.class, STRING_MUSIC,
                (WaveData waveData) -> waveData.loadAsMusicWaveData(waveData.getResourceInfo())
        );
        return null;
    };


    /**
     * <p>alBufferData.</p>
     *
     * @param bufferName a int.
     * @param format     a int.
     * @param data       a {@link java.nio.Buffer} object.
     * @param frequency  a int.
     */
    public static void alBufferData(int bufferName, int format, Buffer data,
                                    int frequency) {
        if (data instanceof ByteBuffer) {
            AL10.alBufferData(bufferName, format, (ByteBuffer) data, frequency);
        } else if (data instanceof ShortBuffer) {
            AL10.alBufferData(bufferName, format, (ShortBuffer) data,
                    frequency);
        } else if (data instanceof IntBuffer) {
            AL10.alBufferData(bufferName, format, (IntBuffer) data, frequency);
        } else if (data instanceof FloatBuffer) {
            AL10.alBufferData(bufferName, format, (FloatBuffer) data,
                    frequency);
        } else {
            throw new UnexpectedBufferClassTypeException("Unexpected buffer type here : " + data.getClass().getCanonicalName());
        }
    }

    private void deleteBuffer(String operation, long activeDevice) {
        if (bufferDevice != MemoryUtil.NULL && !belongsToDevice(activeDevice)) {
            throw new IllegalStateException(operation + " requires the OpenAL device that owns " + getResourceInfo());
        }
        alDeleteBuffers(getAlBufferInt());
        int error = AL10.alGetError();
        if (error == AL10.AL_INVALID_OPERATION) {
            throw new ResourceInUseException(operation + " while an OpenAL source holds " + getResourceInfo());
        }
        requireNoOpenAlError(operation, error);
    }

    private void requireNoOpenAlError(String operation) {
        requireNoOpenAlError(operation, AL10.alGetError());
    }

    private void requireNoOpenAlError(String operation, int error) {
        if (error != AL10.AL_NO_ERROR) {
            throw new IllegalStateException(operation + " failed for " + getResourceInfo()
                    + " with OpenAL error 0x" + Integer.toHexString(error));
        }
    }

    /**
     * <p>readVorbis.</p>
     *
     * @param vorbis vorbis
     * @throws com.xenoamess.cyan_potion.base.exceptions.FailedToOpenOggVorbisFileException if any.
     */
    @MainThreadOnly
    public void readVorbis(ByteBuffer vorbis) throws FailedToOpenOggVorbisFileException {
        try (MemoryStack stack = MemoryStack.stackPush()) {
            var error = stack.callocInt(1);
            long decoder = stb_vorbis_open_memory(vorbis, error, null);
            if (decoder == 0) {
                throw new FailedToOpenOggVorbisFileException("Failed to open Ogg Vorbis file. " +
                        "Error: " + error.get(0));
            }
            try {
                STBVorbisInfo info = STBVorbisInfo.malloc(stack);
                stb_vorbis_get_info(decoder, info);
                int channels = info.channels();
                if (channels != 1 && channels != 2) {
                    throw new FailedToOpenOggVorbisFileException("Unsupported Vorbis channel count: " + channels);
                }
                int frames = stb_vorbis_stream_length_in_samples(decoder);
                long samples = (long) frames * channels;
                if (frames <= 0 || info.sample_rate() <= 0 || samples > Integer.MAX_VALUE / Short.BYTES) {
                    throw new FailedToOpenOggVorbisFileException("Invalid Vorbis sample count or rate");
                }
                ShortBuffer pcm = MemoryUtil.memAllocShort((int) samples);
                try {
                    int decodedFrames = stb_vorbis_get_samples_short_interleaved(decoder, channels, pcm);
                    if (decodedFrames <= 0) {
                        throw new FailedToOpenOggVorbisFileException("Vorbis file contains no decodable samples");
                    }
                    pcm.limit(decodedFrames * channels);
                    int format = channels == 1 ? AL_FORMAT_MONO16 : AL_FORMAT_STEREO16;
                    this.bake(pcm, format, info.sample_rate());
                } finally {
                    MemoryUtil.memFree(pcm);
                }
            } finally {
                stb_vorbis_close(decoder);
            }
        }
    }

    /**
     * <p>readVorbis.</p>
     *
     * @param resourceFileObject resourceFileObject
     * @throws com.xenoamess.cyan_potion.base.exceptions.FailedToOpenOggVorbisFileException if any.     if any.
     */
    public void readVorbis(FileObject resourceFileObject) throws FailedToOpenOggVorbisFileException {
        ByteBuffer vorbis = FileObjectUtilsx.loadBuffer(resourceFileObject, true);
        try {
            readVorbis(vorbis);
        } finally {
            MemoryUtil.memFree(vorbis);
        }
    }

    @MainThreadOnly
    private boolean loadAsMusicWaveData(ResourceInfo<WaveData> resourceInfo) {
        if (!getResourceManager().isGameThread()) {
            return false;
        }

        FileObject resourceFileObject = resourceInfo.getFileObject();
        if (resourceFileObject == null) {
            return false;
        }

        com.xenoamess.cyan_potion.base.modified_sources.org.newdawn.slick.openal.WaveData slickWaveData;
        try (InputStream inputStream = new BufferedInputStream(VfsInputStreams.open(resourceFileObject))) {
            slickWaveData = com.xenoamess.cyan_potion.base.modified_sources.org.newdawn.slick.openal.WaveData
                    .create(inputStream);
        } catch (IOException failure) {
            LOGGER.error("Cannot read audio file {}", resourceInfo, failure);
            return false;
        }
        try {
            if (slickWaveData != null) {
                this.bake(slickWaveData.data, slickWaveData.format, slickWaveData.sampleRate);
            } else {
                this.readVorbis(resourceFileObject);
            }
            return true;
        } catch (FailedToOpenOggVorbisFileException | IllegalArgumentException | IllegalStateException failure) {
            LOGGER.error("Cannot load audio file {}", resourceInfo, failure);
            return false;
        }
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public void forceClose() {
        if (getAlBufferInt() == -1) {
            clearBuffer();
            return;
        }
        long activeDevice = currentOpenAlDevice();
        if (belongsToDevice(activeDevice)) {
            releaseBuffer(activeDevice);
        } else {
            getResourceManager().getGameManager().getAudioManager().runWithOpenAlContext(
                    () -> releaseBuffer(currentOpenAlDevice()));
        }
    }

    boolean belongsToDevice(long device) {
        return device != MemoryUtil.NULL && bufferDevice == device;
    }

    synchronized boolean loadForBinding() {
        if (bufferDevice != MemoryUtil.NULL && !belongsToDevice(currentOpenAlDevice())) {
            throw new IllegalStateException("Cannot attach a buffer from another OpenAL device: " + getResourceInfo());
        }
        return load();
    }

    synchronized void discardBufferAfterDeviceClose(long device) {
        if (belongsToDevice(device)) {
            clearBuffer();
            getResourceManager().close(this);
        }
    }

    private void releaseBuffer(long activeDevice) {
        requireNoOpenAlError("Check OpenAL before audio buffer deletion");
        deleteBuffer("Delete audio buffer", activeDevice);
        clearBuffer();
    }

    private void clearBuffer() {
        setAlBufferInt(-1);
        bufferDevice = MemoryUtil.NULL;
        setMemorySize(0);
    }

    private static long currentOpenAlDevice() {
        long context = ALC10.alcGetCurrentContext();
        return context == MemoryUtil.NULL ? MemoryUtil.NULL : ALC10.alcGetContextsDevice(context);
    }
}
