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

import java.util.Objects;

/**
 * Represents a triangle mesh with immutable vertex data.
 *
 * @author XenoAmess
 * @version 0.167.4
 */
public class Mesh {

    private final float[] positions;
    private final float[] normals;
    private final float[] texCoords;
    private final int[] indices;

    // OpenGL buffers (managed by renderer)
    private int vaoId = -1;
    private int vboPositionId = -1;
    private int vboNormalId = -1;
    private int vboTexCoordId = -1;
    private int eboId = -1;
    private Renderer3DImpl lastUploader;

    /**
     * Creates a new mesh.
     *
     * @param positions vertex positions (x, y, z for each vertex)
     * @param normals   vertex normals (nx, ny, nz for each vertex)
     * @param texCoords texture coordinates (u, v for each vertex)
     * @param indices   vertex indices in groups of three
     * @throws IllegalArgumentException if attributes are incomplete or indices do not describe triangles in range
     * @throws NullPointerException if any attribute or index array is null
     */
    public Mesh(float[] positions, float[] normals, float[] texCoords, int[] indices) {
        this.positions = Objects.requireNonNull(positions, "positions").clone();
        this.normals = Objects.requireNonNull(normals, "normals").clone();
        this.texCoords = Objects.requireNonNull(texCoords, "texCoords").clone();
        this.indices = Objects.requireNonNull(indices, "indices").clone();

        if (this.positions.length % 3 != 0) {
            throw new IllegalArgumentException("Each vertex must have three position components");
        }
        if (this.normals.length != this.positions.length) {
            throw new IllegalArgumentException("Each vertex must have three normal components");
        }
        int vertexCount = this.positions.length / 3;
        if (this.texCoords.length != vertexCount * 2) {
            throw new IllegalArgumentException("Each vertex must have two texture coordinates");
        }
        if (this.indices.length % 3 != 0) {
            throw new IllegalArgumentException("Triangle indices must be in groups of three");
        }
        for (int index : this.indices) {
            if (index < 0 || index >= vertexCount) {
                throw new IllegalArgumentException("Vertex index out of range: " + index);
            }
        }
    }

    /**
     * Creates a simple cube mesh.
     *
     * @param size the size of the cube
     * @return a cube mesh
     */
    public static Mesh createCube(float size) {
        float halfSize = size / 2.0f;

        float[] positions = {
            // Front
            -halfSize, -halfSize,  halfSize,
             halfSize, -halfSize,  halfSize,
             halfSize,  halfSize,  halfSize,
            -halfSize,  halfSize,  halfSize,
            // Back
             halfSize, -halfSize, -halfSize,
            -halfSize, -halfSize, -halfSize,
            -halfSize,  halfSize, -halfSize,
             halfSize,  halfSize, -halfSize,
            // Top
            -halfSize,  halfSize,  halfSize,
             halfSize,  halfSize,  halfSize,
             halfSize,  halfSize, -halfSize,
            -halfSize,  halfSize, -halfSize,
            // Bottom
            -halfSize, -halfSize, -halfSize,
             halfSize, -halfSize, -halfSize,
             halfSize, -halfSize,  halfSize,
            -halfSize, -halfSize,  halfSize,
            // Left
            -halfSize, -halfSize, -halfSize,
            -halfSize, -halfSize,  halfSize,
            -halfSize,  halfSize,  halfSize,
            -halfSize,  halfSize, -halfSize,
            // Right
             halfSize, -halfSize,  halfSize,
             halfSize, -halfSize, -halfSize,
             halfSize,  halfSize, -halfSize,
             halfSize,  halfSize,  halfSize,
        };
        float[] faceNormals = {
            0, 0, 1,
            0, 0, -1,
            0, 1, 0,
            0, -1, 0,
            -1, 0, 0,
            1, 0, 0,
        };
        float[] quadTexCoords = {0, 0, 1, 0, 1, 1, 0, 1};
        int[] quadIndices = {0, 1, 2, 2, 3, 0};
        int faceCount = faceNormals.length / 3;
        int verticesPerFace = quadTexCoords.length / 2;
        float[] normals = new float[positions.length];
        float[] texCoords = new float[faceCount * quadTexCoords.length];
        int[] indices = new int[faceCount * quadIndices.length];

        for (int face = 0; face < faceCount; face++) {
            int firstVertex = face * verticesPerFace;
            for (int vertex = 0; vertex < verticesPerFace; vertex++) {
                System.arraycopy(faceNormals, face * 3, normals, (firstVertex + vertex) * 3, 3);
            }
            System.arraycopy(quadTexCoords, 0, texCoords, face * quadTexCoords.length, quadTexCoords.length);
            for (int index = 0; index < quadIndices.length; index++) {
                indices[face * quadIndices.length + index] = firstVertex + quadIndices[index];
            }
        }

        return new Mesh(positions, normals, texCoords, indices);
    }

    public float[] getPositions() {
        return positions.clone();
    }

    public float[] getNormals() {
        return normals.clone();
    }

    public float[] getTexCoords() {
        return texCoords.clone();
    }

    public int[] getIndices() {
        return indices.clone();
    }

    public int getVertexCount() {
        return positions.length / 3;
    }

    public int getIndexCount() {
        return indices.length;
    }

    // OpenGL buffer management (used by renderer)
    
    public int getVaoId() {
        return vaoId;
    }

    public void setVaoId(int vaoId) {
        this.vaoId = vaoId;
    }

    public int getVboPositionId() {
        return vboPositionId;
    }

    public void setVboPositionId(int vboPositionId) {
        this.vboPositionId = vboPositionId;
    }

    public int getVboNormalId() {
        return vboNormalId;
    }

    public void setVboNormalId(int vboNormalId) {
        this.vboNormalId = vboNormalId;
    }

    public int getVboTexCoordId() {
        return vboTexCoordId;
    }

    public void setVboTexCoordId(int vboTexCoordId) {
        this.vboTexCoordId = vboTexCoordId;
    }

    public int getEboId() {
        return eboId;
    }

    public void setEboId(int eboId) {
        this.eboId = eboId;
    }

    /**
     * Checks if this mesh has been uploaded to the GPU.
     *
     * @return true if the mesh is uploaded
     */
    public boolean isUploaded() {
        return vaoId != -1;
    }

    void recordUpload(Renderer3DImpl renderer, int vao, int position, int normal, int texture, int indices) {
        lastUploader = renderer;
        vaoId = vao;
        vboPositionId = position;
        vboNormalId = normal;
        vboTexCoordId = texture;
        eboId = indices;
    }

    void clearUpload(Renderer3DImpl renderer) {
        if (lastUploader == renderer) {
            recordUpload(null, -1, -1, -1, -1, -1);
        }
    }
}
