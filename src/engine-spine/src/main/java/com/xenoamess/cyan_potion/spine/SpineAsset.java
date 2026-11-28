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
        return loadRegion(new FileHandle(path.toFile()));
    }

    /**
     * Loads a replacement attachment from a libGDX file handle, including bundled resources.
     *
     * @param file image handle
     * @return a texture region, released when this asset closes
     * @throws IllegalArgumentException if a decoded pixel image exceeds the current OpenGL texture limit
     */
    public TextureRegion loadRegion(FileHandle file) {
        return owner.uploadForAsset(this, () -> {
            var image = TextureData.Factory.loadFromFile(file, false);
            Texture texture = SpineRenderer.createTexture(image, "Spine replacement image " + file.path());
            additionalTextures.add(texture);
            texture.setFilter(Texture.TextureFilter.Linear, Texture.TextureFilter.Linear);
            return new TextureRegion(texture);
        });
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

    /**
     * Releases atlas pages and replacement images on the owning game thread.
     * Further calls after disposal have no effect.
     */
    @Override
    public void close() {
        if (!closed) {
            owner.release(this);
        }
    }
}
