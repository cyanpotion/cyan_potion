package com.xenoamess.cyan_potion.base.modified_sources.org.newdawn.slick.openal;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.lwjgl.openal.AL10;

import javax.sound.sampled.AudioFileFormat;
import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioInputStream;
import javax.sound.sampled.AudioSystem;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class WaveDataDecodingTest {
    @Test
    void preservesLittleEndianWavSamples(@TempDir Path directory) throws IOException {
        assertNativePcm(directory.resolve("mono.wav"), AudioFileFormat.Type.WAVE, ByteOrder.LITTLE_ENDIAN, 1);
        assertNativePcm(directory.resolve("stereo.wav"), AudioFileFormat.Type.WAVE, ByteOrder.LITTLE_ENDIAN, 2);
    }

    @Test
    void preservesBigEndianAiffSamples(@TempDir Path directory) throws IOException {
        assertNativePcm(directory.resolve("mono.aiff"), AudioFileFormat.Type.AIFF, ByteOrder.BIG_ENDIAN, 1);
        assertNativePcm(directory.resolve("stereo.aiff"), AudioFileFormat.Type.AIFF, ByteOrder.BIG_ENDIAN, 2);
    }

    private static void assertNativePcm(Path file, AudioFileFormat.Type fileType, ByteOrder sourceOrder, int channels)
            throws IOException {
        short[] expected = {0x1234, (short) 0xdcbb, 0x2103, (short) 0xb001};
        ByteBuffer bytes = ByteBuffer.allocate(expected.length * Short.BYTES).order(sourceOrder);
        bytes.asShortBuffer().put(expected);
        AudioFormat format = new AudioFormat(48_000, 16, channels, true, sourceOrder == ByteOrder.BIG_ENDIAN);
        try (var stream = new AudioInputStream(
                new ByteArrayInputStream(bytes.array()), format, expected.length / channels)) {
            assertTrue(AudioSystem.write(stream, fileType, file.toFile()) > 0);
        }

        WaveData decoded = WaveData.create(file.toUri().toURL());
        assertNotNull(decoded);
        assertEquals(channels == 1 ? AL10.AL_FORMAT_MONO16 : AL10.AL_FORMAT_STEREO16, decoded.format);
        assertEquals(48_000, decoded.sampleRate);
        assertEquals(ByteOrder.nativeOrder(), decoded.data.order());
        var pcm = decoded.data.asShortBuffer();
        short[] actual = new short[pcm.remaining()];
        pcm.get(actual);
        assertArrayEquals(expected, actual);
    }
}
