package com.xenoamess.cyan_potion.rpg_module.render;

import com.xenoamess.cyan_potion.base.GameManager;
import com.xenoamess.cyan_potion.base.memory.ResourceManager;
import com.xenoamess.cyan_potion.base.render.Texture;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Path;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.junit.jupiter.api.io.TempDir;
import org.lwjgl.glfw.GLFW;
import org.lwjgl.opengl.GL;
import org.lwjgl.opengl.GL11;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

@EnabledIfEnvironmentVariable(named = "CYAN_POTION_NATIVE_TESTS", matches = "true")
class NativeRpgTextureTest {
    @Test
    void uploadsTheWalkingAtlasOnTheContextOwner(@TempDir Path directory) throws IOException {
        Path atlasPath = directory.resolve("walking.png");
        assertTrue(ImageIO.write(new BufferedImage(12, 8, BufferedImage.TYPE_INT_ARGB), "png", atlasPath.toFile()));
        assertTrue(GLFW.glfwInit());
        long window = 0;
        try {
            GLFW.glfwDefaultWindowHints();
            GLFW.glfwWindowHint(GLFW.GLFW_VISIBLE, GLFW.GLFW_FALSE);
            window = GLFW.glfwCreateWindow(64, 64, "RPG texture test", 0, 0);
            assertNotEquals(0L, window);
            GLFW.glfwMakeContextCurrent(window);
            GL.createCapabilities();

            try (GameManager manager = new GameManager()) {
                ResourceManager resources = manager.getResourceManager();
                Texture firstFrame = resources.fetchResource(Texture.class, TextureUtils.STRING_CHARACTER,
                        atlasPath.toUri().toString(), "0", "0");
                assertTrue(TextureUtils.loadAsWalkingTexture(firstFrame));
                assertEquals(96, resources.getInMemoryResources().size());
                assertEquals(1, firstFrame.getWidth());
                assertEquals(1, firstFrame.getHeight());
                assertTrue(GL11.glIsTexture(firstFrame.getGlTexture2DInt()));
                assertEquals(GL11.GL_NO_ERROR, GL11.glGetError());
            }
        } finally {
            if (window != 0) {
                GLFW.glfwMakeContextCurrent(0);
                GL.setCapabilities(null);
                GLFW.glfwDestroyWindow(window);
            }
            GLFW.glfwTerminate();
        }
    }
}
