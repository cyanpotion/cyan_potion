package com.xenoamess.cyan_potion.engine3d;

import de.javagl.jgltf.model.TextureModel;
import de.javagl.jgltf.model.v2.MaterialModelV2;

import java.io.IOException;
import java.util.List;
import java.util.Map;

import static org.lwjgl.opengl.GL33.*;

final class GltfMaterial {
    interface TextureLoader {
        int upload(TextureModel source, boolean srgb) throws IOException;
    }

    private final float[] base;
    private final float[] emissive;
    private final float[] specularColor;
    private final float metallic;
    private final float roughness;
    private final float normal;
    private final float occlusion;
    private final float specular;
    private final float cutoff;
    private final boolean unlit;
    private final int[] textures;
    final int alphaMode;
    final boolean doubleSided;

    GltfMaterial(MaterialModelV2 material, TextureLoader loader) throws IOException {
        doubleSided = material.isDoubleSided();
        alphaMode = switch (material.getAlphaMode()) {
            case OPAQUE -> 0;
            case MASK -> 1;
            case BLEND -> 2;
        };
        cutoff = material.getAlphaCutoff();
        base = material.getBaseColorFactor();
        emissive = material.getEmissiveFactor();
        metallic = material.getMetallicFactor();
        roughness = material.getRoughnessFactor();
        normal = material.getNormalTexture() != null ? material.getNormalScale() : 0;
        occlusion = material.getOcclusionStrength();
        var extensions = material.getExtensions();
        unlit = extensions != null && extensions.containsKey("KHR_materials_unlit");
        Map<?, ?> spec = extensions != null && extensions.get("KHR_materials_specular") instanceof Map<?, ?> info
                ? info : Map.of();
        specular = spec.get("specularFactor") instanceof Number number ? number.floatValue() : 1;
        if (spec.get("specularColorFactor") instanceof List<?> rgb) {
            specularColor = new float[]{((Number) rgb.get(0)).floatValue(), ((Number) rgb.get(1)).floatValue(),
                    ((Number) rgb.get(2)).floatValue()};
        } else {
            specularColor = new float[]{1, 1, 1};
        }
        textures = new int[]{
                load(loader, material.getBaseColorTexture(), material.getBaseColorTexcoord(), true),
                load(loader, material.getMetallicRoughnessTexture(), material.getMetallicRoughnessTexcoord(), false),
                load(loader, material.getNormalTexture(), material.getNormalTexcoord(), false),
                load(loader, material.getOcclusionTexture(), material.getOcclusionTexcoord(), false),
                load(loader, material.getEmissiveTexture(), material.getEmissiveTexcoord(), true)
        };
    }

    private static int load(TextureLoader loader, TextureModel texture, Integer uv, boolean srgb) throws IOException {
        if (texture != null && uv != null && uv != 0) {
            throw new IOException("Only TEXCOORD_0 is supported on glTF materials");
        }
        return loader.upload(texture, srgb);
    }

    void bind(Uniforms uniforms) {
        glUniform4fv(uniforms.base(), base);
        glUniform3fv(uniforms.emissive(), emissive);
        glUniform4f(uniforms.surface(), metallic, roughness, normal, occlusion);
        glUniform4f(uniforms.specular(), specularColor[0], specularColor[1], specularColor[2], specular);
        glUniform1i(uniforms.alphaMode(), alphaMode);
        glUniform1f(uniforms.alphaCutoff(), cutoff);
        glUniform1i(uniforms.unlit(), unlit ? 1 : 0);
        for (int i = 0; i < textures.length; i++) {
            glActiveTexture(GL_TEXTURE0 + i);
            glBindTexture(GL_TEXTURE_2D, textures[i]);
        }
    }

    record Uniforms(int base, int emissive, int surface, int specular, int alphaMode, int alphaCutoff, int unlit) {
        static Uniforms find(int program) {
            String[] names = {"baseFactor", "emissiveFactor", "surface", "specular", "alphaMode", "alphaCutoff", "unlit"};
            int[] ids = new int[names.length];
            for (int i = 0; i < names.length; i++) {
                ids[i] = glGetUniformLocation(program, names[i]);
            }
            return new Uniforms(ids[0], ids[1], ids[2], ids[3], ids[4], ids[5], ids[6]);
        }
    }
}
