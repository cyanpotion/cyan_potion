package com.xenoamess.cyan_potion.engine3d;

import de.javagl.jgltf.model.GltfModels;
import de.javagl.jgltf.model.PbrMaterialModel;
import de.javagl.jgltf.model.TextureModel;
import de.javagl.jgltf.model.impl.DefaultPbrMaterialModel;
import de.javagl.jgltf.model.io.GltfAssetReader;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class GltfMaterialTest {
    @Test
    void usesOpaqueSingleSidedDefaultsWithoutAMetallicRoughnessBlock() throws IOException {
        var material = new GltfMaterial(new DefaultPbrMaterialModel(), (texture, srgb) -> {
            assertNull(texture);
            return 0;
        });
        assertEquals(0, material.alphaMode);
        assertFalse(material.doubleSided);
    }

    @Test
    void readsTextureSlotsAndColorSpacesFromGltf() throws IOException {
        String json = """
                {"asset":{"version":"2.0"}, "textures":[{},{},{},{},{}],
                 "materials":[
                   {"alphaMode":"MASK","doubleSided":true,
                    "pbrMetallicRoughness":{"baseColorTexture":{"index":0,"texCoord":0},
                                            "metallicRoughnessTexture":{"index":1}},
                    "normalTexture":{"index":2},"occlusionTexture":{"index":3},"emissiveTexture":{"index":4}},
                   {"pbrMetallicRoughness":{"baseColorTexture":{"index":0,"texCoord":1}}}]}
                """;
        var input = new ByteArrayInputStream(json.getBytes(StandardCharsets.UTF_8));
        var model = GltfModels.create(new GltfAssetReader().readWithoutReferences(input));
        var textures = new ArrayList<TextureModel>();
        var colorSpaces = new ArrayList<Boolean>();
        var material = new GltfMaterial((PbrMaterialModel) model.getMaterialModels().get(0), (texture, srgb) -> {
            textures.add(texture);
            colorSpaces.add(srgb);
            return 0;
        });
        assertEquals(1, material.alphaMode);
        assertTrue(material.doubleSided);
        assertEquals(model.getTextureModels(), textures);
        assertEquals(List.of(true, false, false, false, true), colorSpaces);

        var unsupported = (PbrMaterialModel) model.getMaterialModels().get(1);
        assertThrows(IOException.class, () -> new GltfMaterial(unsupported, (texture, srgb) -> fail()));
    }
}
