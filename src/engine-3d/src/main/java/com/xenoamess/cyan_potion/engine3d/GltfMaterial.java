package com.xenoamess.cyan_potion.engine3d;

import de.javagl.jgltf.model.PbrMaterialModel;
import de.javagl.jgltf.model.TextureInfoModel;
import de.javagl.jgltf.model.TextureModel;
import de.javagl.jgltf.model.impl.DefaultPbrMetallicRoughnessModel;

import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.Objects;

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

    GltfMaterial(PbrMaterialModel material, TextureLoader loader) throws IOException {
        // JglTF leaves omitted properties null, including the entire metallic-roughness block.
        var pbr = Objects.requireNonNullElseGet(material.getPbrMetallicRoughnessModel(),
                DefaultPbrMetallicRoughnessModel::new);
        doubleSided = Boolean.TRUE.equals(material.isDoubleSided());
        alphaMode = switch (Objects.requireNonNullElse(material.getAlphaMode(), PbrMaterialModel.AlphaMode.OPAQUE)) {
            case OPAQUE -> 0;
            case MASK -> 1;
            case BLEND -> 2;
        };
        cutoff = factor(material.getAlphaCutoff(), 0.5f);
        base = GltfAccess.floats(pbr.getBaseColorFactor(), 1, 1, 1, 1);
        emissive = GltfAccess.floats(material.getEmissiveFactor(), 0, 0, 0);
        metallic = factor(pbr.getMetallicFactor(), 1);
        roughness = factor(pbr.getRoughnessFactor(), 1);
        normal = material.getNormalTexture() == null ? 0 : factor(material.getNormalScale(), 1);
        occlusion = factor(material.getOcclusionStrength(), 1);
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
                load(loader, pbr.getBaseColorTexture(), true),
                load(loader, pbr.getMetallicRoughnessTexture(), false),
                load(loader, material.getNormalTexture(), false),
                load(loader, material.getOcclusionTexture(), false),
                load(loader, material.getEmissiveTexture(), true)
        };
    }

    private static float factor(Double value, float fallback) {
        return value == null ? fallback : value.floatValue();
    }

    private static int load(TextureLoader loader, TextureInfoModel info, boolean srgb) throws IOException {
        if (info != null && info.getTexCoord() != null && info.getTexCoord() != 0) {
            throw new IOException("Only TEXCOORD_0 is supported on glTF materials");
        }
        return loader.upload(info == null ? null : info.getTextureModel(), srgb);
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
