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

    @Test
    void preservesUnsignedEightBitWavSamples(@TempDir Path directory) throws IOException {
        assertUnsignedPcm(directory.resolve("mono8.wav"), AudioFileFormat.Type.WAVE, false, 1);
        assertUnsignedPcm(directory.resolve("stereo8.wav"), AudioFileFormat.Type.WAVE, false, 2);
    }

    @Test
    void normalizesSignedEightBitAiffSamples(@TempDir Path directory) throws IOException {
        assertUnsignedPcm(directory.resolve("mono8.aiff"), AudioFileFormat.Type.AIFF, true, 1);
        assertUnsignedPcm(directory.resolve("stereo8.aiff"), AudioFileFormat.Type.AIFF, true, 2);
    }

    @Test
    void decodesMuLawWavSamples(@TempDir Path directory) throws IOException {
        byte[] encoded = {(byte) 0xff, 0x7f, (byte) 0x80, 0x00};
        short[] expected = {0, 0, 32124, -32124};
        assertCompandedPcm(directory.resolve("mono-ulaw.wav"), AudioFormat.Encoding.ULAW, 1, encoded, expected);
        assertCompandedPcm(directory.resolve("stereo-ulaw.wav"), AudioFormat.Encoding.ULAW, 2, encoded, expected);
    }

    @Test
    void decodesALawWavSamples(@TempDir Path directory) throws IOException {
        byte[] encoded = {(byte) 0xd5, 0x55, (byte) 0xaa, 0x2a};
        short[] expected = {8, -8, 32256, -32256};
        assertCompandedPcm(directory.resolve("mono-alaw.wav"), AudioFormat.Encoding.ALAW, 1, encoded, expected);
        assertCompandedPcm(directory.resolve("stereo-alaw.wav"), AudioFormat.Encoding.ALAW, 2, encoded, expected);
    }

    private static void assertCompandedPcm(Path file, AudioFormat.Encoding encoding, int channels, byte[] input,
                                           short[] expected) throws IOException {
        AudioFormat format = new AudioFormat(encoding, 8_000, 8, channels, channels, 8_000, false);
        WaveData decoded = writeAndDecode(file, AudioFileFormat.Type.WAVE, format, input);
        assertNativeShortSamples(decoded, channels, expected);
    }

    private static void assertUnsignedPcm(Path file, AudioFileFormat.Type fileType, boolean signed, int channels)
            throws IOException {
        byte[] expected = {(byte) 128, 0, 64, 127, (byte) 129, (byte) 192, (byte) 255, (byte) 128};
        byte[] input = signed ? new byte[]{0, -128, -64, -1, 1, 64, 127, 0} : expected;
        AudioFormat format = new AudioFormat(48_000, 8, channels, signed, false);
        WaveData decoded = writeAndDecode(file, fileType, format, input);
        assertEquals(channels == 1 ? AL10.AL_FORMAT_MONO8 : AL10.AL_FORMAT_STEREO8, decoded.format);
        byte[] actual = new byte[decoded.data.remaining()];
        decoded.data.get(actual);
        assertArrayEquals(expected, actual);
    }

    private static void assertNativePcm(Path file, AudioFileFormat.Type fileType, ByteOrder sourceOrder, int channels)
            throws IOException {
        short[] expected = {0x1234, (short) 0xdcbb, 0x2103, (short) 0xb001};
        ByteBuffer bytes = ByteBuffer.allocate(expected.length * Short.BYTES).order(sourceOrder);
        bytes.asShortBuffer().put(expected);
        AudioFormat format = new AudioFormat(48_000, 16, channels, true, sourceOrder == ByteOrder.BIG_ENDIAN);
        WaveData decoded = writeAndDecode(file, fileType, format, bytes.array());
        assertNativeShortSamples(decoded, channels, expected);
    }

    private static void assertNativeShortSamples(WaveData decoded, int channels, short[] expected) {
        assertEquals(channels == 1 ? AL10.AL_FORMAT_MONO16 : AL10.AL_FORMAT_STEREO16, decoded.format);
        assertEquals(ByteOrder.nativeOrder(), decoded.data.order());
        var pcm = decoded.data.asShortBuffer();
        short[] actual = new short[pcm.remaining()];
        pcm.get(actual);
        assertArrayEquals(expected, actual);
    }

    private static WaveData writeAndDecode(Path file, AudioFileFormat.Type fileType, AudioFormat format, byte[] input)
            throws IOException {
        try (var stream = new AudioInputStream(
                new ByteArrayInputStream(input), format, input.length / format.getFrameSize())) {
            assertTrue(AudioSystem.write(stream, fileType, file.toFile()) > 0);
        }
        WaveData decoded = WaveData.create(file.toUri().toURL());
        assertNotNull(decoded);
        assertEquals((int) format.getSampleRate(), decoded.sampleRate);
        return decoded;
    }
}
