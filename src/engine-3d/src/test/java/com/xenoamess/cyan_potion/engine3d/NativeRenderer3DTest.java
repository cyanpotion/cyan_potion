package com.xenoamess.cyan_potion.engine3d;

import org.joml.Matrix4f;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.lwjgl.opengl.GL;
import org.lwjgl.system.MemoryStack;

import static org.junit.jupiter.api.Assertions.*;
import static org.lwjgl.glfw.GLFW.*;
import static org.lwjgl.opengl.GL11.*;
import static org.lwjgl.opengl.GL13.*;
import static org.lwjgl.opengl.GL15.*;
import static org.lwjgl.opengl.GL20.GL_CURRENT_PROGRAM;
import static org.lwjgl.opengl.GL30.*;

@EnabledIfEnvironmentVariable(named = "CYAN_POTION_NATIVE_TESTS", matches = "true")
class NativeRenderer3DTest {
    @Test
    void rendersTextureAndKeepsMeshBuffersOwnedByTheirRenderer() {
        assertTrue(glfwInit());
        long window = 0;
        try {
            glfwDefaultWindowHints();
            glfwWindowHint(GLFW_VISIBLE, GLFW_FALSE);
            glfwWindowHint(GLFW_CONTEXT_VERSION_MAJOR, 3);
            glfwWindowHint(GLFW_CONTEXT_VERSION_MINOR, 3);
            window = glfwCreateWindow(64, 64, "3D renderer test", 0, 0);
            assertNotEquals(0, window);
            glfwMakeContextCurrent(window);
            GL.createCapabilities();
            verifyRenderer();
        } finally {
            if (window != 0) {
                glfwDestroyWindow(window);
                GL.setCapabilities(null);
            }
            glfwTerminate();
        }
    }

    private static void verifyRenderer() {
        Mesh mesh = new Mesh(
                new float[]{-0.8f, -0.8f, 0, 0.8f, -0.8f, 0, 0, 0.8f, 0},
                new float[]{0, 0, 1, 0, 0, 1, 0, 0, 1},
                new float[]{0, 0, 1, 0, 0.5f, 1}, new int[]{0, 1, 2});
        Material material = new Material(1, 0, 0);
        int priorTexture = glGenTextures();
        int diffuseTexture = glGenTextures();
        int priorVao = glGenVertexArrays();
        int priorBuffer = glGenBuffers();
        Renderer3DImpl first = new Renderer3DImpl();
        Renderer3DImpl second = new Renderer3DImpl();
        try (MemoryStack stack = MemoryStack.stackPush()) {
            glActiveTexture(GL_TEXTURE0);
            glBindTexture(GL_TEXTURE_2D, diffuseTexture);
            glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA, 1, 1, 0, GL_RGBA, GL_UNSIGNED_BYTE,
                    stack.bytes((byte) 0, (byte) 255, (byte) 0, (byte) 255));
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_NEAREST);
            glBindTexture(GL_TEXTURE_2D, priorTexture);
            glActiveTexture(GL_TEXTURE1);
            glBindVertexArray(priorVao);
            glBindBuffer(GL_ARRAY_BUFFER, priorBuffer);
            glDisable(GL_DEPTH_TEST);
            glDisable(GL_CULL_FACE);
            glDepthFunc(GL_ALWAYS);
            glViewport(0, 0, 64, 64);
            glClear(GL_COLOR_BUFFER_BIT | GL_DEPTH_BUFFER_BIT);
            material.setDiffuseTextureId(diffuseTexture);

            first.begin();
            first.renderMesh(mesh, material, new Matrix4f());
            int firstVao = mesh.getVaoId();
            int firstBuffer = mesh.getVboPositionId();
            first.renderMesh(mesh, material, new Matrix4f());
            assertEquals(firstVao, mesh.getVaoId());
            first.end();

            var pixel = stack.malloc(4);
            glReadPixels(32, 32, 1, 1, GL_RGBA, GL_UNSIGNED_BYTE, pixel);
            assertEquals(0, Byte.toUnsignedInt(pixel.get(0)));
            assertTrue(Byte.toUnsignedInt(pixel.get(1)) > 100);
            assertEquals(0, Byte.toUnsignedInt(pixel.get(2)));
            assertEquals(GL_TEXTURE1, glGetInteger(GL_ACTIVE_TEXTURE));
            assertEquals(priorVao, glGetInteger(GL_VERTEX_ARRAY_BINDING));
            assertEquals(priorBuffer, glGetInteger(GL_ARRAY_BUFFER_BINDING));
            assertEquals(0, glGetInteger(GL_CURRENT_PROGRAM));
            assertEquals(GL_ALWAYS, glGetInteger(GL_DEPTH_FUNC));
            assertFalse(glIsEnabled(GL_DEPTH_TEST));
            assertFalse(glIsEnabled(GL_CULL_FACE));
            glActiveTexture(GL_TEXTURE0);
            assertEquals(priorTexture, glGetInteger(GL_TEXTURE_BINDING_2D));

            second.begin();
            second.renderMesh(mesh, material, new Matrix4f());
            int secondVao = mesh.getVaoId();
            second.end();
            assertNotEquals(firstVao, secondVao);
            first.dispose();
            assertFalse(glIsVertexArray(firstVao));
            assertFalse(glIsBuffer(firstBuffer));
            assertTrue(glIsVertexArray(secondVao));
            assertTrue(mesh.isUploaded());
            second.dispose();
            assertFalse(glIsVertexArray(secondVao));
            assertFalse(mesh.isUploaded());

            first.begin();
            first.renderMesh(mesh, material, new Matrix4f());
            assertTrue(mesh.isUploaded());
            first.dispose();
            assertFalse(mesh.isUploaded());
            assertFalse(first.supportsFeature(Renderer3D.Feature.NORMAL_MAPPING));
            assertEquals(GL_NO_ERROR, glGetError());
        } finally {
            second.dispose();
            first.dispose();
            glDeleteTextures(priorTexture);
            glDeleteTextures(diffuseTexture);
            glDeleteBuffers(priorBuffer);
            glDeleteVertexArrays(priorVao);
        }
    }
}
