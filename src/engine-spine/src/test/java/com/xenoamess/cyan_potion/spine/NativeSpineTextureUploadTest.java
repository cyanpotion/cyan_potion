package com.xenoamess.cyan_potion.spine;

import com.badlogic.gdx.files.FileHandle;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.g2d.TextureAtlas;
import com.esotericsoftware.spine.SkeletonData;
import com.esotericsoftware.spine.attachments.RegionAttachment;
import com.xenoamess.cyan_potion.base.GameWindow;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.junit.jupiter.api.io.TempDir;
import org.lwjgl.opengl.ARBDrawBuffersBlend;
import org.lwjgl.opengl.GL;
import org.lwjgl.opengl.GL40;
import org.lwjgl.system.MemoryStack;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collection;
import java.util.List;
import java.util.function.Consumer;

import static java.nio.file.StandardCopyOption.REPLACE_EXISTING;
import static org.junit.jupiter.api.Assertions.*;
import static org.lwjgl.glfw.GLFW.*;
import static org.lwjgl.opengl.GL30.*;
import static org.lwjgl.opengl.GL33.GL_SAMPLER_BINDING;
import static org.lwjgl.opengl.GL33.glBindSampler;
import static org.lwjgl.opengl.GL33.glDeleteSamplers;
import static org.lwjgl.opengl.GL33.glGenSamplers;
import static org.lwjgl.opengl.GL33.glSamplerParameteri;

@EnabledIfEnvironmentVariable(named = "CYAN_POTION_NATIVE_TESTS", matches = "true")
class NativeSpineTextureUploadTest {
    @TempDir
    Path directory;

    @Test
    void uploadsAtlasAndReplacementPixelsWithAnUnpackBufferBound() throws IOException {
        AssetFiles files = createAssetFiles();
        withRenderer(renderer -> verifyUpload(renderer, files.skeleton(), files.atlas(), files.image()));
    }

    @Test
    void loadsTheSameLayoutTwiceAfterRemovingTheAtlasIndex() throws IOException {
        AssetFiles files = createAssetFiles();
        var atlas = SpineRenderer.readAtlas(files.atlas());
        Files.delete(files.atlas());

        withRenderer(renderer -> {
            try (SpineAsset first = renderer.loadFromAtlasData(files.skeleton(), atlas, 1, false);
                 SpineAsset second = renderer.loadFromAtlasData(files.skeleton(), atlas, 1, false)) {
                var firstRegion = (RegionAttachment) first.newPlayback().skeleton().findSlot("image").getAttachment();
                var secondRegion = (RegionAttachment) second.newPlayback().skeleton().findSlot("image").getAttachment();
                int firstTexture = firstRegion.getRegion().getTexture().getTextureObjectHandle();
                int secondTexture = secondRegion.getRegion().getTexture().getTextureObjectHandle();
                assertNotEquals(firstTexture, secondTexture);
                assertTrue(glIsTexture(firstTexture));
                assertTrue(glIsTexture(secondTexture));
                assertUploadedPixels(firstTexture);
                assertUploadedPixels(secondTexture);
                assertEquals(GL_NO_ERROR, glGetError());
            }
        });
    }

    @Test
    void repeatedlyReleasesAtlasAndReplacementTexturesBeforeTheRendererCloses() throws IOException {
        var files = createAssetFiles();
        withRenderer(renderer -> {
            for (int i = 0; i < 32; i++) {
                int atlasTexture;
                int replacementTexture;
                try (SpineAsset asset = renderer.load(files.skeleton(), files.atlas(), 1, false)) {
                    var region = (RegionAttachment) asset.newPlayback().skeleton().findSlot("image").getAttachment();
                    atlasTexture = region.getRegion().getTexture().getTextureObjectHandle();
                    replacementTexture = asset.loadRegion(files.image()).getTexture().getTextureObjectHandle();
                    assertNotEquals(atlasTexture, replacementTexture);
                    assertTrue(glIsTexture(atlasTexture));
                    assertTrue(glIsTexture(replacementTexture));
                }
                assertFalse(glIsTexture(atlasTexture));
                assertFalse(glIsTexture(replacementTexture));
            }
            assertEquals(GL_NO_ERROR, glGetError());
        });
    }

    @Test
    void restoresUnpackSettingsWhenTheUploadChangesThemAndFails() {
        withRenderer(renderer -> {
            glBindBuffer(GL_PIXEL_UNPACK_BUFFER, 0);
            glPixelStorei(GL_UNPACK_ALIGNMENT, 4);
            glPixelStorei(GL_UNPACK_ROW_LENGTH, 0);
            glPixelStorei(GL_UNPACK_SKIP_ROWS, 0);
            glPixelStorei(GL_UNPACK_SKIP_PIXELS, 0);
            glPixelStorei(GL_UNPACK_SWAP_BYTES, GL_FALSE);

            var cause = new IllegalStateException("upload failed after changing unpack settings");
            var failure = assertThrows(IllegalStateException.class, () -> SpineGlContext.withTextureUpload(() -> {
                assertEquals(1, glGetInteger(GL_UNPACK_ALIGNMENT));
                assertEquals(0, glGetInteger(GL_UNPACK_ROW_LENGTH));
                glPixelStorei(GL_UNPACK_ROW_LENGTH, 13);
                glPixelStorei(GL_UNPACK_SKIP_PIXELS, 2);
                throw cause;
            }));

            assertEquals(cause, failure);
            assertAll(
                () -> assertEquals(0, glGetInteger(GL_PIXEL_UNPACK_BUFFER_BINDING)),
                () -> assertEquals(4, glGetInteger(GL_UNPACK_ALIGNMENT)),
                () -> assertEquals(0, glGetInteger(GL_UNPACK_ROW_LENGTH)),
                () -> assertEquals(0, glGetInteger(GL_UNPACK_SKIP_ROWS)),
                () -> assertEquals(0, glGetInteger(GL_UNPACK_SKIP_PIXELS)),
                () -> assertEquals(GL_FALSE, glGetInteger(GL_UNPACK_SWAP_BYTES)),
                () -> assertEquals(GL_NO_ERROR, glGetError()));
        });
    }

    @Test
    void drawsAtlasWithItsOwnFilteringAndRestoresCallerSamplers() throws IOException {
        AssetFiles files = createAssetFiles();
        withRenderer(renderer -> {
            int mipmapSampler = glGenSamplers();
            int otherSampler = glGenSamplers();
            try (SpineAsset asset = renderer.load(files.skeleton(), files.atlas(), 1, false);
                 MemoryStack stack = MemoryStack.stackPush()) {
                var playback = asset.newPlayback();
                playback.skeleton().setPosition(32, 32);
                playback.skeleton().setScale(16, 16);
                playback.update(0);
                glViewport(0, 0, 64, 64);
                glSamplerParameteri(mipmapSampler, GL_TEXTURE_MIN_FILTER, GL_NEAREST_MIPMAP_NEAREST);
                glBindSampler(1, otherSampler);
                glActiveTexture(GL_TEXTURE1);

                var referencePixel = stack.malloc(4);
                glClear(GL_COLOR_BUFFER_BIT);
                assertEquals(1, renderer.draw(asset, playback));
                glReadPixels(24, 40, 1, 1, GL_RGBA, GL_UNSIGNED_BYTE, referencePixel);
                assertTrue((referencePixel.get(0) | referencePixel.get(1) | referencePixel.get(2)) != 0,
                    "the atlas texture should be visible without a caller sampler");

                var actualPixel = stack.malloc(4);
                glBindSampler(0, mipmapSampler);
                glClear(GL_COLOR_BUFFER_BIT);
                assertEquals(1, renderer.draw(asset, playback));
                glReadPixels(24, 40, 1, 1, GL_RGBA, GL_UNSIGNED_BYTE, actualPixel);

                int activeTexture = glGetInteger(GL_ACTIVE_TEXTURE);
                glActiveTexture(GL_TEXTURE0);
                int restoredMipmapSampler = glGetInteger(GL_SAMPLER_BINDING);
                glActiveTexture(GL_TEXTURE1);
                int restoredOtherSampler = glGetInteger(GL_SAMPLER_BINDING);
                glActiveTexture(activeTexture);
                assertAll(
                    () -> assertEquals(referencePixel.getInt(0), actualPixel.getInt(0), "atlas pixel with caller sampler"),
                    () -> assertEquals(GL_TEXTURE1, activeTexture),
                    () -> assertEquals(mipmapSampler, restoredMipmapSampler),
                    () -> assertEquals(otherSampler, restoredOtherSampler),
                    () -> assertEquals(GL_NO_ERROR, glGetError()));
            } finally {
                glDeleteSamplers(otherSampler);
                glDeleteSamplers(mipmapSampler);
            }
        });
    }

    @Test
    void batchesOverlappingInstancesInOrderAndValidatesTheWholeListBeforeDrawing() throws IOException {
        AssetFiles files = createAssetFiles();
        withRenderer(renderer -> {
            try (SpineAsset asset = renderer.load(files.skeleton(), files.atlas(), 1, false);
                 SpineAsset otherAsset = renderer.load(files.skeleton(), files.atlas(), 1, false);
                 MemoryStack stack = MemoryStack.stackPush()) {
                var left = asset.newPlayback();
                left.skeleton().setPosition(26, 32);
                left.skeleton().setScale(16, 16);
                left.skeleton().getColor().set(1, .2f, .4f, .6f);
                left.update(0);
                var right = asset.newPlayback();
                right.skeleton().setPosition(38, 32);
                right.skeleton().setScale(-16, 16);
                right.skeleton().getColor().set(.3f, 1, .9f, .8f);
                right.update(0);

                glViewport(0, 0, 64, 64);
                glActiveTexture(GL_TEXTURE1);
                glEnable(GL_CULL_FACE);
                glClearColor(.07f, .1f, .2f, 1);
                var expected = stack.malloc(64 * 64 * 4);
                var actual = stack.malloc(64 * 64 * 4);
                glClear(GL_COLOR_BUFFER_BIT);
                glReadPixels(0, 0, 64, 64, GL_RGBA, GL_UNSIGNED_BYTE, expected);
                int background = expected.getInt((32 * 64 + 32) * 4);
                assertEquals(0, renderer.drawAll(asset, List.of()));
                assertThrows(IllegalArgumentException.class,
                    () -> renderer.drawAll(asset, List.of(left, otherAsset.newPlayback())));
                glReadPixels(0, 0, 64, 64, GL_RGBA, GL_UNSIGNED_BYTE, actual);
                assertEquals(expected, actual, "invalid late pose leaves the framebuffer untouched");

                renderer.draw(asset, left);
                renderer.draw(asset, right);
                glReadPixels(0, 0, 64, 64, GL_RGBA, GL_UNSIGNED_BYTE, expected);
                assertNotEquals(background, expected.getInt((32 * 64 + 32) * 4));
                glClear(GL_COLOR_BUFFER_BIT);
                assertEquals(1, renderer.drawAll(asset, List.of(left, right)));
                glReadPixels(0, 0, 64, 64, GL_RGBA, GL_UNSIGNED_BYTE, actual);
                assertEquals(expected, actual, "same-page poses share a submission and preserve pixels");

                var slot = right.skeleton().findSlot("image");
                var replacement = ((RegionAttachment) slot.getAttachment()).copy();
                replacement.setRegion(asset.loadRegion(files.image()));
                replacement.updateRegion();
                slot.setAttachment(replacement);
                var layered = List.of(left, right, left);
                glClear(GL_COLOR_BUFFER_BIT);
                for (var pose : layered) {
                    renderer.draw(asset, pose);
                }
                glReadPixels(0, 0, 64, 64, GL_RGBA, GL_UNSIGNED_BYTE, expected);
                glClear(GL_COLOR_BUFFER_BIT);
                assertEquals(3, renderer.drawAll(asset, layered));
                glReadPixels(0, 0, 64, 64, GL_RGBA, GL_UNSIGNED_BYTE, actual);
                assertEquals(expected, actual, "texture switches preserve the order of overlapping poses");
                assertEquals(GL_TEXTURE1, glGetInteger(GL_ACTIVE_TEXTURE));
                assertTrue(glIsEnabled(GL_CULL_FACE));
                assertEquals(GL_NO_ERROR, glGetError());
            }
        });
    }

    @Test
    void batchesInterleavedAssetsWithDifferentAlphaConventionsInOrder() throws IOException {
        AssetFiles files = createAssetFiles();
        withRenderer(renderer -> {
            try (SpineAsset straight = renderer.load(files.skeleton(), files.atlas(), 1, false);
                 SpineAsset premultiplied = renderer.load(files.skeleton(), files.atlas(), 1, true);
                 MemoryStack stack = MemoryStack.stackPush()) {
                var left = straight.newPlayback();
                left.skeleton().setPosition(26, 32);
                left.skeleton().setScale(16, 16);
                left.skeleton().getColor().set(1, .2f, .4f, .6f);
                left.update(0);
                var middle = premultiplied.newPlayback();
                middle.skeleton().setPosition(32, 32);
                middle.skeleton().setScale(-16, 16);
                middle.skeleton().getColor().set(.3f, 1, .9f, .8f);
                middle.update(0);
                var right = straight.newPlayback();
                right.skeleton().setPosition(38, 32);
                right.skeleton().setScale(16, 16);
                right.skeleton().getColor().set(.8f, .4f, 1, .5f);
                right.update(0);
                var first = new SpineRenderer.Instance(straight, left);
                var second = new SpineRenderer.Instance(premultiplied, middle);
                var third = new SpineRenderer.Instance(straight, right);
                var order = List.of(first, second, third);

                glViewport(0, 0, 64, 64);
                glActiveTexture(GL_TEXTURE1);
                glEnable(GL_CULL_FACE);
                glClearColor(.07f, .1f, .2f, 1);
                var expected = stack.malloc(64 * 64 * 4);
                var actual = stack.malloc(64 * 64 * 4);
                glClear(GL_COLOR_BUFFER_BIT);
                glReadPixels(0, 0, 64, 64, GL_RGBA, GL_UNSIGNED_BYTE, expected);
                int background = expected.getInt((32 * 64 + 32) * 4);
                assertThrows(IllegalArgumentException.class, () -> renderer.drawAll(List.of(first, second,
                    new SpineRenderer.Instance(straight, middle))));
                glReadPixels(0, 0, 64, 64, GL_RGBA, GL_UNSIGNED_BYTE, actual);
                assertEquals(expected, actual, "late invalid pose leaves the framebuffer untouched");

                for (var instance : order) {
                    renderer.draw(instance.asset(), instance.playback());
                }
                glReadPixels(0, 0, 64, 64, GL_RGBA, GL_UNSIGNED_BYTE, expected);
                assertNotEquals(background, expected.getInt((32 * 64 + 32) * 4));
                glClear(GL_COLOR_BUFFER_BIT);
                assertEquals(3, renderer.drawAll(order));
                glReadPixels(0, 0, 64, 64, GL_RGBA, GL_UNSIGNED_BYTE, actual);
                assertEquals(expected, actual, "alpha changes preserve sequential blending");
                glClear(GL_COLOR_BUFFER_BIT);
                assertEquals(3, renderer.drawAll(List.of(third, second, first)));
                glReadPixels(0, 0, 64, 64, GL_RGBA, GL_UNSIGNED_BYTE, actual);
                assertNotEquals(expected, actual, "reversing layers changes the overlap");
                assertEquals(GL_TEXTURE1, glGetInteger(GL_ACTIVE_TEXTURE));
                assertTrue(glIsEnabled(GL_CULL_FACE));
                assertEquals(GL_NO_ERROR, glGetError());

                premultiplied.close();
                glClear(GL_COLOR_BUFFER_BIT);
                glReadPixels(0, 0, 64, 64, GL_RGBA, GL_UNSIGNED_BYTE, expected);
                assertThrows(IllegalStateException.class, () -> renderer.drawAll(order));
                glReadPixels(0, 0, 64, 64, GL_RGBA, GL_UNSIGNED_BYTE, actual);
                assertEquals(expected, actual, "closed assets are rejected before any draws");
            }
        });
    }

    @Test
    void emptyBatchRequiresACurrentContextAndALiveAsset() throws IOException {
        AssetFiles files = createAssetFiles();
        withRenderer(renderer -> {
            var asset = renderer.load(files.skeleton(), files.atlas(), 1, false);
            List<SpinePlayback> empty = List.of();
            try (asset) {
                assertEquals(0, renderer.drawAll(asset, empty));
                assertEquals(0, renderer.drawAll(List.of()));
                long context = glfwGetCurrentContext();
                glfwMakeContextCurrent(0);
                try {
                    assertThrows(IllegalStateException.class, () -> renderer.drawAll(asset, empty));
                    assertThrows(IllegalStateException.class, () -> renderer.drawAll(List.of()));
                } finally {
                    glfwMakeContextCurrent(context);
                }
                assertEquals(0, renderer.drawAll(asset, empty));
            }
            assertThrows(IllegalStateException.class, () -> renderer.drawAll(asset, empty));
            renderer.close();
            assertThrows(IllegalStateException.class, () -> renderer.drawAll(asset, empty));
            assertThrows(IllegalStateException.class, () -> renderer.drawAll(List.of()));
        });
    }

    @Test
    void drawsBothWindingOrdersAndRestoresCallerFaceCulling() throws IOException {
        AssetFiles files = createAssetFiles();
        withRenderer(renderer -> {
            try (SpineAsset asset = renderer.load(files.skeleton(), files.atlas(), 1, false);
                 MemoryStack stack = MemoryStack.stackPush()) {
                var playback = asset.newPlayback();
                playback.skeleton().setPosition(32, 32);
                glViewport(0, 0, 64, 64);
                glFrontFace(GL_CCW);
                glCullFace(GL_BACK);

                var referencePixel = stack.malloc(4);
                var actualPixel = stack.malloc(4);
                for (int xScale : new int[]{16, -16}) {
                    playback.skeleton().setScale(xScale, 16);
                    playback.update(0);
                    glDisable(GL_CULL_FACE);
                    glClear(GL_COLOR_BUFFER_BIT);
                    assertEquals(1, renderer.draw(asset, playback));
                    glReadPixels(24, 40, 1, 1, GL_RGBA, GL_UNSIGNED_BYTE, referencePixel);
                    assertFalse(glIsEnabled(GL_CULL_FACE));
                    assertTrue((referencePixel.get(0) | referencePixel.get(1) | referencePixel.get(2)) != 0,
                        "the atlas pixel must be visible at X scale " + xScale);

                    glEnable(GL_CULL_FACE);
                    glClear(GL_COLOR_BUFFER_BIT);
                    assertEquals(1, renderer.draw(asset, playback));
                    glReadPixels(24, 40, 1, 1, GL_RGBA, GL_UNSIGNED_BYTE, actualPixel);
                    assertAll(
                        () -> assertEquals(referencePixel.getInt(0), actualPixel.getInt(0), "atlas pixel at X scale " + xScale),
                        () -> assertTrue(glIsEnabled(GL_CULL_FACE)),
                        () -> assertEquals(GL_BACK, glGetInteger(GL_CULL_FACE_MODE)),
                        () -> assertEquals(GL_CCW, glGetInteger(GL_FRONT_FACE)),
                        () -> assertEquals(GL_NO_ERROR, glGetError()));
                }
            }
        });
    }

    @Test
    void drawsAndDisposesWithoutChangingOtherDrawBuffersBlendState() throws IOException {
        AssetFiles files = createAssetFiles();
        withRenderer(renderer -> {
            try (SpineAsset asset = renderer.load(files.skeleton(), files.atlas(), 1, false);
                 MemoryStack stack = MemoryStack.stackPush()) {
                var playback = asset.newPlayback();
                playback.skeleton().setPosition(32, 32);
                playback.skeleton().setScale(16, 16);
                playback.update(0);
                glViewport(0, 0, 64, 64);
                glClear(GL_COLOR_BUFFER_BIT);
                var pixel = stack.malloc(4);
                assertEquals(1, renderer.draw(asset, playback));
                glReadPixels(24, 40, 1, 1, GL_RGBA, GL_UNSIGNED_BYTE, pixel);
                int referencePixel = pixel.getInt(0);
                assertTrue((pixel.get(0) | pixel.get(1) | pixel.get(2)) != 0);

                glEnablei(GL_BLEND, 0);
                glDisablei(GL_BLEND, 1);
                var capabilities = GL.getCapabilities();
                boolean indexedFactors = capabilities.OpenGL40 || capabilities.GL_ARB_draw_buffers_blend;
                if (capabilities.OpenGL40) {
                    GL40.glBlendFuncSeparatei(0, GL_ONE, GL_ZERO, GL_ONE, GL_ZERO);
                    GL40.glBlendFuncSeparatei(1, GL_SRC_ALPHA, GL_ONE, GL_ZERO, GL_ONE);
                    GL40.glBlendEquationSeparatei(0, GL_FUNC_SUBTRACT, GL_FUNC_ADD);
                    GL40.glBlendEquationSeparatei(1, GL_FUNC_REVERSE_SUBTRACT, GL_FUNC_SUBTRACT);
                } else if (capabilities.GL_ARB_draw_buffers_blend) {
                    ARBDrawBuffersBlend.glBlendFuncSeparateiARB(0, GL_ONE, GL_ZERO, GL_ONE, GL_ZERO);
                    ARBDrawBuffersBlend.glBlendFuncSeparateiARB(1, GL_SRC_ALPHA, GL_ONE, GL_ZERO, GL_ONE);
                    ARBDrawBuffersBlend.glBlendEquationSeparateiARB(0, GL_FUNC_SUBTRACT, GL_FUNC_ADD);
                    ARBDrawBuffersBlend.glBlendEquationSeparateiARB(1, GL_FUNC_REVERSE_SUBTRACT, GL_FUNC_SUBTRACT);
                }
                assertEquals(GL_NO_ERROR, glGetError(), "caller blend setup");

                glClear(GL_COLOR_BUFFER_BIT);
                assertEquals(1, renderer.draw(asset, playback));
                glReadPixels(24, 40, 1, 1, GL_RGBA, GL_UNSIGNED_BYTE, pixel);
                assertEquals(referencePixel, pixel.getInt(0), "visible atlas pixel");
                assertCallerBlendState(indexedFactors);
                asset.close();
                assertCallerBlendState(indexedFactors);
                renderer.close();
                assertCallerBlendState(indexedFactors);
            }
        });
    }

    private static void assertCallerBlendState(boolean indexedFactors) {
        assertAll(
            () -> assertTrue(glIsEnabledi(GL_BLEND, 0), "first draw buffer blend enable"),
            () -> assertFalse(glIsEnabledi(GL_BLEND, 1), "second draw buffer blend enable"));
        if (indexedFactors) {
            assertAll(
                () -> assertEquals(GL_ONE, glGetIntegeri(GL_BLEND_SRC_RGB, 0)),
                () -> assertEquals(GL_ZERO, glGetIntegeri(GL_BLEND_DST_RGB, 0)),
                () -> assertEquals(GL_ONE, glGetIntegeri(GL_BLEND_SRC_ALPHA, 0)),
                () -> assertEquals(GL_ZERO, glGetIntegeri(GL_BLEND_DST_ALPHA, 0)),
                () -> assertEquals(GL_FUNC_SUBTRACT, glGetIntegeri(GL_BLEND_EQUATION_RGB, 0)),
                () -> assertEquals(GL_FUNC_ADD, glGetIntegeri(GL_BLEND_EQUATION_ALPHA, 0)),
                () -> assertEquals(GL_SRC_ALPHA, glGetIntegeri(GL_BLEND_SRC_RGB, 1)),
                () -> assertEquals(GL_ONE, glGetIntegeri(GL_BLEND_DST_RGB, 1)),
                () -> assertEquals(GL_ZERO, glGetIntegeri(GL_BLEND_SRC_ALPHA, 1)),
                () -> assertEquals(GL_ONE, glGetIntegeri(GL_BLEND_DST_ALPHA, 1)),
                () -> assertEquals(GL_FUNC_REVERSE_SUBTRACT, glGetIntegeri(GL_BLEND_EQUATION_RGB, 1)),
                () -> assertEquals(GL_FUNC_SUBTRACT, glGetIntegeri(GL_BLEND_EQUATION_ALPHA, 1)));
        }
        assertEquals(GL_NO_ERROR, glGetError());
    }

    @Test
    void rejectsReplacementImagesBeyondTheContextLimitAndCanRetry() throws IOException {
        AssetFiles files = createAssetFiles();
        Path replacement = directory.resolve("replacement.png");
        withRenderer(renderer -> {
            int limit = glGetInteger(GL_MAX_TEXTURE_SIZE);
            int callerTexture = glGenTextures();
            glBindTexture(GL_TEXTURE_2D, callerTexture);
            try (SpineAsset asset = renderer.load(files.skeleton(), files.atlas(), 1, false)) {
                for (int[] dimensions : new int[][]{{limit + 1, 1}, {1, limit + 1}}) {
                    writeReplacementImage(replacement, dimensions[0], dimensions[1]);
                    var failure = assertThrows(IllegalArgumentException.class, () -> asset.loadRegion(replacement),
                        () -> "An oversized texture was published, OpenGL error " + glGetError());
                    assertTrue(failure.getMessage().contains(new FileHandle(replacement.toFile()).path()), failure::getMessage);
                    assertTrue(failure.getMessage().contains(dimensions[0] + "x" + dimensions[1]), failure::getMessage);
                    assertTrue(failure.getMessage().contains("limit of " + limit), failure::getMessage);
                    assertEquals(GL_NO_ERROR, glGetError());
                    assertEquals(callerTexture, glGetInteger(GL_TEXTURE_BINDING_2D));
                }

                writeReplacementImage(replacement, limit, 1);
                var atLimit = asset.loadRegion(replacement);
                glBindTexture(GL_TEXTURE_2D, atLimit.getTexture().getTextureObjectHandle());
                assertEquals(limit, glGetTexLevelParameteri(GL_TEXTURE_2D, 0, GL_TEXTURE_WIDTH));
                glBindTexture(GL_TEXTURE_2D, callerTexture);

                assertDoesNotThrow(() -> Files.copy(files.image(), replacement, REPLACE_EXISTING));
                var retried = asset.loadRegion(replacement);
                assertUploadedPixels(retried.getTexture().getTextureObjectHandle());
                assertEquals(callerTexture, glGetInteger(GL_TEXTURE_BINDING_2D));
                assertEquals(GL_NO_ERROR, glGetError());
            } finally {
                glDeleteTextures(callerTexture);
            }
        });
    }

    @Test
    void rejectsOversizedAtlasPagesAndCanRetryTheSameAsset() throws IOException {
        AssetFiles files = createAssetFiles();
        Path firstPage = Files.copy(files.image(), directory.resolve("first-page.png"));
        Files.writeString(files.atlas(), """
            first-page.png
            size: 2, 2
            format: RGBA8888
            filter: Nearest, Nearest
            unused
              bounds: 0, 0, 2, 2

            """ + Files.readString(files.atlas()));

        withRenderer(renderer -> {
            int limit = glGetInteger(GL_MAX_TEXTURE_SIZE);
            int callerTexture = glGenTextures();
            glBindTexture(GL_TEXTURE_2D, callerTexture);
            try {
                for (int[] dimensions : new int[][]{{limit + 1, 2}, {2, limit + 1}}) {
                    writeReplacementImage(files.image(), dimensions[0], dimensions[1]);
                    var failure = assertThrows(IllegalArgumentException.class,
                        () -> renderer.load(files.skeleton(), files.atlas(), 1, false),
                        () -> "An oversized atlas page was accepted, OpenGL error " + glGetError());
                    assertTrue(failure.getMessage().contains(new FileHandle(files.image().toFile()).path()),
                        failure::getMessage);
                    assertTrue(failure.getMessage().contains(dimensions[0] + "x" + dimensions[1]), failure::getMessage);
                    assertTrue(failure.getMessage().contains("limit of " + limit), failure::getMessage);
                    assertEquals(GL_NO_ERROR, glGetError());
                    assertEquals(callerTexture, glGetInteger(GL_TEXTURE_BINDING_2D));
                }

                writeReplacementImage(files.image(), limit, 2);
                try (var atLimit = renderer.load(files.skeleton(), files.atlas(), 1, false)) {
                    var region = (RegionAttachment) atLimit.newPlayback().skeleton().findSlot("image").getAttachment();
                    glBindTexture(GL_TEXTURE_2D, region.getRegion().getTexture().getTextureObjectHandle());
                    assertEquals(limit, glGetTexLevelParameteri(GL_TEXTURE_2D, 0, GL_TEXTURE_WIDTH));
                    glBindTexture(GL_TEXTURE_2D, callerTexture);
                }

                assertDoesNotThrow(() -> Files.copy(firstPage, files.image(), REPLACE_EXISTING));
                try (var retried = renderer.load(files.skeleton(), files.atlas(), 1, false)) {
                    var region = (RegionAttachment) retried.newPlayback().skeleton().findSlot("image").getAttachment();
                    assertUploadedPixels(region.getRegion().getTexture().getTextureObjectHandle());
                    assertEquals(callerTexture, glGetInteger(GL_TEXTURE_BINDING_2D));
                    assertEquals(GL_NO_ERROR, glGetError());
                }
            } finally {
                glDeleteTextures(callerTexture);
            }
        });
    }

    @Test
    void restoresLiveTextureOrZeroWhenClosingSpineResources() throws IOException {
        AssetFiles files = createAssetFiles();
        withRenderer(renderer -> verifyDisposalBindings(renderer, files));
    }

    @Test
    void rejectsNewPlaybackAfterTheAssetOrItsRendererCloses() throws IOException {
        AssetFiles files = createAssetFiles();
        withRenderer(renderer -> {
            SpineAsset explicit = renderer.load(files.skeleton(), files.atlas(), 1, false);
            SkeletonData metadata = explicit.data();
            SpinePlayback playback = explicit.newPlayback();
            explicit.close();
            assertThrows(IllegalStateException.class, () -> renderer.draw(explicit, playback));
            assertSame(metadata, explicit.data());
            assertDoesNotThrow(() -> playback.update(0));

            SpineAsset owned = renderer.load(files.skeleton(), files.atlas(), 1, false);
            renderer.close();
            assertAll(
                () -> assertThrows(IllegalStateException.class, explicit::newPlayback),
                () -> assertThrows(IllegalStateException.class, owned::newPlayback));
        });
    }

    @Test
    void closingAnAlreadyReleasedAssetDoesNotRequireTheWindowContext() throws IOException {
        AssetFiles files = createAssetFiles();
        withRenderer(renderer -> {
            try (SpineAsset released = renderer.load(files.skeleton(), files.atlas(), 1, false);
                 SpineAsset live = renderer.load(files.skeleton(), files.atlas(), 1, false)) {
                released.close();
                assertThrows(IllegalStateException.class, released::newPlayback);

                long window = glfwGetCurrentContext();
                var capabilities = GL.getCapabilities();
                try {
                    glfwMakeContextCurrent(0);
                    GL.setCapabilities(null);
                    assertDoesNotThrow(released::close);
                    assertThrows(IllegalStateException.class, live::close);
                } finally {
                    glfwMakeContextCurrent(window);
                    GL.setCapabilities(capabilities);
                }

                assertNotNull(live.newPlayback());
                assertEquals(GL_NO_ERROR, glGetError());
            }
        });
    }

    @Test
    void closesRemainingAssetsAfterADisposalFailure() throws IOException {
        AssetFiles files = createAssetFiles();
        withRenderer(renderer -> {
            var firstFailure = new IllegalStateException("first atlas failure");
            var lastFailure = new IllegalArgumentException("last atlas failure");
            SpineAsset failing = addFailingAtlas(renderer, firstFailure);
            SpineAsset healthy = renderer.load(files.skeleton(), files.atlas(), 1, false);
            var attachment = (RegionAttachment) healthy.newPlayback().skeleton().findSlot("image").getAttachment();
            int healthyTexture = attachment.getRegion().getTexture().getTextureObjectHandle();
            assertTrue(glIsTexture(healthyTexture));
            addFailingAtlas(renderer, lastFailure);

            RuntimeException thrown = assertThrows(RuntimeException.class, renderer::close);

            assertSame(firstFailure, thrown);
            assertFalse(glIsTexture(healthyTexture));
            assertArrayEquals(new Throwable[]{lastFailure}, thrown.getSuppressed());
            assertEquals(GL_NO_ERROR, glGetError());
            assertDoesNotThrow(renderer::close);
            assertThrows(IllegalStateException.class, failing::newPlayback);
        });
    }

    @Test
    void closesReplacementImagesAndAtlasAfterAnImageDisposalFailure() throws IOException {
        AssetFiles files = createAssetFiles();
        withRenderer(renderer -> {
            SpineAsset asset = renderer.load(files.skeleton(), files.atlas(), 1, false);
            var attachment = (RegionAttachment) asset.newPlayback().skeleton().findSlot("image").getAttachment();
            int atlasTexture = attachment.getRegion().getTexture().getTextureObjectHandle();
            var failure = new IllegalStateException("replacement image disposal failure");
            Texture failing = renderer.uploadForAsset(asset, () -> new Texture(new FileHandle(files.image().toFile())) {
                @Override
                public void dispose() {
                    super.dispose();
                    throw failure;
                }
            });
            addTestResource(asset, "additionalTextures", failing);
            int failingTexture = failing.getTextureObjectHandle();
            int healthyTexture = asset.loadRegion(files.image()).getTexture().getTextureObjectHandle();
            int callerTexture = glGenTextures();
            glActiveTexture(GL_TEXTURE0);
            glBindTexture(GL_TEXTURE_2D, callerTexture);
            try {
                assertTrue(glIsTexture(failingTexture));
                assertTrue(glIsTexture(healthyTexture));
                assertTrue(glIsTexture(atlasTexture));

                assertSame(failure, assertThrows(IllegalStateException.class, asset::close));

                assertFalse(glIsTexture(failingTexture));
                assertFalse(glIsTexture(healthyTexture));
                assertFalse(glIsTexture(atlasTexture));
                assertEquals(callerTexture, glGetInteger(GL_TEXTURE_BINDING_2D));
                assertEquals(GL_NO_ERROR, glGetError());
                assertDoesNotThrow(asset::close);
            } finally {
                glDeleteTextures(callerTexture);
            }
        });
    }

    private static SpineAsset addFailingAtlas(SpineRenderer renderer, RuntimeException failure) {
        TextureAtlas atlas = new TextureAtlas() {
            @Override
            public void dispose() {
                throw failure;
            }
        };
        SpineAsset asset = new SpineAsset(renderer, atlas, new SkeletonData(), false);
        addTestResource(renderer, "assets", asset);
        return asset;
    }

    @SuppressWarnings("unchecked")
    private static void addTestResource(Object owner, String fieldName, Object resource) {
        try {
            Field assets = owner.getClass().getDeclaredField(fieldName);
            assets.setAccessible(true);
            ((Collection<Object>) assets.get(owner)).add(resource);
        } catch (ReflectiveOperationException problem) {
            throw new AssertionError(problem);
        }
    }

    private AssetFiles createAssetFiles() throws IOException {
        Path image = directory.resolve("page.png");
        BufferedImage page = new BufferedImage(2, 2, BufferedImage.TYPE_INT_ARGB);
        page.setRGB(0, 0, 2, 2, new int[]{0xffff0000, 0xff00ff00, 0xff0000ff, 0xffffffff}, 0, 2);
        assertTrue(ImageIO.write(page, "PNG", image.toFile()));
        Path atlas = Files.writeString(directory.resolve("pose.atlas"), """
                page.png
                size: 2, 2
                format: RGBA8888
                filter: Nearest, Nearest
                repeat: none
                pixel
                  bounds: 0, 0, 2, 2
                """);
        Path skeleton = Files.writeString(directory.resolve("pose.json"), """
                {
                  "skeleton": {"spine": "4.2.43"},
                  "bones": [{"name": "root"}],
                  "slots": [{"name": "image", "bone": "root", "attachment": "pixel"}],
                  "skins": [{"name": "default", "attachments": {
                    "image": {"pixel": {"width": 2, "height": 2}}
                  }}]
                }
                """);
        return new AssetFiles(skeleton, atlas, image);
    }

    private static void withRenderer(Consumer<SpineRenderer> operation) {
        assertTrue(glfwInit());
        long handle = 0;
        try {
            glfwDefaultWindowHints();
            glfwWindowHint(GLFW_VISIBLE, GLFW_FALSE);
            glfwWindowHint(GLFW_CONTEXT_VERSION_MAJOR, 3);
            glfwWindowHint(GLFW_CONTEXT_VERSION_MINOR, 3);
            handle = glfwCreateWindow(64, 64, "Spine texture upload test", 0, 0);
            assertNotEquals(0, handle);
            glfwMakeContextCurrent(handle);
            GL.createCapabilities();

            GameWindow window = new GameWindow(null);
            window.setWindow(handle);
            window.setLogicWindowWidth(64);
            window.setLogicWindowHeight(64);
            try (SpineRenderer renderer = new SpineRenderer(window)) {
                assertEquals(GL_NO_ERROR, glGetError());
                operation.accept(renderer);
            }
        } finally {
            if (handle != 0) {
                glfwMakeContextCurrent(0);
                GL.setCapabilities(null);
                glfwDestroyWindow(handle);
            }
            glfwTerminate();
        }
    }

    private static void verifyDisposalBindings(SpineRenderer renderer, AssetFiles files) {
        int callerTexture = glGenTextures();
        try {
            glActiveTexture(GL_TEXTURE0);
            glBindTexture(GL_TEXTURE_2D, callerTexture);
            try (SpineAsset asset = renderer.load(files.skeleton(), files.atlas(), 1, false)) {
                assertEquals(callerTexture, glGetInteger(GL_TEXTURE_BINDING_2D));
            }
            assertEquals(callerTexture, glGetInteger(GL_TEXTURE_BINDING_2D), "caller texture after asset close");
            assertEquals(GL_NO_ERROR, glGetError());

            int deletedTexture;
            try (SpineAsset asset = renderer.load(files.skeleton(), files.atlas(), 1, false)) {
                deletedTexture = asset.loadRegion(files.image()).getTexture().getTextureObjectHandle();
                glBindTexture(GL_TEXTURE_2D, deletedTexture);
                glActiveTexture(GL_TEXTURE1);
            }
            assertEquals(GL_NO_ERROR, glGetError(), "bound texture asset close");
            assertFalse(glIsTexture(deletedTexture));
            assertEquals(GL_TEXTURE1, glGetInteger(GL_ACTIVE_TEXTURE));
            glActiveTexture(GL_TEXTURE0);
            assertEquals(0, glGetInteger(GL_TEXTURE_BINDING_2D));

            try (SpineAsset asset = renderer.load(files.skeleton(), files.atlas(), 1, false)) {
                var region = (RegionAttachment) asset.newPlayback().skeleton().findSlot("image").getAttachment();
                int atlasTexture = region.getRegion().getTexture().getTextureObjectHandle();
                glBindTexture(GL_TEXTURE_2D, atlasTexture);
                renderer.close();
                assertEquals(GL_NO_ERROR, glGetError(), "bound texture renderer close");
                assertFalse(glIsTexture(atlasTexture));
                assertEquals(0, glGetInteger(GL_TEXTURE_BINDING_2D));
                assertTrue(glIsTexture(callerTexture));
            }
        } finally {
            glDeleteTextures(callerTexture);
        }
    }

    private record AssetFiles(Path skeleton, Path atlas, Path image) {
    }

    private static void writeReplacementImage(Path path, int width, int height) {
        var image = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        assertDoesNotThrow(() -> {
            assertTrue(ImageIO.write(image, "PNG", path.toFile()));
        });
    }

    private void verifyUpload(SpineRenderer renderer, Path skeleton, Path atlas, Path image) {
        int unpackBuffer = glGenBuffers();
        try {
            glBindBuffer(GL_PIXEL_UNPACK_BUFFER, unpackBuffer);
            glBufferData(GL_PIXEL_UNPACK_BUFFER, 256L, GL_STATIC_DRAW);
            glPixelStorei(GL_UNPACK_ALIGNMENT, 8);
            glPixelStorei(GL_UNPACK_ROW_LENGTH, 13);
            glPixelStorei(GL_UNPACK_SKIP_ROWS, 1);
            glPixelStorei(GL_UNPACK_SKIP_PIXELS, 2);
            glPixelStorei(GL_UNPACK_SWAP_BYTES, GL_TRUE);

            int atlasTexture;
            int replacementTexture;
            try (SpineAsset asset = renderer.load(skeleton, atlas, 1, false)) {
                assertEquals(GL_NO_ERROR, glGetError(), "atlas upload");
                var region = (RegionAttachment) asset.newPlayback().skeleton().findSlot("image").getAttachment();
                atlasTexture = region.getRegion().getTexture().getTextureObjectHandle();
                assertUploadedPixels(atlasTexture);
                assertUnpackState(unpackBuffer);

                replacementTexture = asset.loadRegion(image).getTexture().getTextureObjectHandle();
                assertEquals(GL_NO_ERROR, glGetError(), "replacement upload");
                assertUploadedPixels(replacementTexture);
                assertUnpackState(unpackBuffer);
            }
            assertFalse(glIsTexture(atlasTexture));
            assertFalse(glIsTexture(replacementTexture));
            assertEquals(GL_NO_ERROR, glGetError(), "asset close");

            assertThrows(RuntimeException.class,
                    () -> renderer.load(directory.resolve("missing.json"), atlas, 1, false));
            assertUnpackState(unpackBuffer);
            assertEquals(GL_NO_ERROR, glGetError(), "failed skeleton load");
        } finally {
            glDeleteBuffers(unpackBuffer);
        }
    }

    private static void assertUploadedPixels(int texture) {
        int previousTexture = glGetInteger(GL_TEXTURE_BINDING_2D);
        try (MemoryStack stack = MemoryStack.stackPush()) {
            var pixels = stack.malloc(16);
            glBindTexture(GL_TEXTURE_2D, texture);
            glGetTexImage(GL_TEXTURE_2D, 0, GL_RGBA, GL_UNSIGNED_BYTE, pixels);
            assertEquals(GL_NO_ERROR, glGetError());
            int[] channels = new int[16];
            for (int i = 0; i < channels.length; i++) {
                channels[i] = Byte.toUnsignedInt(pixels.get(i));
            }
            assertArrayEquals(new int[]{255, 0, 0, 255, 0, 255, 0, 255, 0, 0, 255, 255, 255, 255, 255, 255},
                    channels);
        } finally {
            glBindTexture(GL_TEXTURE_2D, previousTexture);
        }
    }

    private static void assertUnpackState(int unpackBuffer) {
        assertEquals(unpackBuffer, glGetInteger(GL_PIXEL_UNPACK_BUFFER_BINDING));
        assertEquals(8, glGetInteger(GL_UNPACK_ALIGNMENT));
        assertEquals(13, glGetInteger(GL_UNPACK_ROW_LENGTH));
        assertEquals(1, glGetInteger(GL_UNPACK_SKIP_ROWS));
        assertEquals(2, glGetInteger(GL_UNPACK_SKIP_PIXELS));
        assertEquals(GL_TRUE, glGetInteger(GL_UNPACK_SWAP_BYTES));
    }
}
