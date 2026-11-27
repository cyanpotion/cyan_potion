package com.xenoamess.cyan_potion.base.render;

import com.xenoamess.cyan_potion.base.GameManager;
import com.xenoamess.cyan_potion.base.setting_file.GameSettings;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.junit.jupiter.api.io.TempDir;
import org.lwjgl.opengl.GL;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.lwjgl.glfw.GLFW.GLFW_FALSE;
import static org.lwjgl.glfw.GLFW.GLFW_VISIBLE;
import static org.lwjgl.glfw.GLFW.glfwCreateWindow;
import static org.lwjgl.glfw.GLFW.glfwDefaultWindowHints;
import static org.lwjgl.glfw.GLFW.glfwDestroyWindow;
import static org.lwjgl.glfw.GLFW.glfwGetCurrentContext;
import static org.lwjgl.glfw.GLFW.glfwInit;
import static org.lwjgl.glfw.GLFW.glfwMakeContextCurrent;
import static org.lwjgl.glfw.GLFW.glfwTerminate;
import static org.lwjgl.glfw.GLFW.glfwWindowHint;
import static org.lwjgl.opengl.GL11.GL_NO_ERROR;
import static org.lwjgl.opengl.GL11.glGetError;
import static org.lwjgl.opengl.GL11.glGetInteger;
import static org.lwjgl.opengl.GL20.GL_CURRENT_PROGRAM;
import static org.lwjgl.opengl.GL20.glGetAttribLocation;
import static org.lwjgl.opengl.GL20.glIsProgram;
import static org.lwjgl.opengl.GL20.glIsShader;

class NativeShaderFailureTest {
    private static final String VERTEX_SOURCE = """
            #version 120
            attribute vec3 vertices;
            attribute vec2 textures;
            varying vec2 texCoords;
            void main() {
                texCoords = textures;
                gl_Position = vec4(vertices, 1.0);
            }
            """;
    private static final String FRAGMENT_SOURCE = """
            #version 120
            varying vec2 texCoords;
            void main() {
                gl_FragColor = vec4(texCoords, 0.0, 1.0);
            }
            """;

    @Test
    void reportsMissingFragmentFileWithoutAnOpenGlContext(@TempDir Path folder) throws IOException {
        Files.writeString(folder.resolve("missing.vs"), VERTEX_SOURCE);
        GameManager manager = withShaderFolder(folder);

        IllegalStateException failure = assertThrows(IllegalStateException.class, () -> new Shader(manager, "missing"));

        assertTrue(failure.getMessage().contains("read fragment shader"), failure::getMessage);
        assertTrue(failure.getMessage().contains("missing.fs"), failure::getMessage);
        assertInstanceOf(IOException.class, failure.getCause());
    }

    @Test
    void reportsMissingOpenGlCapabilitiesForValidShaderSources(@TempDir Path folder) throws IOException {
        writeValidShader(folder);
        try (GameManager manager = withShaderFolder(folder)) {
            IllegalStateException failure = assertThrows(IllegalStateException.class, () -> new Shader(manager, "valid"));
            assertTrue(failure.getMessage().contains("GLCapabilities"), failure::getMessage);
        }
    }

    @Test
    @EnabledIfEnvironmentVariable(named = "CYAN_POTION_NATIVE_TESTS", matches = "true")
    void compilesAndBindsAValidProgramAfterCompileAndLinkFailures(@TempDir Path folder) throws IOException {
        Files.writeString(folder.resolve("invalid.vs"), VERTEX_SOURCE);
        Files.writeString(folder.resolve("invalid.fs"), "#version 120\nvoid main() { gl_FragColor = ; }");
        Files.writeString(folder.resolve("mismatch.vs"), VERTEX_SOURCE);
        Files.writeString(folder.resolve("mismatch.fs"), FRAGMENT_SOURCE.replace("vec2 texCoords", "vec3 texCoords")
                .replace("vec4(texCoords, 0.0, 1.0)", "vec4(texCoords, 1.0)"));
        writeValidShader(folder);
        GameManager manager = withShaderFolder(folder);

        assertTrue(glfwInit());
        long window = 0;
        try {
            glfwDefaultWindowHints();
            glfwWindowHint(GLFW_VISIBLE, GLFW_FALSE);
            window = glfwCreateWindow(64, 64, "Shader failure test", 0, 0);
            assertNotEquals(0L, window);
            glfwMakeContextCurrent(window);
            GL.createCapabilities();

            IllegalStateException compileFailure = assertThrows(IllegalStateException.class,
                    () -> new Shader(manager, "invalid"));
            assertTrue(compileFailure.getMessage().contains("compile fragment shader"), compileFailure::getMessage);
            assertTrue(compileFailure.getMessage().contains("invalid.fs"), compileFailure::getMessage);
            assertTrue(compileFailure.getMessage().lines().skip(1).anyMatch(line -> !line.isBlank()),
                    compileFailure::getMessage);

            IllegalStateException linkFailure = assertThrows(IllegalStateException.class,
                    () -> new Shader(manager, "mismatch"));
            assertTrue(linkFailure.getMessage().contains("link shader program"), linkFailure::getMessage);
            assertTrue(linkFailure.getMessage().contains("mismatch.vs"), linkFailure::getMessage);
            assertTrue(linkFailure.getMessage().contains("mismatch.fs"), linkFailure::getMessage);

            assertEquals(window, glfwGetCurrentContext());
            assertEquals(0, glGetInteger(GL_CURRENT_PROGRAM));
            assertEquals(GL_NO_ERROR, glGetError());
            try (Shader program = new Shader(manager, "valid")) {
                program.bind();
                try {
                    assertEquals(program.getProgramObject(), glGetInteger(GL_CURRENT_PROGRAM));
                    assertEquals(0, glGetAttribLocation(program.getProgramObject(), "vertices"));
                    assertEquals(1, glGetAttribLocation(program.getProgramObject(), "textures"));
                } finally {
                    Shader.unbind();
                }
            }
            assertEquals(GL_NO_ERROR, glGetError());
        } finally {
            if (window != 0) {
                glfwDestroyWindow(window);
                GL.setCapabilities(null);
            }
            glfwTerminate();
        }
    }

    @Test
    @EnabledIfEnvironmentVariable(named = "CYAN_POTION_NATIVE_TESTS", matches = "true")
    void rejectsClosingAProgramInAnUnsharedContext(@TempDir Path folder) throws IOException {
        writeValidShader(folder);
        assertTrue(glfwInit());
        long firstWindow = 0;
        long secondWindow = 0;
        try (GameManager manager = withShaderFolder(folder)) {
            glfwDefaultWindowHints();
            glfwWindowHint(GLFW_VISIBLE, GLFW_FALSE);
            firstWindow = glfwCreateWindow(64, 64, "First shader context", 0, 0);
            secondWindow = glfwCreateWindow(64, 64, "Second shader context", 0, 0);
            assertNotEquals(0L, firstWindow);
            assertNotEquals(0L, secondWindow);
            glfwMakeContextCurrent(firstWindow);
            GL.createCapabilities();

            int firstProgram;
            try (Shader first = new Shader(manager, "valid")) {
                firstProgram = first.getProgramObject();
                glfwMakeContextCurrent(secondWindow);
                try {
                    GL.createCapabilities();
                    int secondProgram;
                    try (Shader second = new Shader(manager, "valid")) {
                        secondProgram = second.getProgramObject();
                        assertAll(
                                () -> assertThrows(IllegalStateException.class, first::close),
                                () -> assertEquals(firstProgram, first.getProgramObject(), "first program remains open"),
                                () -> assertTrue(glIsProgram(secondProgram), "second program " + secondProgram),
                                () -> assertTrue(glIsShader(second.getVertexShaderObject()), "second vertex shader"),
                                () -> assertTrue(glIsShader(second.getFragmentShaderObject()), "second fragment shader"),
                                () -> assertEquals(GL_NO_ERROR, glGetError()));
                    }
                    assertFalse(glIsProgram(secondProgram));
                    assertEquals(GL_NO_ERROR, glGetError());
                } finally {
                    glfwMakeContextCurrent(firstWindow);
                    GL.createCapabilities();
                }
                first.bind();
                try {
                    assertEquals(firstProgram, glGetInteger(GL_CURRENT_PROGRAM));
                } finally {
                    Shader.unbind();
                }
            }
            assertFalse(glIsProgram(firstProgram));
            assertEquals(GL_NO_ERROR, glGetError());
        } finally {
            glfwMakeContextCurrent(0);
            GL.setCapabilities(null);
            if (secondWindow != 0) {
                glfwDestroyWindow(secondWindow);
            }
            if (firstWindow != 0) {
                glfwDestroyWindow(firstWindow);
            }
            glfwTerminate();
        }
    }

    @Test
    @EnabledIfEnvironmentVariable(named = "CYAN_POTION_NATIVE_TESTS", matches = "true")
    void releasesTheCompiledObjectsAfterSelectingAnotherProgram(@TempDir Path folder) throws IOException {
        writeValidShader(folder);
        assertTrue(glfwInit());
        long window = 0;
        try (GameManager manager = withShaderFolder(folder)) {
            glfwDefaultWindowHints();
            glfwWindowHint(GLFW_VISIBLE, GLFW_FALSE);
            window = glfwCreateWindow(64, 64, "Shader program ownership", 0, 0);
            assertNotEquals(0L, window);
            glfwMakeContextCurrent(window);
            GL.createCapabilities();

            try (Shader original = new Shader(manager, "valid"); Shader selected = new Shader(manager, "valid")) {
                int program = original.getProgramObject();
                int vertex = original.getVertexShaderObject();
                int fragment = original.getFragmentShaderObject();
                int selectedProgram = selected.getProgramObject();
                int selectedVertex = selected.getVertexShaderObject();
                int selectedFragment = selected.getFragmentShaderObject();

                original.getUniformLocationMap().put("cached", 0);
                original.setProgramObject(selectedProgram);
                original.setVertexShaderObject(selectedVertex);
                original.setFragmentShaderObject(selectedFragment);
                assertTrue(original.getUniformLocationMap().isEmpty());
                try {
                    original.bind();
                    assertEquals(selectedProgram, glGetInteger(GL_CURRENT_PROGRAM));
                } finally {
                    Shader.unbind();
                }

                original.close();
                original.close();

                assertAll(
                        () -> assertFalse(glIsProgram(program), "original program released"),
                        () -> assertFalse(glIsShader(vertex), "original vertex released"),
                        () -> assertFalse(glIsShader(fragment), "original fragment released"),
                        () -> assertTrue(glIsProgram(selectedProgram), "selected program retained"),
                        () -> assertTrue(glIsShader(selectedVertex), "selected vertex retained"),
                        () -> assertTrue(glIsShader(selectedFragment), "selected fragment retained"),
                        () -> assertEquals(0, original.getProgramObject()),
                        () -> assertThrows(IllegalStateException.class,
                                () -> original.setProgramObject(selectedProgram)),
                        () -> assertEquals(GL_NO_ERROR, glGetError()));
                try {
                    selected.bind();
                    assertEquals(selectedProgram, glGetInteger(GL_CURRENT_PROGRAM));
                } finally {
                    Shader.unbind();
                }
            }
            assertEquals(GL_NO_ERROR, glGetError());
        } finally {
            glfwMakeContextCurrent(0);
            GL.setCapabilities(null);
            if (window != 0) {
                glfwDestroyWindow(window);
            }
            glfwTerminate();
        }
    }

    private static void writeValidShader(Path folder) throws IOException {
        Files.writeString(folder.resolve("valid.vs"), VERTEX_SOURCE);
        Files.writeString(folder.resolve("valid.fs"), FRAGMENT_SOURCE);
    }

    private static GameManager withShaderFolder(Path folder) {
        GameManager manager = new GameManager();
        GameSettings settings = new GameSettings(null);
        settings.setShaderFolderPath(folder.toUri().toString());
        manager.getDataCenter().setGameSettings(settings);
        return manager;
    }
}
