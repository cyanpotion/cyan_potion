package com.xenoamess.cyan_potion.base.render;

import com.xenoamess.cyan_potion.base.GameManager;
import com.xenoamess.cyan_potion.base.GameWindow;
import com.xenoamess.cyan_potion.base.setting_file.GameSettings;
import com.xenoamess.multi_language.MultiLanguageStructure;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.junit.jupiter.api.io.TempDir;
import org.lwjgl.opengl.GL;
import org.lwjgl.system.MemoryUtil;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

import static com.xenoamess.multi_language.MultiLanguageStructure.ENGLISH;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;
import static org.lwjgl.glfw.GLFW.GLFW_DECORATED;
import static org.lwjgl.glfw.GLFW.GLFW_FALSE;
import static org.lwjgl.glfw.GLFW.glfwSetWindowAttrib;
import static org.lwjgl.glfw.GLFW.glfwSetWindowSize;
import static org.lwjgl.glfw.GLFW.glfwWaitEventsTimeout;
import static org.lwjgl.opengl.GL11.GL_ALPHA_SCALE;
import static org.lwjgl.opengl.GL11.GL_BACK;
import static org.lwjgl.opengl.GL11.GL_BLUE_BIAS;
import static org.lwjgl.opengl.GL11.GL_COLOR_BUFFER_BIT;
import static org.lwjgl.opengl.GL11.GL_DITHER;
import static org.lwjgl.opengl.GL11.GL_FRONT;
import static org.lwjgl.opengl.GL11.GL_MAP_COLOR;
import static org.lwjgl.opengl.GL11.GL_NO_ERROR;
import static org.lwjgl.opengl.GL11.GL_PACK_ALIGNMENT;
import static org.lwjgl.opengl.GL11.GL_PACK_ROW_LENGTH;
import static org.lwjgl.opengl.GL11.GL_PACK_SKIP_PIXELS;
import static org.lwjgl.opengl.GL11.GL_PACK_SKIP_ROWS;
import static org.lwjgl.opengl.GL11.GL_PACK_SWAP_BYTES;
import static org.lwjgl.opengl.GL11.GL_READ_BUFFER;
import static org.lwjgl.opengl.GL11.GL_RED_SCALE;
import static org.lwjgl.opengl.GL11.GL_RGBA8;
import static org.lwjgl.opengl.GL11.GL_SCISSOR_TEST;
import static org.lwjgl.opengl.GL11.GL_TRUE;
import static org.lwjgl.opengl.GL11.glClear;
import static org.lwjgl.opengl.GL11.glClearColor;
import static org.lwjgl.opengl.GL11.glDisable;
import static org.lwjgl.opengl.GL11.glDrawBuffer;
import static org.lwjgl.opengl.GL11.glEnable;
import static org.lwjgl.opengl.GL11.glFinish;
import static org.lwjgl.opengl.GL11.glGetBoolean;
import static org.lwjgl.opengl.GL11.glGetError;
import static org.lwjgl.opengl.GL11.glGetFloat;
import static org.lwjgl.opengl.GL11.glGetInteger;
import static org.lwjgl.opengl.GL11.glPixelStorei;
import static org.lwjgl.opengl.GL11.glPixelTransferf;
import static org.lwjgl.opengl.GL11.glPixelTransferi;
import static org.lwjgl.opengl.GL11.glReadBuffer;
import static org.lwjgl.opengl.GL11.glScissor;
import static org.lwjgl.opengl.GL15.GL_STREAM_READ;
import static org.lwjgl.opengl.GL15.glBindBuffer;
import static org.lwjgl.opengl.GL15.glBufferData;
import static org.lwjgl.opengl.GL15.glDeleteBuffers;
import static org.lwjgl.opengl.GL15.glGenBuffers;
import static org.lwjgl.opengl.GL21.GL_PIXEL_PACK_BUFFER;
import static org.lwjgl.opengl.GL21.GL_PIXEL_PACK_BUFFER_BINDING;
import static org.lwjgl.opengl.GL30.GL_COLOR_ATTACHMENT0;
import static org.lwjgl.opengl.GL30.GL_DRAW_FRAMEBUFFER;
import static org.lwjgl.opengl.GL30.GL_DRAW_FRAMEBUFFER_BINDING;
import static org.lwjgl.opengl.GL30.GL_FRAMEBUFFER;
import static org.lwjgl.opengl.GL30.GL_FRAMEBUFFER_COMPLETE;
import static org.lwjgl.opengl.GL30.GL_READ_FRAMEBUFFER;
import static org.lwjgl.opengl.GL30.GL_READ_FRAMEBUFFER_BINDING;
import static org.lwjgl.opengl.GL30.GL_RENDERBUFFER;
import static org.lwjgl.opengl.GL30.glBindFramebuffer;
import static org.lwjgl.opengl.GL30.glBindRenderbuffer;
import static org.lwjgl.opengl.GL30.glCheckFramebufferStatus;
import static org.lwjgl.opengl.GL30.glDeleteFramebuffers;
import static org.lwjgl.opengl.GL30.glDeleteRenderbuffers;
import static org.lwjgl.opengl.GL30.glFramebufferRenderbuffer;
import static org.lwjgl.opengl.GL30.glGenFramebuffers;
import static org.lwjgl.opengl.GL30.glGenRenderbuffers;
import static org.lwjgl.opengl.GL30.glRenderbufferStorage;

class NativeFramebufferCaptureTest {
    @Test
    void rejectsAWindowWithoutADrawableFramebuffer() {
        GameWindow window = new GameWindow(new GameManager());
        assertThrows(IllegalStateException.class, () -> FramebufferCapture.readBackBuffer(window, true));
    }

    @Test
    @EnabledIfEnvironmentVariable(named = "CYAN_POTION_VIDEO_TESTS", matches = "true")
    void recordsTheOpenGlFrameInTheCorrectOrientation(@TempDir Path directory) throws Exception {
        Path output = directory.resolve("colored-window.mp4");
        String encoder = System.getProperty(VideoRecorder.ENCODER_PROPERTY, "ffmpeg");
        String previous = System.getProperty(VideoRecorder.OUTPUT_PROPERTY);
        VideoRecorder recorder;
        try {
            System.setProperty(VideoRecorder.OUTPUT_PROPERTY, output.toString());
            recorder = VideoRecorder.fromSystemProperties();
        } finally {
            if (previous == null) System.clearProperty(VideoRecorder.OUTPUT_PROPERTY);
            else System.setProperty(VideoRecorder.OUTPUT_PROPERTY, previous);
        }
        try (GameWindow window = createWindow(); recorder) {
            window.init();
            window.showWindow();
            paintBackBuffer(window.getFramebufferWidth(), window.getFramebufferHeight());
            recorder.capture(window);
        }
        assertTrue(Files.size(output) > 0);
        Path decoded = directory.resolve("decoded.png");
        Process decoder = new ProcessBuilder(encoder, "-nostdin", "-loglevel", "error", "-i", output.toString(),
            "-frames:v", "1", decoded.toString()).redirectError(ProcessBuilder.Redirect.INHERIT).start();
        try {
            assertTrue(decoder.waitFor(10, TimeUnit.SECONDS));
            assertEquals(0, decoder.exitValue());
        } finally {
            if (decoder.isAlive()) decoder.destroyForcibly();
        }
        BufferedImage image = ImageIO.read(decoded.toFile());
        int x = image.getWidth() / 2;
        int top = image.getRGB(x, image.getHeight() / 4);
        int bottom = image.getRGB(x, image.getHeight() * 3 / 4);
        assertTrue((top & 255) > 220 && ((top >>> 16) & 255) < 35, "The top of the video should be blue");
        assertTrue(((bottom >>> 16) & 255) > 220 && (bottom & 255) < 35, "The bottom of the video should be red");
    }

    @Test
    @EnabledIfEnvironmentVariable(named = "CYAN_POTION_NATIVE_TESTS", matches = "true")
    void capturesRawColorsAndRestoresLegacyColorTransfer() {
        try (GameWindow window = createWindow()) {
            window.init();
            window.showWindow();
            var capabilities = GL.getCapabilities();
            assumeTrue(capabilities.glPixelTransferf != 0 && capabilities.glPixelTransferi != 0,
                    "Color transfer sentinels require a compatibility context");

            int width = window.getFramebufferWidth();
            int height = window.getFramebufferHeight();
            paintBackBuffer(width, height);
            glPixelTransferf(GL_RED_SCALE, 0.5f);
            glPixelTransferf(GL_BLUE_BIAS, 0.25f);
            glPixelTransferf(GL_ALPHA_SCALE, 0.5f);
            BufferedImage scaled = FramebufferCapture.readBackBuffer(window, true);

            glPixelTransferi(GL_MAP_COLOR, GL_TRUE);
            BufferedImage mapped = FramebufferCapture.readBackBuffer(window, true);
            assertAll(
                    () -> assertPixels(scaled, width, height, BufferedImage.TYPE_INT_ARGB, 0xC00000FF, 0x40FF0000),
                    () -> assertPixels(mapped, width, height, BufferedImage.TYPE_INT_ARGB, 0xC00000FF, 0x40FF0000),
                    () -> assertEquals(0.5f, glGetFloat(GL_RED_SCALE)),
                    () -> assertEquals(0.25f, glGetFloat(GL_BLUE_BIAS)),
                    () -> assertEquals(0.5f, glGetFloat(GL_ALPHA_SCALE)),
                    () -> assertTrue(glGetBoolean(GL_MAP_COLOR)),
                    () -> assertEquals(GL_NO_ERROR, glGetError()));
        }
    }

    @Test
    @EnabledIfEnvironmentVariable(named = "CYAN_POTION_NATIVE_TESTS", matches = "true")
    void capturesTheDefaultBackBufferAndRestoresPackAndFramebufferState() {
        GameWindow window = createWindow();
        try {
            window.setRealWindowSize(161, 90);
            window.init();
            window.showWindow();
            assumeTrue(GL.getCapabilities().OpenGL30, "The state sentinels require core framebuffer bindings");

            int width = window.getFramebufferWidth();
            int height = window.getFramebufferHeight();
            paintBackBuffer(width, height);
            verifyTightlyPackedRows(window, width, height);
            verifyWithStateSentinels(window, width, height);
            assertEquals(GL_NO_ERROR, glGetError());
        } finally {
            window.close();
        }
    }

    @Test
    @EnabledIfEnvironmentVariable(named = "CYAN_POTION_NATIVE_TESTS", matches = "true")
    void benchmarksRepeatedNativeReadbackAndKeepsEncodedFramesIndependentAfterResize() throws Exception {
        try (GameWindow window = createWindow()) {
            window.setRealWindowSize(1280, 800);
            window.init();
            window.showWindow();
            measureReadback(window);
            int width = window.getFramebufferWidth();
            int height = window.getFramebufferHeight();
            var held = FramebufferCapture.readBackBuffer(window, true);
            var releaseEncoder = new CompletableFuture<Void>();
            var png = releaseEncoder.thenApplyAsync(ignored -> encodePng(held));
            try {
                glfwSetWindowAttrib(window.getWindow(), GLFW_DECORATED, GLFW_FALSE);
                glfwSetWindowSize(window.getWindow(), 3840, 2160);
                for (int i = 0; i < 50 && window.getFramebufferWidth() == width; i++) {
                    glfwWaitEventsTimeout(0.02);
                }
                assertTrue(window.isFramebufferDrawable());
                assertTrue(width != window.getFramebufferWidth() || height != window.getFramebufferHeight());
                glClearColor(0f, 1f, 0f, 1f);
                glClear(GL_COLOR_BUFFER_BIT);
                releaseEncoder.complete(null);
                var current = FramebufferCapture.readBackBuffer(window, false);
                assertEquals(0xFF00FF00, current.getRGB(0, 0));
                var encoded = ImageIO.read(new ByteArrayInputStream(png.get(20, TimeUnit.SECONDS)));
                assertPixels(encoded, width, height, encoded.getType(), 0xC00000FF, 0x40FF0000);
                measureReadback(window);
            } finally {
                releaseEncoder.cancel(false);
            }
        }
    }

    private static void measureReadback(GameWindow window) {
        int width = window.getFramebufferWidth();
        int height = window.getFramebufferHeight();
        paintBackBuffer(width, height);
        int count = width * height;
        long[] fresh = new long[12];
        long[] reused = new long[12];
        long[] read = new long[12];
        long[] copy = new long[12];
        for (int i = -4; i < fresh.length; i++) {
            long start = System.nanoTime();
            var pixels = MemoryUtil.memCallocInt(count);
            BufferedImage reference;
            long readEnd;
            long copyEnd;
            try {
                FramebufferCapture.readPackedBackBuffer(window, pixels);
                readEnd = System.nanoTime();
                reference = FramebufferCapture.copyTopDown(width, height, pixels, true);
                copyEnd = System.nanoTime();
            } finally {
                MemoryUtil.memFree(pixels);
            }
            long transferred = System.nanoTime();
            var actual = FramebufferCapture.readBackBuffer(window, true);
            long captured = System.nanoTime();
            assertPixels(actual, width, height, BufferedImage.TYPE_INT_ARGB, 0xC00000FF, 0x40FF0000);
            assertEquals(reference.getRGB(width / 2, 0), actual.getRGB(width / 2, 0));
            if (i >= 0) {
                fresh[i] = transferred - start;
                reused[i] = captured - transferred;
                read[i] = readEnd - start;
                copy[i] = copyEnd - readEnd;
            }
        }
        var frame = FramebufferCapture.readBackBuffer(window, true);
        long start = System.nanoTime();
        byte[] png = encodePng(frame);
        double encode = (System.nanoTime() - start) / 1e6;
        System.out.printf(Locale.ROOT,
                "readback %dx%d native scratch=%d B, P95 ms fresh=%.3f reused=%.3f read=%.3f copy=%.3f PNG=%.3f (%d B)%n",
                width, height, (long) count * Integer.BYTES, p95(fresh), p95(reused), p95(read), p95(copy), encode, png.length);
    }

    private static double p95(long[] samples) {
        Arrays.sort(samples);
        return samples[(int) Math.ceil(samples.length * .95) - 1] / 1e6;
    }

    private static byte[] encodePng(BufferedImage frame) {
        try {
            return FramebufferCapture.encodePng(frame);
        } catch (IOException failure) {
            throw new java.io.UncheckedIOException(failure);
        }
    }

    private static void paintBackBuffer(int width, int height) {
        glDrawBuffer(GL_BACK);
        glDisable(GL_DITHER);
        glClearColor(1f, 0f, 0f, 64f / 255f);
        glClear(GL_COLOR_BUFFER_BIT);
        glEnable(GL_SCISSOR_TEST);
        glScissor(0, height / 2, width, height - height / 2);
        glClearColor(0f, 0f, 1f, 192f / 255f);
        glClear(GL_COLOR_BUFFER_BIT);
        glDisable(GL_SCISSOR_TEST);
    }

    private static void verifyTightlyPackedRows(GameWindow window, int width, int height) {
        glEnable(GL_SCISSOR_TEST);
        glScissor(width - 1, 0, 1, height);
        glClearColor(0f, 1f, 0f, 128f / 255f);
        glClear(GL_COLOR_BUFFER_BIT);
        glDisable(GL_SCISSOR_TEST);
        for (int alignment : new int[]{4, 1, 2, 8}) {
            glPixelStorei(GL_PACK_ALIGNMENT, alignment);
            BufferedImage image = FramebufferCapture.readBackBuffer(window, true);
            assertPixels(image, width, height, BufferedImage.TYPE_INT_ARGB, 0xC00000FF, 0x40FF0000);
            for (int y = 0; y < height; y++) {
                assertEquals(0x8000FF00, image.getRGB(width - 1, y), "last pixel in row " + y);
            }
            assertEquals(alignment, glGetInteger(GL_PACK_ALIGNMENT));
            assertEquals(GL_BACK, glGetInteger(GL_READ_BUFFER));
            assertEquals(GL_NO_ERROR, glGetError());
        }
    }

    private static void verifyWithStateSentinels(GameWindow window, int width, int height) {
        int packBuffer = glGenBuffers();
        int readFramebuffer = glGenFramebuffers();
        int drawFramebuffer = glGenFramebuffers();
        int readColor = glGenRenderbuffers();
        try {
            glReadBuffer(GL_FRONT);
            glBindFramebuffer(GL_READ_FRAMEBUFFER, readFramebuffer);
            glBindRenderbuffer(GL_RENDERBUFFER, readColor);
            glRenderbufferStorage(GL_RENDERBUFFER, GL_RGBA8, 1, 1);
            glFramebufferRenderbuffer(GL_READ_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_RENDERBUFFER, readColor);
            glReadBuffer(GL_COLOR_ATTACHMENT0);
            assertEquals(GL_FRAMEBUFFER_COMPLETE, glCheckFramebufferStatus(GL_READ_FRAMEBUFFER));
            glBindFramebuffer(GL_DRAW_FRAMEBUFFER, drawFramebuffer);

            glBindBuffer(GL_PIXEL_PACK_BUFFER, packBuffer);
            glBufferData(GL_PIXEL_PACK_BUFFER, 64, GL_STREAM_READ);
            int rowLength = width / 2;
            glPixelStorei(GL_PACK_ALIGNMENT, 8);
            glPixelStorei(GL_PACK_ROW_LENGTH, rowLength);
            glPixelStorei(GL_PACK_SKIP_ROWS, 1);
            glPixelStorei(GL_PACK_SKIP_PIXELS, 2);
            glPixelStorei(GL_PACK_SWAP_BYTES, GL_TRUE);

            BufferedImage alpha = FramebufferCapture.readBackBuffer(window, true);
            BufferedImage opaque = FramebufferCapture.readBackBuffer(window, false);
            assertPixels(alpha, width, height, BufferedImage.TYPE_INT_ARGB, 0xC00000FF, 0x40FF0000);
            assertPixels(opaque, width, height, BufferedImage.TYPE_INT_RGB, 0xFF0000FF, 0xFFFF0000);
            assertNotSame(alpha.getRaster().getDataBuffer(), opaque.getRaster().getDataBuffer());
            if (GL.getCapabilities().OpenGL32) {
                verifyVideoReadbackWithStateSentinels(window, width, height, packBuffer);
            }

            assertEquals(readFramebuffer, glGetInteger(GL_READ_FRAMEBUFFER_BINDING));
            assertEquals(drawFramebuffer, glGetInteger(GL_DRAW_FRAMEBUFFER_BINDING));
            assertEquals(GL_COLOR_ATTACHMENT0, glGetInteger(GL_READ_BUFFER));
            assertEquals(packBuffer, glGetInteger(GL_PIXEL_PACK_BUFFER_BINDING));
            assertEquals(8, glGetInteger(GL_PACK_ALIGNMENT));
            assertEquals(rowLength, glGetInteger(GL_PACK_ROW_LENGTH));
            assertEquals(1, glGetInteger(GL_PACK_SKIP_ROWS));
            assertEquals(2, glGetInteger(GL_PACK_SKIP_PIXELS));
            assertEquals(GL_TRUE, glGetInteger(GL_PACK_SWAP_BYTES));
            glBindFramebuffer(GL_READ_FRAMEBUFFER, 0);
            assertEquals(GL_FRONT, glGetInteger(GL_READ_BUFFER));
        } finally {
            glBindFramebuffer(GL_FRAMEBUFFER, 0);
            glBindRenderbuffer(GL_RENDERBUFFER, 0);
            glBindBuffer(GL_PIXEL_PACK_BUFFER, 0);
            glDeleteFramebuffers(readFramebuffer);
            glDeleteFramebuffers(drawFramebuffer);
            glDeleteRenderbuffers(readColor);
            glDeleteBuffers(packBuffer);
        }
    }

    private static void verifyVideoReadbackWithStateSentinels(GameWindow window, int width, int height,
                                                              int callerBuffer) {
        var pixels = MemoryUtil.memAlloc(width * height * Integer.BYTES).order(ByteOrder.nativeOrder());
        try (var readback = new VideoFrameReadback()) {
            readback.queue(window, pixels.remaining());
            assertEquals(callerBuffer, glGetInteger(GL_PIXEL_PACK_BUFFER_BINDING));
            glFinish();
            assertTrue(readback.copyWhenReady(pixels));
            assertEquals(callerBuffer, glGetInteger(GL_PIXEL_PACK_BUFFER_BINDING));
            var image = FramebufferCapture.copyTopDown(width, height, pixels.asIntBuffer(), true);
            assertPixels(image, width, height, BufferedImage.TYPE_INT_ARGB, 0xC00000FF, 0x40FF0000);
            readback.queue(window, pixels.remaining());
        } finally {
            MemoryUtil.memFree(pixels);
        }
    }

    private static void assertPixels(BufferedImage image, int width, int height, int type, int top, int bottom) {
        assertEquals(type, image.getType());
        assertEquals(width, image.getWidth());
        assertEquals(height, image.getHeight());
        assertEquals(top, image.getRGB(width / 2, 0));
        assertEquals(bottom, image.getRGB(width / 2, height - 1));
    }

    private static GameWindow createWindow() {
        GameManager manager = new GameManager() {
            private final GameWindow window = new GameWindow(this);

            @Override
            public GameWindow getGameWindow() {
                return window;
            }
        };
        Path assets = Path.of("resources");
        if (!Files.isDirectory(assets)) {
            assets = Path.of("../../resources").normalize();
        }
        GameSettings settings = new GameSettings(null);
        settings.setTitleTextID("framebuffer-capture-test");
        settings.setIconFilePath(assets.resolve("www/icon/icon.png").toUri().toString());
        settings.setShaderFolderPath(assets.resolve("shaders").toUri().toString());
        manager.getDataCenter().setGameSettings(settings);
        MultiLanguageStructure text = new MultiLanguageStructure();
        text.putText(ENGLISH, "framebuffer-capture-test", "Framebuffer capture test");
        text.setCurrentLanguage(ENGLISH);
        manager.getDataCenter().setTextStructure(text);
        GameWindow window = manager.getGameWindow();
        window.setLogicWindowSize(160, 90);
        window.setRealWindowSize(96, 64);
        return window;
    }
}
