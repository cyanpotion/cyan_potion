package com.xenoamess.cyan_potion.spine;

import com.badlogic.gdx.files.FileHandle;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.TextureData;
import com.badlogic.gdx.graphics.g2d.TextureAtlas;
import com.badlogic.gdx.graphics.g2d.TextureRegion;
import com.esotericsoftware.spine.SkeletonData;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.lwjgl.opengl.GL11.GL_MAX_TEXTURE_SIZE;
import static org.lwjgl.opengl.GL11.glGetInteger;

/** Shared skeleton data with atlas pages owned by a Spine renderer on the game thread. */
public final class SpineAsset implements AutoCloseable {
    private final SpineRenderer owner;
    private final TextureAtlas atlas;
    private final SkeletonData data;
    private final boolean premultipliedAlpha;
    private final List<Texture> additionalTextures = new ArrayList<>();
    private volatile boolean closed;

    SpineAsset(SpineRenderer owner, TextureAtlas atlas, SkeletonData data, boolean premultipliedAlpha) {
        this.owner = owner;
        this.atlas = atlas;
        this.data = data;
        this.premultipliedAlpha = premultipliedAlpha;
    }

    /** @return shared skeleton data and the animations and skins defined by the export */
    public SkeletonData data() {
        return data;
    }

    /**
     * @return an independent playback instance backed by this asset
     * @throws IllegalStateException if this asset has entered disposal
     */
    public SpinePlayback newPlayback() {
        if (closed) {
            throw new IllegalStateException("The Spine asset is closed");
        }
        return new SpinePlayback(data);
    }

    /**
     * Loads a standalone image for a replacement attachment with the same alpha convention as the atlas.
     *
     * @param path image path
     * @return a texture region, released when this asset closes
     * @throws IllegalArgumentException if a decoded pixel image exceeds the current OpenGL texture limit
     */
    public TextureRegion loadRegion(Path path) {
        return owner.uploadForAsset(this, () -> {
            Texture texture = loadReplacementTexture(path);
            additionalTextures.add(texture);
            texture.setFilter(Texture.TextureFilter.Linear, Texture.TextureFilter.Linear);
            return new TextureRegion(texture);
        });
    }

    private static Texture loadReplacementTexture(Path path) {
        var image = TextureData.Factory.loadFromFile(new FileHandle(path.toFile()), false);
        if (image.getType() == TextureData.TextureDataType.Pixmap) {
            int width = image.getWidth();
            int height = image.getHeight();
            int limit = glGetInteger(GL_MAX_TEXTURE_SIZE);
            if (width > limit || height > limit) {
                var failure = new IllegalArgumentException("Spine replacement image " + path
                    + " has size " + width + "x" + height + ", exceeding the OpenGL texture limit of " + limit);
                if (image.disposePixmap()) {
                    SpineRenderer.closeResource(() -> {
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

    boolean premultipliedAlpha() {
        return premultipliedAlpha;
    }

    void dispose() {
        closed = true;
        Throwable failure = null;
        for (Texture texture : additionalTextures) {
            failure = SpineRenderer.closeResource(texture::dispose, failure);
        }
        additionalTextures.clear();
        failure = SpineRenderer.closeResource(atlas::dispose, failure);
        SpineRenderer.throwCloseFailure(failure);
    }

    /** Releases atlas pages and replacement images on the owning game thread. */
    @Override
    public void close() {
        owner.release(this);
    }
}
