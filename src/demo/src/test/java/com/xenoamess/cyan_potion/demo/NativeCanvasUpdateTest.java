package com.xenoamess.cyan_potion.demo;

import com.xenoamess.cyan_potion.base.GameManager;
import com.xenoamess.cyan_potion.base.GameWindow;
import com.xenoamess.cyan_potion.base.render.ArgbCanvas;
import com.xenoamess.cyan_potion.base.render.FramebufferCapture;
import com.xenoamess.cyan_potion.base.render.Texture;
import com.xenoamess.cyan_potion.base.setting_file.GameSettings;
import com.xenoamess.multi_language.MultiLanguageStructure;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL;

import java.awt.AlphaComposite;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;
import java.lang.management.BufferPoolMXBean;
import java.lang.management.ManagementFactory;
import java.lang.ref.Reference;
import java.nio.IntBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Locale;
import java.util.function.IntConsumer;
import java.util.function.LongSupplier;

import static com.xenoamess.multi_language.MultiLanguageStructure.ENGLISH;
import static org.junit.jupiter.api.Assertions.*;
import static org.lwjgl.glfw.GLFW.glfwPollEvents;
import static org.lwjgl.glfw.GLFW.glfwSetWindowSize;
import static org.lwjgl.glfw.GLFW.glfwSwapBuffers;
import static org.lwjgl.glfw.GLFW.glfwSwapInterval;
import static org.lwjgl.glfw.GLFW.glfwWaitEventsTimeout;
import static org.lwjgl.opengl.GL30.*;

/** A repeatable engine-only workload with the whole-canvas path as the visual and transfer reference. */
@EnabledIfEnvironmentVariable(named = "CYAN_POTION_NATIVE_TESTS", matches = "true")
class NativeCanvasUpdateTest {
    private static final int WIDTH = 1280;
    private static final int HEIGHT = 800;
    private static final Rectangle PATCH = new Rectangle(378, 245, 97, 63);
    private static final Rectangle SECOND_PATCH = new Rectangle(1100, 630, 54, 47);
    private static final Rectangle UNION = PATCH.union(SECOND_PATCH);
    private static final int WARMUP = 48;
    private static final int FRAMES = 120;
    private static final long FRAME_BYTES = (long) WIDTH * HEIGHT * Integer.BYTES;
    private static final long PATCH_BYTES = (long) PATCH.width * PATCH.height * Integer.BYTES;

    private enum Motion { STATIC, LOCAL, DISJOINT, FULL }

    @Test
    void comparesCanvasTrafficAndNativePixelsOnBothSidesOfAResize() {
        var manager = createManager();
        try (GameWindow window = manager.getGameWindow()) {
            window.init();
            window.showWindow();
            assertTrue(GL.getCapabilities().OpenGL30);
            glfwSwapInterval(0);
            System.out.println("Canvas OpenGL renderer: " + glGetString(GL_RENDERER));
            int framebuffer = glGenFramebuffers();
            try {
                for (Motion motion : Motion.values()) {
                    compare(manager, window, framebuffer, motion);
                }
            } finally {
                glBindFramebuffer(GL_READ_FRAMEBUFFER, 0);
                glDeleteFramebuffers(framebuffer);
            }
        }
    }

    @Test
    void multipleFourKCanvasesDoNotKeepFullSizeDirectStaging() {
        long before = directBytes();
        var first = new ArgbCanvas(3840, 2160);
        var second = new ArgbCanvas(3840, 2160);
        long increase = directBytes() - before;
        Reference.reachabilityFence(first);
        Reference.reachabilityFence(second);
        assertTrue(increase < 3840L * 2160 * Integer.BYTES);
        System.out.println("Two 4K canvases: direct buffer increase " + increase + " B");
    }

    private static long directBytes() {
        return ManagementFactory.getPlatformMXBeans(BufferPoolMXBean.class).stream()
                .filter(pool -> pool.getName().equals("direct")).mapToLong(BufferPoolMXBean::getMemoryUsed).sum();
    }

    private static void compare(GameManager manager, GameWindow window, int framebuffer, Motion motion) {
        var resources = manager.getResourceManager();
        try (Texture reference = resources.fetchResource(Texture.class, Texture.STRING_PURE_COLOR, "canvas-full", "1,1,1,1");
             Texture retained = resources.fetchResource(Texture.class, Texture.STRING_PURE_COLOR, "canvas-regions", "1,1,1,1")) {
            var full = new FullCanvas(reference);
            var regions = new ArgbCanvas(WIDTH, HEIGHT);
            full.draw(motion, 0);
            full.upload();
            regions.draw(g -> paint(g, motion, 0));
            regions.uploadTo(retained);

            var baseline = run(window, framebuffer, reference, motion, index -> {
                if (motion == Motion.DISJOINT) {
                    full.draw(motion, index, PATCH);
                    full.draw(motion, index, SECOND_PATCH);
                } else {
                    full.draw(motion, index);
                }
            }, () -> switch (motion) {
                case STATIC -> 0;
                case DISJOINT -> full.upload(UNION);
                default -> full.upload();
            });
            var optimized = run(window, framebuffer, retained, motion,
                    index -> {
                        if (motion == Motion.LOCAL || motion == Motion.DISJOINT) {
                            regions.draw(PATCH, g -> paint(g, motion, index));
                            if (motion == Motion.DISJOINT) regions.draw(SECOND_PATCH, g -> paint(g, motion, index));
                        } else {
                            regions.draw(g -> paint(g, motion, index));
                        }
                    }, () -> regions.uploadTo(retained));
            assertTraffic(motion, baseline, optimized);
            System.out.println(baseline.report(motion, motion == Motion.DISJOINT ? "union" : "full"));
            System.out.println(optimized.report(motion, "regions"));

            assertSamePixels(window, framebuffer, reference, retained, false);
            if (motion == Motion.LOCAL) {
                int initialWidth = window.getFramebufferWidth();
                int initialHeight = window.getFramebufferHeight();
                glfwSetWindowSize(window.getWindow(), 803, 493);
                for (int i = 0; i < 50 && window.getFramebufferWidth() == initialWidth; i++) {
                    glfwWaitEventsTimeout(.02);
                }
                assertNotEquals(initialWidth, window.getFramebufferWidth());
                assertNotEquals(initialHeight, window.getFramebufferHeight());
                assertSamePixels(window, framebuffer, reference, retained, true);
            }
            assertEquals(GL_NO_ERROR, glGetError());
        }
    }

    private static void assertTraffic(Motion motion, Sample baseline, Sample optimized) {
        int updates = motion == Motion.STATIC ? 0 : FRAMES;
        long optimizedBytes = switch (motion) {
            case LOCAL -> PATCH_BYTES;
            case DISJOINT -> PATCH_BYTES + (long) SECOND_PATCH.width * SECOND_PATCH.height * Integer.BYTES;
            default -> FRAME_BYTES;
        };
        long baselineBytes = motion == Motion.DISJOINT ? (long) UNION.width * UNION.height * Integer.BYTES : FRAME_BYTES;
        assertEquals(updates, baseline.uploads);
        assertEquals(updates, optimized.uploads);
        assertEquals(updates * baselineBytes, baseline.bytes);
        assertEquals(updates * optimizedBytes, optimized.bytes);
    }

    private static Sample run(GameWindow window, int framebuffer, Texture texture, Motion motion,
                              IntConsumer paint, LongSupplier upload) {
        var sample = new Sample();
        for (int i = 0; i < WARMUP + FRAMES; i++) {
            long start = System.nanoTime();
            if (motion != Motion.STATIC) {
                paint.accept(i + 1);
            }
            long painted = System.nanoTime();
            long bytes = upload.getAsLong();
            long uploaded = System.nanoTime();
            blit(window, framebuffer, texture);
            glfwSwapBuffers(window.getWindow());
            glfwPollEvents();
            if (i >= WARMUP) {
                sample.record(i - WARMUP, painted - start, uploaded - painted, System.nanoTime() - uploaded, bytes);
            }
        }
        return sample;
    }

    private static void assertSamePixels(GameWindow window, int framebuffer, Texture full, Texture regions,
                                         boolean clipped) {
        var expected = readFrame(window, framebuffer, full, clipped);
        var actual = readFrame(window, framebuffer, regions, clipped);
        assertArrayEquals(pixels(expected), pixels(actual), "Native framebuffer pixels must match");
        if (clipped) {
            assertEquals(0xFFFF00FF, actual.getRGB(0, 0));
            assertNotEquals(0xFFFF00FF, actual.getRGB(actual.getWidth() / 2, actual.getHeight() / 2));
        }
    }

    private static BufferedImage readFrame(GameWindow window, int framebuffer, Texture texture, boolean clipped) {
        glClearColor(1f, 0f, 1f, 1f);
        glClear(GL_COLOR_BUFFER_BIT);
        if (clipped) {
            var clip = window.viewport().scissor(WIDTH / 8.0, HEIGHT / 8.0, WIDTH * .75, HEIGHT * .75);
            glEnable(GL_SCISSOR_TEST);
            glScissor(clip.x(), clip.y(), clip.width(), clip.height());
        }
        try {
            blit(window, framebuffer, texture);
            return FramebufferCapture.readBackBuffer(window, true);
        } finally {
            glDisable(GL_SCISSOR_TEST);
        }
    }

    private static void blit(GameWindow window, int framebuffer, Texture texture) {
        glBindFramebuffer(GL_READ_FRAMEBUFFER, framebuffer);
        glFramebufferTexture2D(GL_READ_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_TEXTURE_2D, texture.getGlTexture2DInt(), 0);
        glBlitFramebuffer(0, HEIGHT, WIDTH, 0, 0, 0, window.getFramebufferWidth(), window.getFramebufferHeight(),
                GL_COLOR_BUFFER_BIT, GL_NEAREST);
    }

    private static void paint(Graphics2D graphics, Motion motion, int frame) {
        graphics.setComposite(AlphaComposite.Src);
        int shade = motion == Motion.FULL ? frame & 63 : 32;
        graphics.setColor(new Color(shade, 44, 68));
        graphics.fillRect(0, 0, WIDTH, HEIGHT);
        graphics.setColor(new Color(52, 76, 89));
        for (int y = 20; y < HEIGHT; y += 48) {
            graphics.fillRect(15, y, WIDTH - 30, 8);
        }
        paintPatch(graphics, PATCH, frame);
        if (motion == Motion.DISJOINT) paintPatch(graphics, SECOND_PATCH, 127 - (frame & 127));
    }

    private static void paintPatch(Graphics2D graphics, Rectangle patch, int frame) {
        graphics.setColor(new Color(63 + (frame & 127), 77, 101, 155));
        graphics.fill(patch);
        graphics.setColor(new Color(0, true));
        graphics.fillRect(patch.x + (frame & 15), patch.y + 15, 28, 29);
    }

    private static int[] pixels(BufferedImage image) {
        return ((DataBufferInt) image.getRaster().getDataBuffer()).getData();
    }

    private static final class FullCanvas {
        private final BufferedImage canvas = new BufferedImage(WIDTH, HEIGHT, BufferedImage.TYPE_INT_ARGB);
        private final IntBuffer staging = BufferUtils.createIntBuffer(WIDTH * HEIGHT);
        private final Texture texture;

        FullCanvas(Texture texture) {
            this.texture = texture;
            texture.bake(WIDTH, HEIGHT, null);
        }

        void draw(Motion motion, int frame) {
            draw(motion, frame, null);
        }

        void draw(Motion motion, int frame, Rectangle clip) {
            Graphics2D graphics = canvas.createGraphics();
            try {
                if (clip != null) graphics.clip(clip);
                paint(graphics, motion, frame);
            } finally {
                graphics.dispose();
            }
        }

        long upload() {
            staging.clear();
            staging.put(pixels(canvas)).flip();
            texture.updateArgbPixels(staging);
            return FRAME_BYTES;
        }

        long upload(Rectangle region) {
            staging.clear();
            var argb = pixels(canvas);
            for (int y = 0; y < region.height; y++) {
                staging.put(argb, (region.y + y) * WIDTH + region.x, region.width);
            }
            staging.flip();
            texture.updateArgbPixels(region.x, region.y, region.width, region.height, staging);
            return (long) region.width * region.height * Integer.BYTES;
        }
    }

    private static final class Sample {
        private final long[] drawing = new long[FRAMES];
        private final long[] upload = new long[FRAMES];
        private final long[] presentation = new long[FRAMES];
        private long bytes;
        private int uploads;

        void record(int index, long draw, long transfer, long present, long transferred) {
            drawing[index] = draw;
            upload[index] = transfer;
            presentation[index] = present;
            bytes += transferred;
            if (transferred != 0) {
                uploads++;
            }
        }

        String report(Motion motion, String path) {
            return String.format(Locale.ROOT, "canvas %-6s %-7s %d/%d uploads, %d bytes, p50/p95 us draw %s upload %s present %s",
                    motion, path, uploads, FRAMES, bytes, latency(drawing), latency(upload), latency(presentation));
        }

        private static String latency(long[] timings) {
            Arrays.sort(timings);
            return String.format(Locale.ROOT, "%.1f/%.1f",
                    timings[FRAMES / 2 - 1] / 1000d, timings[(int) Math.ceil(FRAMES * .95) - 1] / 1000d);
        }
    }

    private static GameManager createManager() {
        var manager = new GameManager() {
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
        var settings = new GameSettings(null);
        settings.setTitleTextID("canvas-update-test");
        settings.setIconFilePath(assets.resolve("www/icon/icon.png").toUri().toString());
        settings.setShaderFolderPath(assets.resolve("shaders").toUri().toString());
        manager.getDataCenter().setGameSettings(settings);
        var text = new MultiLanguageStructure();
        text.putText(ENGLISH, "canvas-update-test", "Canvas update benchmark");
        text.setCurrentLanguage(ENGLISH);
        manager.getDataCenter().setTextStructure(text);
        manager.getGameWindow().setLogicWindowSize(WIDTH, HEIGHT);
        manager.getGameWindow().setRealWindowSize(640, 400);
        return manager;
    }
}
