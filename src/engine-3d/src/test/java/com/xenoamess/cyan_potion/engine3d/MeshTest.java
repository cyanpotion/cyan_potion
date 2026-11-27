/*
 * MIT License
 *
 * Copyright (c) 2020 XenoAmess
 *
 * Permission is hereby granted, free of charge, to any person obtaining a copy
 * of this software and associated documentation files (the "Software"), to deal
 * in the Software without restriction, including without limitation the rights
 * to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
 * copies of the Software, and to permit persons to whom the Software is
 * furnished to do so, subject to the following conditions:
 *
 * The above copyright notice and this permission notice shall be included in all
 * copies or substantial portions of the Software.
 *
 * THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
 * IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
 * FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
 * AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
 * LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
 * OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
 * SOFTWARE.
 */

package com.xenoamess.cyan_potion.engine3d;

import com.xenoamess.cyan_potion.engine3d.Renderer3DImpl.MeshBuffers;
import org.joml.Vector2f;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MeshTest {
    private static final float[] POSITIONS = {0, 0, 0, 1, 0, 0, 0, 1, 0};
    private static final float[] NORMALS = {0, 0, 1, 0, 0, 1, 0, 0, 1};
    private static final float[] TEX_COORDS = {0, 0, 1, 0, 0, 1};
    private static final int[] INDICES = {0, 1, 2};

    @Test
    void rejectsIncompleteAttributesAndTriangles() {
        assertThrows(IllegalArgumentException.class,
                () -> new Mesh(new float[8], NORMALS, TEX_COORDS, INDICES));
        assertThrows(IllegalArgumentException.class,
                () -> new Mesh(POSITIONS, new float[6], TEX_COORDS, INDICES));
        assertThrows(IllegalArgumentException.class,
                () -> new Mesh(POSITIONS, NORMALS, new float[8], INDICES));
        assertThrows(IllegalArgumentException.class,
                () -> new Mesh(POSITIONS, NORMALS, TEX_COORDS, new int[]{0, 1}));
    }

    @Test
    void rejectsIndicesOutsideVertexRange() {
        assertThrows(IllegalArgumentException.class,
                () -> new Mesh(POSITIONS, NORMALS, TEX_COORDS, new int[]{0, 1, -1}));
        assertThrows(IllegalArgumentException.class,
                () -> new Mesh(POSITIONS, NORMALS, TEX_COORDS, new int[]{0, 1, 3}));
    }

    @Test
    void supportsEmptyMeshes() {
        Mesh mesh = new Mesh(new float[0], new float[0], new float[0], new int[0]);

        assertEquals(0, mesh.getVertexCount());
        assertEquals(0, mesh.getIndexCount());
    }

    @Test
    void reportsTheSurvivingUploadWhenTheRecentRendererCloses() {
        Mesh mesh = new Mesh(POSITIONS, NORMALS, TEX_COORDS, INDICES);
        Renderer3DImpl first = new Renderer3DImpl();
        Renderer3DImpl second = new Renderer3DImpl();
        mesh.recordUpload(first, new MeshBuffers(1, 2, 3, 4, 5));
        mesh.recordUpload(second, new MeshBuffers(6, 7, 8, 9, 10));
        assertBufferIds(mesh, 6, 7, 8, 9, 10);

        mesh.clearUpload(second);

        assertTrue(mesh.isUploaded());
        assertBufferIds(mesh, 1, 2, 3, 4, 5);
        mesh.clearUpload(first);
        assertFalse(mesh.isUploaded());
        assertBufferIds(mesh, -1, -1, -1, -1, -1);
    }

    @Test
    void tracksTheMostRecentLiveDrawAcrossThreeRenderers() {
        Mesh mesh = new Mesh(POSITIONS, NORMALS, TEX_COORDS, INDICES);
        Renderer3DImpl first = new Renderer3DImpl();
        Renderer3DImpl second = new Renderer3DImpl();
        Renderer3DImpl third = new Renderer3DImpl();
        MeshBuffers firstBuffers = new MeshBuffers(1, 2, 3, 4, 5);
        mesh.recordUpload(first, firstBuffers);
        mesh.recordUpload(second, new MeshBuffers(6, 7, 8, 9, 10));
        mesh.recordUpload(third, new MeshBuffers(11, 12, 13, 14, 15));

        mesh.clearUpload(second);
        assertBufferIds(mesh, 11, 12, 13, 14, 15);

        mesh.recordUpload(first, firstBuffers);
        assertBufferIds(mesh, 1, 2, 3, 4, 5);
        mesh.clearUpload(first);
        assertBufferIds(mesh, 11, 12, 13, 14, 15);

        mesh.clearUpload(third);
        assertFalse(mesh.isUploaded());
        assertBufferIds(mesh, -1, -1, -1, -1, -1);
    }

    private static void assertBufferIds(Mesh mesh, int vao, int position, int normal, int uv, int indices) {
        assertArrayEquals(new int[]{vao, position, normal, uv, indices}, new int[]{mesh.getVaoId(),
                mesh.getVboPositionId(), mesh.getVboNormalId(), mesh.getVboTexCoordId(), mesh.getEboId()});
    }

    @Test
    void protectsGeometryFromChangesToInputAndReturnedArrays() {
        float[] positions = POSITIONS.clone();
        float[] normals = NORMALS.clone();
        float[] texCoords = TEX_COORDS.clone();
        int[] indices = INDICES.clone();
        Mesh mesh = new Mesh(positions, normals, texCoords, indices);

        positions[0] = 10;
        normals[0] = 10;
        texCoords[0] = 10;
        indices[0] = 10;

        assertArrayEquals(POSITIONS, mesh.getPositions());
        assertArrayEquals(NORMALS, mesh.getNormals());
        assertArrayEquals(TEX_COORDS, mesh.getTexCoords());
        assertArrayEquals(INDICES, mesh.getIndices());

        mesh.getPositions()[0] = 20;
        mesh.getNormals()[0] = 20;
        mesh.getTexCoords()[0] = 20;
        mesh.getIndices()[0] = 20;

        assertArrayEquals(POSITIONS, mesh.getPositions());
        assertArrayEquals(NORMALS, mesh.getNormals());
        assertArrayEquals(TEX_COORDS, mesh.getTexCoords());
        assertArrayEquals(INDICES, mesh.getIndices());
    }

    @Test
    void cubeUsesDistinctFaceVerticesWithOutwardNormalsAndFullUvs() {
        Mesh cube = Mesh.createCube(2);
        assertEquals(24, cube.getVertexCount());
        assertEquals(36, cube.getIndexCount());

        float[] positions = cube.getPositions();
        float[] normals = cube.getNormals();
        float[] texCoords = cube.getTexCoords();
        int[] indices = cube.getIndices();
        Set<Vector2f> uvCorners = Set.of(new Vector2f(0, 0), new Vector2f(1, 0),
                new Vector2f(1, 1), new Vector2f(0, 1));
        Set<Integer> allFaceVertices = new HashSet<>();
        Set<Vector3f> faceNormals = new HashSet<>();

        for (int faceStart = 0; faceStart < indices.length; faceStart += 6) {
            Set<Integer> faceVertices = new HashSet<>();
            Set<Vector2f> faceUvs = new HashSet<>();
            faceNormals.add(vectorAt(normals, indices[faceStart]));

            for (int triangleStart = faceStart; triangleStart < faceStart + 6; triangleStart += 3) {
                Vector3f first = vectorAt(positions, indices[triangleStart]);
                Vector3f second = vectorAt(positions, indices[triangleStart + 1]);
                Vector3f third = vectorAt(positions, indices[triangleStart + 2]);
                Vector3f normal = second.sub(first).cross(third.sub(first)).normalize();
                assertEquals(1.0f, normal.dot(first), 0.00001f);

                Vector2f firstUv = uvAt(texCoords, indices[triangleStart]);
                Vector2f secondUv = uvAt(texCoords, indices[triangleStart + 1]).sub(firstUv);
                Vector2f thirdUv = uvAt(texCoords, indices[triangleStart + 2]).sub(firstUv);
                assertEquals(1.0f, Math.abs(secondUv.x * thirdUv.y - secondUv.y * thirdUv.x), 0.00001f);

                for (int offset = triangleStart; offset < triangleStart + 3; offset++) {
                    int vertex = indices[offset];
                    Vector3f vertexNormal = vectorAt(normals, vertex);
                    assertEquals(1.0f, vertexNormal.length(), 0.00001f);
                    assertEquals(1.0f, normal.dot(vertexNormal), 0.00001f);
                    faceVertices.add(vertex);
                    faceUvs.add(uvAt(texCoords, vertex));
                }
            }

            assertEquals(4, faceVertices.size());
            assertEquals(uvCorners, faceUvs);
            allFaceVertices.addAll(faceVertices);
        }

        assertEquals(6, faceNormals.size());
        assertEquals(24, allFaceVertices.size());
    }

    private static Vector3f vectorAt(float[] values, int vertex) {
        int offset = vertex * 3;
        return new Vector3f(values[offset], values[offset + 1], values[offset + 2]);
    }

    private static Vector2f uvAt(float[] values, int vertex) {
        int offset = vertex * 2;
        return new Vector2f(values[offset], values[offset + 1]);
    }
}
