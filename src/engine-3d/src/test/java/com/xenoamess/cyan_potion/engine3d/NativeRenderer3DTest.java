package com.xenoamess.cyan_potion.engine3d;

import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.junit.jupiter.api.io.TempDir;
import org.lwjgl.opengl.GL;
import org.lwjgl.system.MemoryStack;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Base64;

import static org.junit.jupiter.api.Assertions.*;
import static org.lwjgl.glfw.GLFW.*;
import static org.lwjgl.opengl.GL11.*;
import static org.lwjgl.opengl.GL13.*;
import static org.lwjgl.opengl.GL15.*;
import static org.lwjgl.opengl.GL20.GL_CURRENT_PROGRAM;
import static org.lwjgl.opengl.GL30.*;
import static org.lwjgl.opengl.GL33.GL_SAMPLER_BINDING;
import static org.lwjgl.opengl.GL33.glBindSampler;
import static org.lwjgl.opengl.GL33.glDeleteSamplers;
import static org.lwjgl.opengl.GL33.glGenSamplers;
import static org.lwjgl.opengl.GL33.glSamplerParameteri;

@EnabledIfEnvironmentVariable(named = "CYAN_POTION_NATIVE_TESTS", matches = "true")
class NativeRenderer3DTest {
    @Test
    void rendersTextureAndKeepsMeshBuffersOwnedByTheirRenderer() {
        withContext(NativeRenderer3DTest::verifyRenderer);
    }

    @Test
    void drawsSkinnedGltfWithDefaultMaterialAndSparseMorph() throws Exception {
        Path gltf = Path.of(getClass().getResource("/sparse-skinned-triangle.gltf").toURI());
        withContext(() -> {
            glViewport(0, 0, 64, 64);
            glDrawBuffer(GL_BACK);
            glReadBuffer(GL_BACK);
            glClearColor(0, 0, 0, 1);
            // Center the origin by canceling the equally weighted joints' translation.
            var world = new Matrix4f().translation(-0.5f, -1, -1.5f);
            var projection = new Matrix4f();
            var camera = new Vector3f(0, 0, 2);
            try (var renderer = assertDoesNotThrow(() -> new GltfRenderer(gltf)); var stack = MemoryStack.stackPush()) {
                var pixel = stack.malloc(4);
                glClear(GL_COLOR_BUFFER_BIT | GL_DEPTH_BUFFER_BIT);
                renderer.draw(projection, world, camera);
                glReadPixels(38, 38, 1, 1, GL_RGBA, GL_UNSIGNED_BYTE, pixel);
                assertNotEquals(0, pixel.get(0), "Inside the bind pose triangle");
                glReadPixels(52, 48, 1, 1, GL_RGBA, GL_UNSIGNED_BYTE, pixel);
                assertEquals(0, pixel.get(0), "Outside the bind pose triangle");

                renderer.setMorphWeight(2, 0, 1);
                glClear(GL_COLOR_BUFFER_BIT | GL_DEPTH_BUFFER_BIT);
                renderer.draw(projection, world, camera);
                glReadPixels(52, 48, 1, 1, GL_RGBA, GL_UNSIGNED_BYTE, pixel);
                assertNotEquals(0, pixel.get(0), "Inside the morphed triangle");
                assertEquals(GL_NO_ERROR, glGetError());
            }
        });
    }

    @Test
    void sortsBlendedGltfBackToFrontAndKeepsDepthTiesInSceneOrder(@TempDir Path directory) throws Exception {
        ByteBuffer positions = ByteBuffer.allocate(36).order(ByteOrder.LITTLE_ENDIAN);
        for (float coordinate : new float[]{-.8f, -.8f, 0, .8f, -.8f, 0, 0, .8f, 0}) {
            positions.putFloat(coordinate);
        }
        Path gltf = Files.writeString(directory.resolve("overlap.gltf"), """
                {"asset":{"version":"2.0"},"scene":0,"extensionsUsed":["KHR_materials_unlit"],
                 "scenes":[{"nodes":[0,1]}],
                 "nodes":[{"mesh":0,"translation":[0,0,-0.25]},{"mesh":1,"translation":[0,0,0.25]}],
                 "buffers":[{"byteLength":36,"uri":"data:application/octet-stream;base64,%s"}],
                 "bufferViews":[{"buffer":0,"byteLength":36,"target":34962}],
                 "accessors":[{"bufferView":0,"componentType":5126,"count":3,"type":"VEC3",
                   "min":[-0.8,-0.8,0],"max":[0.8,0.8,0]}],
                 "meshes":[{"primitives":[{"attributes":{"POSITION":0},"material":0}]},
                           {"primitives":[{"attributes":{"POSITION":0},"material":1}]}],
                 "materials":[
                   {"alphaMode":"BLEND","doubleSided":true,"extensions":{"KHR_materials_unlit":{}},
                    "pbrMetallicRoughness":{"baseColorFactor":[1,0,0,0.5]}},
                   {"alphaMode":"BLEND","doubleSided":true,"extensions":{"KHR_materials_unlit":{}},
                    "pbrMetallicRoughness":{"baseColorFactor":[0,1,0,0.5]}}]}
                """.formatted(Base64.getEncoder().encodeToString(positions.array())));
        withContext(() -> {
            glViewport(0, 0, 64, 64);
            glDrawBuffer(GL_BACK);
            glReadBuffer(GL_BACK);
            glDisable(GL_DITHER);
            glClearColor(0, 0, 0, 1);
            glClearDepth(1);
            glDepthMask(true);
            var world = new Matrix4f();
            var projection = new Matrix4f();
            var camera = new Vector3f(0, 0, 2);
            try (var renderer = assertDoesNotThrow(() -> new GltfRenderer(gltf)); var stack = MemoryStack.stackPush()) {
                var pixel = stack.malloc(4);
                for (float depthScale : new float[]{1, 0, -1, 1, 0}) {
                    glClear(GL_COLOR_BUFFER_BIT | GL_DEPTH_BUFFER_BIT);
                    renderer.draw(projection.m22(depthScale), world, camera);
                    glReadPixels(32, 32, 1, 1, GL_RGBA, GL_UNSIGNED_BYTE, pixel);
                    int red = depthScale > 0 ? 128 : 64;
                    int green = depthScale > 0 ? 64 : 128;
                    assertEquals(red, Byte.toUnsignedInt(pixel.get(0)), 1, "red at depth scale " + depthScale);
                    assertEquals(green, Byte.toUnsignedInt(pixel.get(1)), 1, "green at depth scale " + depthScale);
                    assertEquals(0, Byte.toUnsignedInt(pixel.get(2)));
                }
                assertEquals(GL_NO_ERROR, glGetError());
            }
        });
    }

    @Test
    void readsOneCompleteDiffuseColorForEachDraw() {
        withContext(() -> {
            Renderer3DImpl renderer = new Renderer3DImpl();
            renderer.setDepthTest(false);
            try (MemoryStack stack = MemoryStack.stackPush()) {
                glViewport(0, 0, 64, 64);
                glDrawBuffer(GL_BACK);
                glReadBuffer(GL_BACK);
                glDisable(GL_DITHER);
                glClearColor(0, 0, 0, 1);
                Vector3f[] colors = {new Vector3f(1, 0, 0), new Vector3f(0, 1, 0), new Vector3f(0, 0, 1)};
                var material = new Material() {
                    private int reads;

                    @Override
                    public Vector3f getDiffuseColor() {
                        return colors[reads++ % colors.length];
                    }
                };
                var mesh = triangle();
                var transform = new Matrix4f();
                var pixel = stack.malloc(4);
                renderer.begin();

                for (int channel = 0; channel < colors.length; channel++) {
                    glClear(GL_COLOR_BUFFER_BIT);
                    renderer.renderMesh(mesh, material, transform);
                    glReadPixels(32, 32, 1, 1, GL_RGBA, GL_UNSIGNED_BYTE, pixel);

                    int lit = Byte.toUnsignedInt(pixel.get(channel));
                    int firstOther = Byte.toUnsignedInt(pixel.get((channel + 1) % 3));
                    int secondOther = Byte.toUnsignedInt(pixel.get((channel + 2) % 3));
                    int expectedReads = channel + 1;
                    assertAll(
                            () -> assertEquals(173, lit, 1.0, "selected diffuse channel"),
                            () -> assertEquals(0, firstOther, "first unselected diffuse channel"),
                            () -> assertEquals(0, secondOther, "second unselected diffuse channel"),
                            () -> assertEquals(expectedReads, material.reads, "diffuse color reads"));
                }
                renderer.end();
                assertEquals(GL_NO_ERROR, glGetError());
            } finally {
                renderer.dispose();
            }
        });
    }

    @Test
    void samplesTheMaterialTextureAndRestoresTheCallersSamplers() {
        withContext(() -> {
            Renderer3DImpl renderer = new Renderer3DImpl();
            renderer.setDepthTest(false);
            int texture = glGenTextures();
            int mipmapSampler = glGenSamplers();
            int otherSampler = glGenSamplers();
            try (MemoryStack stack = MemoryStack.stackPush()) {
                glBindTexture(GL_TEXTURE_2D, texture);
                glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA, 2, 1, 0, GL_RGBA, GL_UNSIGNED_BYTE,
                        stack.bytes((byte) 0, (byte) 255, (byte) 0, (byte) 255,
                                (byte) 0, (byte) 255, (byte) 0, (byte) 255));
                glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_NEAREST);
                glSamplerParameteri(mipmapSampler, GL_TEXTURE_MIN_FILTER, GL_NEAREST_MIPMAP_NEAREST);
                glBindSampler(1, otherSampler);
                glActiveTexture(GL_TEXTURE1);
                glViewport(0, 0, 64, 64);

                Mesh mesh = triangle();
                Material material = new Material(1, 0, 0);
                material.setDiffuseTextureId(texture);
                var transform = new Matrix4f();
                var pixel = stack.malloc(4);
                glClearColor(0, 0, 1, 0);
                glClear(GL_COLOR_BUFFER_BIT);
                renderer.begin();
                renderer.renderMesh(mesh, material, transform);
                renderer.end();
                glReadPixels(32, 32, 1, 1, GL_RGBA, GL_UNSIGNED_BYTE, pixel);
                int green = Byte.toUnsignedInt(pixel.get(1));
                assertTrue(green > 100, "the material's level-zero texture must be visible");

                glBindSampler(0, mipmapSampler);
                glClear(GL_COLOR_BUFFER_BIT);
                renderer.begin();
                renderer.renderMesh(mesh, material, transform);
                renderer.end();
                glReadPixels(32, 32, 1, 1, GL_RGBA, GL_UNSIGNED_BYTE, pixel);

                int activeTexture = glGetInteger(GL_ACTIVE_TEXTURE);
                glActiveTexture(GL_TEXTURE1);
                int restoredOtherSampler = glGetInteger(GL_SAMPLER_BINDING);
                glActiveTexture(GL_TEXTURE0);
                int restoredMipmapSampler = glGetInteger(GL_SAMPLER_BINDING);
                glActiveTexture(activeTexture);

                assertAll(
                        () -> assertEquals(green, Byte.toUnsignedInt(pixel.get(1)), "green with caller sampler"),
                        () -> assertEquals(GL_TEXTURE1, activeTexture),
                        () -> assertEquals(mipmapSampler, restoredMipmapSampler),
                        () -> assertEquals(otherSampler, restoredOtherSampler),
                        () -> assertEquals(GL_NO_ERROR, glGetError()));
            } finally {
                renderer.dispose();
                glDeleteSamplers(otherSampler);
                glDeleteSamplers(mipmapSampler);
                glDeleteTextures(texture);
            }
        });
    }

    @Test
    void drawsOpaqueMaterialIndependentlyOfCallerBlending() {
        withContext(() -> {
            Renderer3DImpl renderer = new Renderer3DImpl();
            renderer.setDepthTest(false);
            try (MemoryStack stack = MemoryStack.stackPush()) {
                glViewport(0, 0, 64, 64);
                glDrawBuffer(GL_BACK);
                glDisable(GL_DITHER);
                glClearColor(0.25f, 0, 0, 1);
                glClear(GL_COLOR_BUFFER_BIT);
                glBlendFunc(GL_ONE, GL_ONE);
                glBlendEquation(GL_FUNC_ADD);
                glEnablei(GL_BLEND, 0);
                glEnablei(GL_BLEND, 1);
                glDisablei(GL_BLEND, 2);

                renderer.begin();
                boolean mainBlendsDuringFrame = glIsEnabledi(GL_BLEND, 0);
                boolean otherBlendsDuringFrame = glIsEnabledi(GL_BLEND, 1);
                renderer.renderMesh(triangle(), new Material(0, 1, 0), new Matrix4f());
                renderer.end();

                var pixel = stack.malloc(4);
                glReadPixels(32, 32, 1, 1, GL_RGBA, GL_UNSIGNED_BYTE, pixel);
                assertAll(
                        () -> assertEquals(0, Byte.toUnsignedInt(pixel.get(0)), "background red in opaque material"),
                        () -> assertEquals(173, Byte.toUnsignedInt(pixel.get(1)), 1.0, "visible green material"),
                        () -> assertFalse(mainBlendsDuringFrame),
                        () -> assertTrue(otherBlendsDuringFrame),
                        () -> assertTrue(glIsEnabledi(GL_BLEND, 0)),
                        () -> assertTrue(glIsEnabledi(GL_BLEND, 1)),
                        () -> assertFalse(glIsEnabledi(GL_BLEND, 2)),
                        () -> assertEquals(GL_ONE, glGetInteger(GL_BLEND_SRC_RGB)),
                        () -> assertEquals(GL_ONE, glGetInteger(GL_BLEND_DST_RGB)),
                        () -> assertEquals(GL_FUNC_ADD, glGetInteger(GL_BLEND_EQUATION_RGB)),
                        () -> assertEquals(GL_NO_ERROR, glGetError()));
            } finally {
                renderer.dispose();
            }
        });
    }

    @Test
    void lightsNonUniformAndProjectiveTransformsWithTheFullNormalMatrix() {
        withContext(() -> {
            Renderer3DImpl renderer = new Renderer3DImpl();
            renderer.setDepthTest(false);
            try (MemoryStack stack = MemoryStack.stackPush()) {
                glViewport(0, 0, 64, 64);
                glClearColor(0, 0, 0, 1);
                Mesh base = triangle();
                Mesh mesh = new Mesh(base.getPositions(), new float[]{0, 1, 1, 0, 1, 1, 0, 1, 1},
                        base.getTexCoords(), base.getIndices());
                Material material = new Material(0, 1, 0);
                var affine = new Matrix4f().translation(0.1f, -0.05f, 0.2f).scale(0.6f, 0.7f, 0.3f);
                var projective = new Matrix4f(affine).m23(0.8f);
                var pixel = stack.malloc(4);

                renderer.begin();
                glClear(GL_COLOR_BUFFER_BIT);
                renderer.renderMesh(mesh, material, affine);
                glReadPixels(32, 32, 1, 1, GL_RGBA, GL_UNSIGNED_BYTE, pixel);
                assertEquals(219, Byte.toUnsignedInt(pixel.get(1)), 1.0, "non-uniform scale");

                glClear(GL_COLOR_BUFFER_BIT);
                renderer.renderMesh(mesh, material, projective);
                glReadPixels(32, 32, 1, 1, GL_RGBA, GL_UNSIGNED_BYTE, pixel);
                assertEquals(200, Byte.toUnsignedInt(pixel.get(1)), 1.0, "projective transform");
                renderer.end();
                assertEquals(GL_NO_ERROR, glGetError());
            } finally {
                renderer.dispose();
            }
        });
    }

    @Test
    void writesDepthForOcclusionAndRestoresTheCallersMask() {
        withContext(() -> {
            Renderer3DImpl renderer = new Renderer3DImpl();
            try (MemoryStack stack = MemoryStack.stackPush()) {
                glViewport(0, 0, 64, 64);
                glDepthMask(true);
                glClear(GL_COLOR_BUFFER_BIT | GL_DEPTH_BUFFER_BIT);
                glDepthMask(false);
                Mesh mesh = triangle();

                renderer.begin();
                renderer.renderMesh(mesh, new Material(1, 0, 0), new Matrix4f().translation(0, 0, -0.5f));
                renderer.renderMesh(mesh, new Material(0, 1, 0), new Matrix4f().translation(0, 0, 0.5f));
                renderer.end();

                var pixel = stack.malloc(4);
                glReadPixels(32, 32, 1, 1, GL_RGBA, GL_UNSIGNED_BYTE, pixel);
                assertEquals(0, Byte.toUnsignedInt(pixel.get(1)), "far triangle must remain hidden");
                assertTrue(Byte.toUnsignedInt(pixel.get(0)) > 100, "near triangle must remain visible");
                assertFalse(glGetBoolean(GL_DEPTH_WRITEMASK));
                assertEquals(GL_NO_ERROR, glGetError());
            } finally {
                renderer.dispose();
            }
        });
    }

    @Test
    void clearsDepthAndRestoresTheCallersMask() {
        withContext(() -> {
            Renderer3DImpl renderer = new Renderer3DImpl();
            try (MemoryStack stack = MemoryStack.stackPush()) {
                renderer.init();
                glDepthMask(true);
                glClearDepth(0.25);
                glClear(GL_DEPTH_BUFFER_BIT);
                var depth = stack.mallocFloat(1);
                glReadPixels(32, 32, 1, 1, GL_DEPTH_COMPONENT, GL_FLOAT, depth);
                assertEquals(0.25f, depth.get(0), 0.0001f);
                glClearDepth(0.75);
                glDepthMask(false);

                renderer.clearDepthBuffer();

                glReadPixels(32, 32, 1, 1, GL_DEPTH_COMPONENT, GL_FLOAT, depth);
                assertEquals(0.75f, depth.get(0), 0.0001f);
                assertFalse(glGetBoolean(GL_DEPTH_WRITEMASK));
                assertEquals(GL_NO_ERROR, glGetError());
            } finally {
                renderer.dispose();
            }
        });
    }

    @Test
    void rejectsClearingAnotherContextAfterInitialization() {
        withContext(() -> {
            long owner = glfwGetCurrentContext();
            var ownerCapabilities = GL.getCapabilities();
            long other = glfwCreateWindow(64, 64, "Other clear context", 0, 0);
            assertNotEquals(0, other);
            Renderer3DImpl renderer = new Renderer3DImpl();
            try (MemoryStack stack = MemoryStack.stackPush()) {
                var color = stack.mallocFloat(4);
                var depth = stack.mallocFloat(1);
                glDepthMask(false);
                renderer.setClearColor(0.125f, 0, 0, 1);
                glGetFloatv(GL_COLOR_CLEAR_VALUE, color);
                assertEquals(0.125f, color.get(0));
                glClearDepth(0.125);
                renderer.clearDepthBuffer();
                glReadPixels(32, 32, 1, 1, GL_DEPTH_COMPONENT, GL_FLOAT, depth);
                assertEquals(0.125f, depth.get(0), 0.0001f);
                assertFalse(glGetBoolean(GL_DEPTH_WRITEMASK));
                renderer.init();

                glfwMakeContextCurrent(other);
                GL.createCapabilities();
                glClearColor(0.25f, 0, 0, 1);
                glDepthMask(true);
                glClearDepth(0.25);
                glClear(GL_DEPTH_BUFFER_BIT);
                glClearDepth(0.75);
                glDepthMask(false);

                assertAll(
                        () -> assertThrows(IllegalStateException.class, () -> renderer.setClearColor(1, 0, 0, 1)),
                        () -> assertThrows(IllegalStateException.class, renderer::clearDepthBuffer),
                        () -> {
                            glGetFloatv(GL_COLOR_CLEAR_VALUE, color);
                            assertEquals(0.25f, color.get(0), "other context's clear color");
                        },
                        () -> {
                            glReadPixels(32, 32, 1, 1, GL_DEPTH_COMPONENT, GL_FLOAT, depth);
                            assertEquals(0.25f, depth.get(0), 0.0001f, "other context's depth pixel");
                        });
                assertFalse(glGetBoolean(GL_DEPTH_WRITEMASK));
                assertEquals(GL_NO_ERROR, glGetError());

                glfwMakeContextCurrent(owner);
                GL.setCapabilities(ownerCapabilities);
                renderer.setClearColor(0.5f, 0, 0, 1);
                glGetFloatv(GL_COLOR_CLEAR_VALUE, color);
                assertEquals(0.5f, color.get(0));
                glClearDepth(0.5);
                renderer.clearDepthBuffer();
                glReadPixels(32, 32, 1, 1, GL_DEPTH_COMPONENT, GL_FLOAT, depth);
                assertEquals(0.5f, depth.get(0), 0.0001f);
                assertFalse(glGetBoolean(GL_DEPTH_WRITEMASK));
                assertEquals(GL_NO_ERROR, glGetError());
            } finally {
                glfwMakeContextCurrent(owner);
                GL.setCapabilities(ownerCapabilities);
                try {
                    renderer.dispose();
                } finally {
                    glfwDestroyWindow(other);
                }
            }
        });
    }

    @Test
    void rejectedContextChangesDoNotChangeTheNextFrameDefaults() {
        withContext(() -> {
            long owner = glfwGetCurrentContext();
            var ownerCapabilities = GL.getCapabilities();
            long other = glfwCreateWindow(64, 64, "Other 3D context", 0, 0);
            assertNotEquals(0, other);
            Renderer3DImpl renderer = new Renderer3DImpl();
            try {
                glDisable(GL_DEPTH_TEST);
                glDisable(GL_CULL_FACE);
                renderer.setDepthTest(false);
                renderer.setFaceCulling(false);
                renderer.begin();
                assertFalse(glIsEnabled(GL_DEPTH_TEST));
                assertFalse(glIsEnabled(GL_CULL_FACE));
                renderer.setDepthTest(true);
                renderer.setFaceCulling(true);

                glfwMakeContextCurrent(other);
                GL.createCapabilities();
                glEnable(GL_DEPTH_TEST);
                glEnable(GL_CULL_FACE);
                assertThrows(IllegalStateException.class, () -> renderer.setDepthTest(false));
                assertThrows(IllegalStateException.class, () -> renderer.setFaceCulling(false));
                assertTrue(glIsEnabled(GL_DEPTH_TEST));
                assertTrue(glIsEnabled(GL_CULL_FACE));
                assertEquals(GL_NO_ERROR, glGetError());

                glfwMakeContextCurrent(owner);
                GL.setCapabilities(ownerCapabilities);
                assertTrue(glIsEnabled(GL_DEPTH_TEST));
                assertTrue(glIsEnabled(GL_CULL_FACE));
                renderer.end();
                assertFalse(glIsEnabled(GL_DEPTH_TEST));
                assertFalse(glIsEnabled(GL_CULL_FACE));

                renderer.begin();
                assertAll(
                        () -> assertTrue(glIsEnabled(GL_DEPTH_TEST), "next-frame depth testing"),
                        () -> assertTrue(glIsEnabled(GL_CULL_FACE), "next-frame face culling"));
                renderer.end();
                assertEquals(GL_NO_ERROR, glGetError());
            } finally {
                glfwMakeContextCurrent(owner);
                GL.setCapabilities(ownerCapabilities);
                try {
                    renderer.dispose();
                } finally {
                    glfwDestroyWindow(other);
                }
            }
        });
    }

    @Test
    void restoresFrameBindingsAfterAFailedUploadAndAllowsRetry() {
        withContext(NativeRenderer3DTest::verifyUploadRecovery);
    }

    @Test
    void rejectsFailedBufferStorageBeforePublishingTheMesh() {
        withContext(NativeRenderer3DTest::verifyBufferStorage);
    }

    private static void verifyBufferStorage() {
        Renderer3DImpl renderer = new Renderer3DImpl();
        try {
            Mesh source = triangle();
            int[] staged = new int[2];
            var mesh = new Mesh(source.getPositions(), source.getNormals(), source.getTexCoords(),
                    source.getIndices()) {
                private boolean rejectUpload = true;

                @Override
                public int[] getIndices() {
                    if (rejectUpload) {
                        staged[0] = glGetInteger(GL_VERTEX_ARRAY_BINDING);
                        staged[1] = glGetInteger(GL_ELEMENT_ARRAY_BUFFER_BINDING);
                        glBindBuffer(GL_ELEMENT_ARRAY_BUFFER, 0);
                    }
                    return super.getIndices();
                }

                @Override
                public int getIndexCount() {
                    // Keep the reproducer from reading indices when an older renderer still draws.
                    return rejectUpload ? 0 : super.getIndexCount();
                }

                void allowUpload() {
                    rejectUpload = false;
                }
            };
            Material material = new Material(1, 0, 0);
            Matrix4f transform = new Matrix4f();
            renderer.begin();

            assertThrows(IllegalStateException.class, () -> renderer.renderMesh(mesh, material, transform));
            assertEquals(GL_INVALID_OPERATION, glGetError());
            assertNotEquals(0, staged[0]);
            assertNotEquals(0, staged[1]);
            assertFalse(glIsVertexArray(staged[0]));
            assertFalse(glIsBuffer(staged[1]));
            assertFalse(mesh.isUploaded());

            mesh.allowUpload();
            glEnable(-1);
            renderer.renderMesh(mesh, material, transform);
            assertEquals(GL_INVALID_ENUM, glGetError());
            assertTrue(mesh.isUploaded());

            Mesh empty = new Mesh(new float[0], new float[0], new float[0], new int[0]);
            renderer.renderMesh(empty, material, transform);
            assertTrue(empty.isUploaded());
            assertEquals(GL_NO_ERROR, glGetError());
        } finally {
            renderer.dispose();
        }
    }

    private static void verifyUploadRecovery() {
        Renderer3DImpl renderer = new Renderer3DImpl();
        int callerVao = glGenVertexArrays();
        int callerArray = glGenBuffers();
        int callerElements = glGenBuffers();
        try {
            glBindVertexArray(callerVao);
            glBindBuffer(GL_ARRAY_BUFFER, callerArray);
            glBindBuffer(GL_ELEMENT_ARRAY_BUFFER, callerElements);
            Mesh source = triangle();
            int[] staged = new int[2];
            var failure = new IllegalStateException("normal extraction failed");
            Mesh mesh = new Mesh(source.getPositions(), source.getNormals(), source.getTexCoords(),
                    source.getIndices()) {
                @Override
                public float[] getNormals() {
                    if (staged[0] == 0) {
                        staged[0] = glGetInteger(GL_VERTEX_ARRAY_BINDING);
                        staged[1] = glGetInteger(GL_ARRAY_BUFFER_BINDING);
                        throw failure;
                    }
                    return super.getNormals();
                }
            };
            Material material = new Material(1, 0, 0);
            Matrix4f transform = new Matrix4f();
            renderer.begin();

            assertSame(failure, assertThrows(IllegalStateException.class,
                    () -> renderer.renderMesh(mesh, material, transform)));

            assertNotEquals(0, staged[0]);
            assertNotEquals(0, staged[1]);
            assertFalse(glIsVertexArray(staged[0]));
            assertFalse(glIsBuffer(staged[1]));
            assertFalse(mesh.isUploaded());
            assertEquals(callerVao, glGetInteger(GL_VERTEX_ARRAY_BINDING));
            assertEquals(callerArray, glGetInteger(GL_ARRAY_BUFFER_BINDING));
            assertEquals(callerElements, glGetInteger(GL_ELEMENT_ARRAY_BUFFER_BINDING));

            renderer.renderMesh(mesh, material, transform);

            assertTrue(mesh.isUploaded());
            assertTrue(glIsVertexArray(mesh.getVaoId()));
            assertEquals(mesh.getVaoId(), glGetInteger(GL_VERTEX_ARRAY_BINDING));
            assertEquals(callerArray, glGetInteger(GL_ARRAY_BUFFER_BINDING));
            assertEquals(GL_NO_ERROR, glGetError());
        } finally {
            renderer.dispose();
            glDeleteVertexArrays(callerVao);
            glDeleteBuffers(callerArray);
            glDeleteBuffers(callerElements);
        }
    }

    private static void withContext(Runnable operation) {
        assertTrue(glfwInit());
        long window = 0;
        try {
            glfwDefaultWindowHints();
            glfwWindowHint(GLFW_VISIBLE, GLFW_FALSE);
            glfwWindowHint(GLFW_CONTEXT_VERSION_MAJOR, 3);
            glfwWindowHint(GLFW_CONTEXT_VERSION_MINOR, 3);
            glfwWindowHint(GLFW_DEPTH_BITS, 24);
            window = glfwCreateWindow(64, 64, "3D renderer test", 0, 0);
            assertNotEquals(0, window);
            glfwMakeContextCurrent(window);
            GL.createCapabilities();
            operation.run();
        } finally {
            if (window != 0) {
                glfwMakeContextCurrent(0);
                GL.setCapabilities(null);
                glfwDestroyWindow(window);
            }
            glfwTerminate();
        }
    }

    private static Mesh triangle() {
        return new Mesh(
                new float[]{-0.8f, -0.8f, 0, 0.8f, -0.8f, 0, 0, 0.8f, 0},
                new float[]{0, 0, 1, 0, 0, 1, 0, 0, 1},
                new float[]{0, 0, 1, 0, 0.5f, 1}, new int[]{0, 1, 2});
    }

    private static void verifyRenderer() {
        Mesh mesh = triangle();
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
            glDepthMask(true);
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
            assertTrue(glGetBoolean(GL_DEPTH_WRITEMASK));
            assertFalse(glIsEnabled(GL_CULL_FACE));
            glActiveTexture(GL_TEXTURE0);
            assertEquals(priorTexture, glGetInteger(GL_TEXTURE_BINDING_2D));

            second.begin();
            second.renderMesh(mesh, material, new Matrix4f());
            int secondVao = mesh.getVaoId();
            second.end();
            assertNotEquals(firstVao, secondVao);
            second.dispose();
            assertFalse(glIsVertexArray(secondVao));
            assertTrue(glIsVertexArray(firstVao));
            assertTrue(glIsBuffer(firstBuffer));
            assertTrue(mesh.isUploaded());
            assertEquals(firstVao, mesh.getVaoId());
            assertEquals(firstBuffer, mesh.getVboPositionId());
            first.dispose();
            assertFalse(glIsVertexArray(firstVao));
            assertFalse(glIsBuffer(firstBuffer));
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
