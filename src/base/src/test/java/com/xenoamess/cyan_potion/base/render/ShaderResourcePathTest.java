package com.xenoamess.cyan_potion.base.render;

import com.xenoamess.cyan_potion.base.GameManager;
import com.xenoamess.cyan_potion.base.setting_file.GameSettings;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class ShaderResourcePathTest {
    @Test
    void locatesTheVertexFileWithTheSharedResourcePathRules(@TempDir Path directory) throws IOException {
        Path literal = Files.createDirectory(directory.resolve("shader%20folder"));
        Path decoded = Files.createDirectory(directory.resolve("legacy folder"));
        for (Path folder : List.of(literal, decoded)) {
            Files.writeString(folder.resolve("section.vs"), "#version 330 core\nvoid main() { gl_Position = vec4(0.0); }\n");
        }
        List<String> shaderPaths = List.of(
                literal.toString().replace('\\', '/') + "/",
                literal.toUri().toString(),
                directory.resolve("legacy%20folder").toString().replace('\\', '/') + "/"
        );

        try (GameManager manager = new GameManager(Map.of())) {
            GameSettings settings = new GameSettings(null);
            manager.getDataCenter().setGameSettings(settings);
            for (String path : shaderPaths) {
                settings.setShaderFolderPath(path);
                // A missing fragment confirms the vertex was read before OpenGL initialization.
                var failure = assertThrows(IllegalStateException.class, () -> new Shader(manager, "section"));
                assertEquals("Failed to read fragment shader " + path + "section.fs", failure.getMessage());
            }
        }
    }
}
