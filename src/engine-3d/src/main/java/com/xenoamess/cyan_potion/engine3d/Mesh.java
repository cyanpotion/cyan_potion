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

import java.util.ArrayList;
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

    private static final MeshBuffers NOT_UPLOADED = new MeshBuffers(-1, -1, -1, -1, -1);
    private final ArrayList<Upload> uploads = new ArrayList<>();
    private volatile MeshBuffers reportedBuffers = NOT_UPLOADED;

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
        this(positions, normals, texCoords, indices, true);
    }

    private Mesh(float[] positions, float[] normals, float[] texCoords, int[] indices, boolean copyInputs) {
        this.positions = copyInputs ? Objects.requireNonNull(positions, "positions").clone() : positions;
        this.normals = copyInputs ? Objects.requireNonNull(normals, "normals").clone() : normals;
        this.texCoords = copyInputs ? Objects.requireNonNull(texCoords, "texCoords").clone() : texCoords;
        this.indices = copyInputs ? Objects.requireNonNull(indices, "indices").clone() : indices;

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

        // These arrays are local to the factory and can be owned by the mesh.
        return new Mesh(positions, normals, texCoords, indices, false);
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

    // The renderer reads these arrays during upload. Subclasses supply data through their public getters.
    final float[] positionsForUpload() {
        return getClass() == Mesh.class ? positions : getPositions();
    }

    final float[] normalsForUpload() {
        return getClass() == Mesh.class ? normals : getNormals();
    }

    final float[] texCoordsForUpload() {
        return getClass() == Mesh.class ? texCoords : getTexCoords();
    }

    final int[] indicesForUpload() {
        return getClass() == Mesh.class ? indices : getIndices();
    }

    public int getVertexCount() {
        return positions.length / 3;
    }

    public int getIndexCount() {
        return indices.length;
    }

    // OpenGL buffer management (used by renderer)
    
    public int getVaoId() {
        return reportedBuffers.vao();
    }

    public synchronized void setVaoId(int vaoId) {
        MeshBuffers current = reportedBuffers;
        reportedBuffers = new MeshBuffers(vaoId, current.position(), current.normal(), current.uv(), current.indices());
    }

    public int getVboPositionId() {
        return reportedBuffers.position();
    }

    public synchronized void setVboPositionId(int vboPositionId) {
        MeshBuffers current = reportedBuffers;
        reportedBuffers = new MeshBuffers(current.vao(), vboPositionId, current.normal(), current.uv(), current.indices());
    }

    public int getVboNormalId() {
        return reportedBuffers.normal();
    }

    public synchronized void setVboNormalId(int vboNormalId) {
        MeshBuffers current = reportedBuffers;
        reportedBuffers = new MeshBuffers(current.vao(), current.position(), vboNormalId, current.uv(), current.indices());
    }

    public int getVboTexCoordId() {
        return reportedBuffers.uv();
    }

    public synchronized void setVboTexCoordId(int vboTexCoordId) {
        MeshBuffers current = reportedBuffers;
        reportedBuffers = new MeshBuffers(current.vao(), current.position(), current.normal(), vboTexCoordId,
                current.indices());
    }

    public int getEboId() {
        return reportedBuffers.indices();
    }

    public synchronized void setEboId(int eboId) {
        MeshBuffers current = reportedBuffers;
        reportedBuffers = new MeshBuffers(current.vao(), current.position(), current.normal(), current.uv(), eboId);
    }

    /**
     * Checks if this mesh has been uploaded to the GPU. Buffer ID getters report the latest draw
     * from a renderer that still owns an allocation for the mesh.
     *
     * @return true if the mesh is uploaded
     */
    public boolean isUploaded() {
        return reportedBuffers.vao() != -1;
    }

    synchronized void recordUpload(Renderer3DImpl renderer, MeshBuffers buffers) {
        Upload latest = latestUpload();
        if (latest == null || latest.renderer() != renderer || latest.buffers() != buffers) {
            Upload existing = removeUpload(renderer);
            if (existing == null || existing.buffers() != buffers) {
                existing = new Upload(renderer, buffers);
            }
            uploads.add(existing);
        }
        reportedBuffers = buffers;
    }

    synchronized void clearUpload(Renderer3DImpl renderer) {
        Upload latest = latestUpload();
        if (latest != null && removeUpload(renderer) == latest) {
            Upload remaining = latestUpload();
            reportedBuffers = remaining == null ? NOT_UPLOADED : remaining.buffers();
        }
    }

    private Upload latestUpload() {
        return uploads.isEmpty() ? null : uploads.get(uploads.size() - 1);
    }

    private Upload removeUpload(Renderer3DImpl renderer) {
        for (int index = uploads.size() - 1; index >= 0; index--) {
            if (uploads.get(index).renderer() == renderer) {
                return uploads.remove(index);
            }
        }
        return null;
    }

    private record Upload(Renderer3DImpl renderer, MeshBuffers buffers) {
    }
}
