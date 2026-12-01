package com.xenoamess.cyan_potion.spine;

import com.badlogic.gdx.files.FileHandle;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.TextureData;
import com.badlogic.gdx.graphics.g2d.TextureAtlas;
import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.utils.GdxRuntimeException;
import com.esotericsoftware.spine.SkeletonRenderer;
import com.esotericsoftware.spine.utils.TwoColorPolygonBatch;
import com.xenoamess.cyan_potion.base.GameWindow;
import org.lwjgl.opengl.GL;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Supplier;

import static org.lwjgl.opengl.GL11.GL_CULL_FACE;
import static org.lwjgl.opengl.GL11.GL_MAX_TEXTURE_SIZE;
import static org.lwjgl.opengl.GL11.glDisable;
import static org.lwjgl.opengl.GL11.glEnable;
import static org.lwjgl.opengl.GL11.glGetInteger;
import static org.lwjgl.opengl.GL11.glIsEnabled;
import static org.lwjgl.opengl.GL14.GL_FUNC_ADD;
import static org.lwjgl.opengl.GL33.GL_SAMPLER_BINDING;
import static org.lwjgl.opengl.GL33.glBindSampler;

/** Draws Spine 4.2 skeletons in the existing engine window. */
public final class SpineRenderer implements AutoCloseable {
    private final GameWindow window;
    private final SpineGlContext context;
    private final TwoColorPolygonBatch batch;
    private final SkeletonRenderer renderer = new SkeletonRenderer();
    private final Matrix4 projection = new Matrix4();
    private final Set<SpineAsset> assets = new LinkedHashSet<>();
    private boolean closed;

    /**
     * Allocates the rendering batch for the engine window on its current OpenGL thread.
     *
     * @param window the running engine window with an OpenGL 3.0+ context
     */
    public SpineRenderer(GameWindow window) {
        this.window = window;
        context = new SpineGlContext(window);
        batch = context.use(TwoColorPolygonBatch::new);
    }

    /**
     * Loads a Spine 4.2 export and the image pages referenced in its atlas.
     *
     * @param skeletonPath path to the binary or JSON skeleton
     * @param atlasPath path to the matching atlas
     * @param scale import scale applied to skeleton coordinates
     * @param premultipliedAlpha whether the atlas pixels already contain premultiplied alpha
     * @return an asset that can be shared by independent playback instances
     * @throws IllegalArgumentException if a decoded atlas image exceeds the OpenGL texture limit
     */
    public SpineAsset load(Path skeletonPath, Path atlasPath, float scale, boolean premultipliedAlpha) {
        return loadAtlas(skeletonPath, () -> readAtlasData(atlasPath), scale, premultipliedAlpha);
    }

    /**
     * Reads atlas layout and page paths without opening image files or a graphics context.
     *
     * @param atlasPath path to the atlas
     * @return parsed atlas for inspection or loading on the window thread
     */
    public static AtlasData readAtlas(Path atlasPath) {
        return new AtlasData(readAtlasData(atlasPath));
    }

    /** Parsed layout and referenced image paths for a Spine atlas. */
    public static final class AtlasData {
        private final TextureAtlas.TextureAtlasData data;
        private final List<Path> pagePaths;

        private AtlasData(TextureAtlas.TextureAtlasData data) {
            this.data = data;
            List<Path> paths = new ArrayList<>(data.getPages().size);
            for (var page : data.getPages()) {
                paths.add(page.textureFile.file().toPath());
            }
            this.pagePaths = List.copyOf(paths);
        }

        /**
         * Returns the page paths resolved relative to the atlas.
         *
         * @return the referenced image paths in atlas order
         */
        public List<Path> pagePaths() {
            return pagePaths;
        }
    }

    /**
     * Loads a Spine export using a layout previously read by {@link #readAtlas(Path)}.
     *
     * @param skeletonPath path to the binary or JSON skeleton
     * @param atlas parsed layout for the matching atlas
     * @param scale import scale applied to skeleton coordinates
     * @param premultipliedAlpha whether the atlas pixels already contain premultiplied alpha
     * @return an asset that can be shared by independent playback instances
     */
    public SpineAsset loadFromAtlasData(Path skeletonPath, AtlasData atlas, float scale, boolean premultipliedAlpha) {
        return loadAtlas(skeletonPath, () -> atlas.data, scale, premultipliedAlpha);
    }

    private SpineAsset loadAtlas(Path skeletonPath, Supplier<TextureAtlas.TextureAtlasData> atlasSource,
                                 float scale, boolean premultipliedAlpha) {
        return use(() -> SpineGlContext.withTextureUpload(() -> {
            var atlasData = atlasSource.get();
            TextureAtlas atlas = new TextureAtlas();
            try {
                uploadPages(atlas, atlasData);
                var data = SpineData.read(new FileHandle(skeletonPath.toFile()), atlas, scale);
                SpineAsset asset = new SpineAsset(this, atlas, data, premultipliedAlpha);
                assets.add(asset);
                return asset;
            } catch (RuntimeException | Error failure) {
                closeResource(atlas::dispose, failure);
                throw failure;
            }
        }));
    }

    private static void uploadPages(TextureAtlas atlas, TextureAtlas.TextureAtlasData atlasData) {
        synchronized (atlasData) {
            try {
                for (var page : atlasData.getPages()) {
                    var image = TextureData.Factory.loadFromFile(page.textureFile, page.format, page.useMipMaps);
                    page.texture = createTexture(image, "Spine atlas page " + page.textureFile);
                    atlas.getTextures().add(page.texture);
                }
                atlas.load(atlasData);
            } finally {
                // The loaded atlas owns the textures. The parsed layout can be used by another load.
                for (var page : atlasData.getPages()) {
                    page.texture = null;
                }
            }
        }
    }

    static TextureAtlas.TextureAtlasData readAtlasData(Path atlasPath) {
        // TextureAtlasData uses FileHandle.reader(int), which normally uses the JVM default charset.
        var atlasFile = new FileHandle(atlasPath.toFile()) {
            @Override
            public BufferedReader reader(int bufferSize) {
                return new BufferedReader(new InputStreamReader(read(), StandardCharsets.UTF_8.newDecoder()), bufferSize) {
                    private boolean firstLine = true;

                    @Override
                    public String readLine() throws IOException {
                        String line = super.readLine();
                        if (firstLine) {
                            firstLine = false;
                            if (line != null && line.startsWith("\uFEFF")) {
                                return line.substring(1);
                            }
                        }
                        return line;
                    }
                };
            }
        };
        try {
            return new TextureAtlas.TextureAtlasData(atlasFile, atlasFile.parent(), false);
        } catch (GdxRuntimeException failure) {
            if (failure.getCause() instanceof CharacterCodingException invalidUtf8) {
                throw new GdxRuntimeException("Invalid UTF-8 in Spine atlas " + atlasFile.path(), invalidUtf8);
            }
            throw failure;
        }
    }

    static Texture createTexture(TextureData image, String source) {
        if (image.getType() == TextureData.TextureDataType.Pixmap) {
            int width = image.getWidth();
            int height = image.getHeight();
            int limit = glGetInteger(GL_MAX_TEXTURE_SIZE);
            if (width > limit || height > limit) {
                var failure = new IllegalArgumentException(source + " has size " + width + "x" + height
                    + ", exceeding the OpenGL texture limit of " + limit);
                if (image.disposePixmap()) {
                    closeResource(() -> {
                        if (!image.isPrepared()) {
                            image.prepare();
                        }
                        image.consumePixmap().dispose();
                    }, failure);
                }
                throw failure;
            }
        }
        return new Texture(image);
    }

    /**
     * Draws the current pose in logical window coordinates measured from the bottom left.
     *
     * @param asset the loaded atlas and skeleton data
     * @param playback the current pose of one instance of that asset
     * @return the number of batch draw calls issued
     */
    public int draw(SpineAsset asset, SpinePlayback playback) {
        return drawPoses(asset, playback, null);
    }

    /**
     * Draws instances of one asset in list order, sharing the rendering batch where possible.
     *
     * @param asset the loaded atlas and skeleton data shared by all playbacks
     * @param playbacks the current poses, in back-to-front rendering order
     * @return the number of batch draw calls issued, or zero when the list is empty
     * @throws IllegalArgumentException if any playback belongs to a different asset
     */
    public int drawAll(SpineAsset asset, List<SpinePlayback> playbacks) {
        int count = playbacks.size();
        if (count == 0) {
            requireOpen();
            context.requireCurrentContext();
            requireOwnedAsset(asset);
            return 0;
        }
        if (count == 1) {
            return draw(asset, playbacks.get(0));
        }
        return drawPoses(asset, null, playbacks);
    }

    /**
     * An asset and its current playback pose, reusable across frames.
     *
     * @param asset the loaded atlas and skeleton data
     * @param playback the current pose of one instance of that asset
     */
    public record Instance(SpineAsset asset, SpinePlayback playback) {
    }

    /**
     * Draws instances of different assets in list order with one rendering batch.
     *
     * @param instances the current poses, in back-to-front rendering order
     * @return the number of batch draw calls issued, or zero when the list is empty
     * @throws IllegalStateException if any asset is closed or belongs to a different renderer
     * @throws IllegalArgumentException if any playback belongs to a different asset
     */
    public int drawAll(List<Instance> instances) {
        int count = instances.size();
        if (count == 0) {
            requireOpen();
            context.requireCurrentContext();
            return 0;
        }
        if (count == 1) {
            Instance instance = instances.get(0);
            return draw(instance.asset(), instance.playback());
        }
        return use(() -> {
            // Validate the entire list before submitting any of its vertices.
            for (Instance instance : instances) {
                requireOwnedAsset(instance.asset());
                requirePlaybackAsset(instance.asset(), instance.playback());
            }
            return drawBatch(() -> {
                for (Instance instance : instances) {
                    renderer.setPremultipliedAlpha(instance.asset().premultipliedAlpha());
                    renderer.draw(batch, instance.playback().skeleton());
                }
            });
        });
    }

    private int drawPoses(SpineAsset asset, SpinePlayback playback, List<SpinePlayback> playbacks) {
        return withAsset(asset, () -> {
            if (playbacks == null) {
                requirePlaybackAsset(asset, playback);
            } else {
                // Validate the entire list before submitting any of its vertices.
                for (SpinePlayback pose : playbacks) {
                    requirePlaybackAsset(asset, pose);
                }
            }
            renderer.setPremultipliedAlpha(asset.premultipliedAlpha());
            return drawBatch(() -> {
                if (playbacks == null) {
                    renderer.draw(batch, playback.skeleton());
                } else {
                    for (SpinePlayback pose : playbacks) {
                        renderer.draw(batch, pose.skeleton());
                    }
                }
            });
        });
    }

    private int drawBatch(Runnable draw) {
        projection.setToOrtho2D(0, 0, window.getLogicWindowWidth(), window.getLogicWindowHeight());
        batch.setProjectionMatrix(projection);
        SpineGlContext.setBlendEquation(GL_FUNC_ADD, GL_FUNC_ADD);
        int before = batch.totalRenderCalls;

        // The context selects texture unit zero for the batch. Use each atlas texture's own filtering.
        var capabilities = GL.getCapabilities();
        int sampler = capabilities.OpenGL33 || capabilities.GL_ARB_sampler_objects
            ? glGetInteger(GL_SAMPLER_BINDING) : 0;
        // A mirrored skeleton reverses the winding of its triangles.
        boolean cullFaces = glIsEnabled(GL_CULL_FACE);
        if (sampler != 0) {
            glBindSampler(0, 0);
        }
        if (cullFaces) {
            glDisable(GL_CULL_FACE);
        }
        try {
            batch.begin();
            try {
                draw.run();
            } finally {
                batch.end();
            }
        } finally {
            if (cullFaces) {
                glEnable(GL_CULL_FACE);
            }
            if (sampler != 0) {
                glBindSampler(0, sampler);
            }
        }
        return batch.totalRenderCalls - before;
    }

    private static void requirePlaybackAsset(SpineAsset asset, SpinePlayback playback) {
        if (asset.data() != playback.skeleton().getData()) {
            throw new IllegalArgumentException("The playback belongs to a different Spine asset");
        }
    }

    private void requireOpen() {
        if (closed) {
            throw new IllegalStateException("The Spine renderer is closed");
        }
    }

    private <T> T use(Supplier<T> operation) {
        requireOpen();
        return context.use(operation);
    }

    <T> T uploadForAsset(SpineAsset asset, Supplier<T> operation) {
        return withAsset(asset, () -> SpineGlContext.withTextureUpload(operation));
    }

    private <T> T withAsset(SpineAsset asset, Supplier<T> operation) {
        return use(() -> {
            requireOwnedAsset(asset);
            return operation.get();
        });
    }

    private void requireOwnedAsset(SpineAsset asset) {
        if (!assets.contains(asset)) {
            throw new IllegalStateException("The Spine asset is closed or belongs to a different renderer");
        }
    }

    void release(SpineAsset asset) {
        if (!closed) {
            context.useForDisposal(() -> {
                if (assets.remove(asset)) {
                    asset.dispose();
                }
            });
        }
    }

    /** Releases the renderer and any remaining assets on the OpenGL thread. */
    @Override
    public void close() {
        if (!closed) {
            context.useForDisposal(() -> {
                closed = true;
                Throwable failure = null;
                for (SpineAsset asset : assets) {
                    failure = closeResource(asset::dispose, failure);
                }
                assets.clear();
                failure = closeResource(batch::dispose, failure);
                failure = closeResource(context::clearManagedResources, failure);
                throwCloseFailure(failure);
            });
        }
    }

    static Throwable closeResource(Runnable operation, Throwable previousFailure) {
        try {
            operation.run();
        } catch (RuntimeException | Error failure) {
            if (previousFailure == null) {
                return failure;
            }
            if (previousFailure != failure) {
                previousFailure.addSuppressed(failure);
            }
        }
        return previousFailure;
    }

    static void throwCloseFailure(Throwable failure) {
        if (failure instanceof RuntimeException exception) {
            throw exception;
        }
        if (failure instanceof Error error) {
            throw error;
        }
    }
}
