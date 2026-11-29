package com.xenoamess.cyan_potion.live2d;

import com.xenoamess.cyan_potion.base.render.ModelRenderContext;
import org.joml.Matrix4f;
import org.joml.Matrix4fc;
import org.lwjgl.system.MemoryStack;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;

import static com.xenoamess.cyan_potion.base.render.ModelRenderContext.blend;
import static com.xenoamess.cyan_potion.base.render.ModelRenderContext.blendEnabled;
import static com.xenoamess.cyan_potion.base.render.ModelRenderContext.enable;
import static org.lwjgl.opengl.GL33.*;

/** Draws Cubism ArtMeshes with the current viewport and draw framebuffer. */
public final class CubismRenderer implements AutoCloseable {
    private final ModelRenderContext context = new ModelRenderContext();
    private final CubismModel model;
    private final int[] textures;
    private final MeshBuffers[] meshes;
    private final int[] viewport = new int[4];
    private final Matrix4f fit = new Matrix4f();
    private int program;
    private int maskTexture;
    private int maskFramebuffer;
    private int maskWidth;
    private int maskHeight;
    private int transform;
    private int mode;
    private int maskViewport;
    private int opacity;
    private int multiply;
    private int screen;
    private boolean closed;

    public CubismRenderer(Path core, Path modelJson) throws IOException {
        var files = CubismAnimation.read(modelJson).required("FileReferences");
        var directory = modelJson.toAbsolutePath().getParent();
        var atlases = files.required("Textures");
        if (!atlases.isArray() || atlases.isEmpty()) {
            throw new IOException("No Cubism textures in " + modelJson);
        }
        textures = new int[atlases.size()];
        model = CubismModel.load(core, directory.resolve(files.required("Moc").asText()));
        meshes = new MeshBuffers[model.drawableCount()];
        try (var state = context.preserve(2)) {
            program = ModelRenderContext.program(CubismRenderer.class, "cubism.vert", "cubism.frag");
            glUseProgram(program);
            glUniform1i(glGetUniformLocation(program, "atlas"), 0);
            glUniform1i(glGetUniformLocation(program, "maskTexture"), 1);
            transform = glGetUniformLocation(program, "transform");
            mode = glGetUniformLocation(program, "mode");
            maskViewport = glGetUniformLocation(program, "maskViewport");
            opacity = glGetUniformLocation(program, "opacity");
            multiply = glGetUniformLocation(program, "multiplyColor");
            screen = glGetUniformLocation(program, "screenColor");
            for (int i = 0; i < textures.length; i++) {
                Path path = directory.resolve(atlases.get(i).asText());
                textures[i] = ModelRenderContext.image(ByteBuffer.wrap(Files.readAllBytes(path)), false, path.toString());
                glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_LINEAR_MIPMAP_LINEAR);
                glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_LINEAR);
                glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE);
                glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE);
                glGenerateMipmap(GL_TEXTURE_2D);
            }
            for (int i = 0; i < meshes.length; i++) {
                var mesh = model.meshes[i];
                if (mesh.indexCount() != 0) {
                    if (mesh.texture() < 0 || mesh.texture() >= textures.length) {
                        throw new IOException("Invalid drawable texture index in " + modelJson);
                    }
                    meshes[i] = MeshBuffers.upload(mesh);
                }
            }
        } catch (IOException | RuntimeException | Error failure) {
            close();
            throw failure;
        }
    }

    public CubismModel model() {
        return model;
    }

    /** Fits the model canvas into the current viewport, with fraction of 1 covering the available area. */
    public void drawFitted(float fraction) {
        context.requireCurrent();
        if (!(fraction > 0) || !Float.isFinite(fraction)) {
            throw new IllegalArgumentException("Canvas fraction must be positive and finite");
        }
        glGetIntegerv(GL_VIEWPORT, viewport);
        if (viewport[2] == 0 || viewport[3] == 0) {
            return;
        }
        var canvas = model.canvas();
        float scale = fraction * Math.min(viewport[2] / canvas.width(), viewport[3] / canvas.height());
        fit.scaling(2 * scale / viewport[2], 2 * scale / viewport[3], 1)
                .translate(canvas.originX() - canvas.width() / 2, canvas.height() / 2 - canvas.originY(), 0)
                .scale(canvas.pixelsPerUnit(), canvas.pixelsPerUnit(), 1);
        draw(fit);
    }

    /** Draws with a caller-supplied model-to-clip transform. Output uses premultiplied-alpha blending. */
    public void draw(Matrix4fc modelToClip) {
        try (var state = context.preserve(2); var stack = MemoryStack.stackPush()) {
            model.requireOpen();
            if (model.update()) {
                for (int i = 0; i < meshes.length; i++) {
                    if (meshes[i] != null) {
                        glBindBuffer(GL_ARRAY_BUFFER, meshes[i].positions());
                        glBufferSubData(GL_ARRAY_BUFFER, 0, model.meshes[i].positions());
                    }
                }
            }
            glGetIntegerv(GL_VIEWPORT, viewport);
            if (viewport[2] == 0 || viewport[3] == 0) {
                return;
            }
            int framebuffer = glGetInteger(GL_DRAW_FRAMEBUFFER_BINDING);
            boolean scissor = glIsEnabled(GL_SCISSOR_TEST);
            glUseProgram(program);
            glUniformMatrix4fv(transform, false, modelToClip.get(stack.mallocFloat(16)));
            glUniform4f(maskViewport, viewport[0], viewport[1], viewport[2], viewport[3]);
            glDisable(GL_FRAMEBUFFER_SRGB);
            glDisable(GL_DEPTH_TEST);
            glDepthMask(false);
            glCullFace(GL_BACK);
            glFrontFace(GL_CCW);
            blendEnabled(true);
            int[] currentMask = null;
            for (int id : model.drawingOrder) {
                if (meshes[id] == null || (model.visibility[id] & CubismModel.VISIBLE) == 0 || model.opacity[id] <= 0) {
                    continue;
                }
                var mesh = model.meshes[id];
                if (mesh.mask().length == 0) {
                    glUniform1i(mode, 0);
                } else {
                    if (!Arrays.equals(mesh.mask(), currentMask)) {
                        drawMask(mesh.mask(), framebuffer, scissor);
                        currentMask = mesh.mask();
                    }
                    glUniform1i(mode, (mesh.flags() & CubismModel.INVERTED_MASK) == 0 ? 2 : 3);
                }
                switch (mesh.flags() & (CubismModel.ADDITIVE | CubismModel.MULTIPLICATIVE)) {
                    case CubismModel.ADDITIVE -> blend(GL_ONE, GL_ONE, GL_ZERO, GL_ONE);
                    case CubismModel.MULTIPLICATIVE -> blend(GL_DST_COLOR, GL_ONE_MINUS_SRC_ALPHA, GL_ZERO, GL_ONE);
                    default -> blend(GL_ONE, GL_ONE_MINUS_SRC_ALPHA, GL_ONE, GL_ONE_MINUS_SRC_ALPHA);
                }
                glUniform1f(opacity, model.opacity[id]);
                int offset = id * 4;
                glUniform3f(multiply, model.multiply[offset], model.multiply[offset + 1], model.multiply[offset + 2]);
                glUniform3f(screen, model.screen[offset], model.screen[offset + 1], model.screen[offset + 2]);
                drawMesh(id);
            }
        }
    }

    private void drawMask(int[] mask, int framebuffer, boolean scissor) {
        glActiveTexture(GL_TEXTURE1);
        if (maskTexture == 0) {
            maskTexture = glGenTextures();
            maskFramebuffer = glGenFramebuffers();
            glBindTexture(GL_TEXTURE_2D, maskTexture);
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_LINEAR);
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_LINEAR);
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE);
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE);
            glBindFramebuffer(GL_DRAW_FRAMEBUFFER, maskFramebuffer);
            glFramebufferTexture2D(GL_DRAW_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_TEXTURE_2D, maskTexture, 0);
        } else {
            glBindFramebuffer(GL_DRAW_FRAMEBUFFER, maskFramebuffer);
            glBindTexture(GL_TEXTURE_2D, maskTexture);
        }
        if (maskWidth != viewport[2] || maskHeight != viewport[3]) {
            ModelRenderContext.imageStorage(GL_R8, viewport[2], viewport[3], GL_RED, null);
            if (glCheckFramebufferStatus(GL_DRAW_FRAMEBUFFER) != GL_FRAMEBUFFER_COMPLETE) {
                throw new IllegalStateException("Could not allocate Cubism clipping mask framebuffer");
            }
            maskWidth = viewport[2];
            maskHeight = viewport[3];
        }
        glBindTexture(GL_TEXTURE_2D, 0);
        glViewport(0, 0, maskWidth, maskHeight);
        glDisable(GL_SCISSOR_TEST);
        try (var stack = MemoryStack.stackPush()) {
            var color = stack.malloc(4);
            glGetBooleani_v(GL_COLOR_WRITEMASK, 0, color);
            glColorMaski(0, true, true, true, true);
            glClearBufferfv(GL_COLOR, 0, stack.floats(0, 0, 0, 0));
            glUniform1i(mode, 1);
            blend(GL_ONE, GL_ONE_MINUS_SRC_ALPHA, GL_ONE, GL_ONE_MINUS_SRC_ALPHA);
            for (int id : mask) {
                if (meshes[id] != null) {
                    drawMesh(id);
                }
            }
            glColorMaski(0, color.get(0) != 0, color.get(1) != 0, color.get(2) != 0, color.get(3) != 0);
        }
        glBindFramebuffer(GL_DRAW_FRAMEBUFFER, framebuffer);
        glViewport(viewport[0], viewport[1], viewport[2], viewport[3]);
        enable(GL_SCISSOR_TEST, scissor);
        glActiveTexture(GL_TEXTURE1);
        glBindTexture(GL_TEXTURE_2D, maskTexture);
    }

    private void drawMesh(int id) {
        var mesh = model.meshes[id];
        enable(GL_CULL_FACE, (mesh.flags() & CubismModel.DOUBLE_SIDED) == 0);
        glActiveTexture(GL_TEXTURE0);
        glBindTexture(GL_TEXTURE_2D, textures[mesh.texture()]);
        glBindVertexArray(meshes[id].vao());
        glDrawElements(GL_TRIANGLES, mesh.indexCount(), GL_UNSIGNED_SHORT, 0);
    }

    @Override
    public void close() {
        if (closed) {
            return;
        }
        context.requireCurrent();
        closed = true;
        for (var mesh : meshes) {
            if (mesh != null) {
                glDeleteVertexArrays(mesh.vao());
                glDeleteBuffers(new int[]{mesh.positions(), mesh.uvs(), mesh.indices()});
            }
        }
        glDeleteFramebuffers(maskFramebuffer);
        glDeleteTextures(maskTexture);
        glDeleteTextures(textures);
        glDeleteProgram(program);
        model.close();
    }

    private record MeshBuffers(int vao, int positions, int uvs, int indices) {
        static MeshBuffers upload(CubismModel.ArtMesh mesh) {
            int vao = glGenVertexArrays();
            int[] buffers = new int[3];
            glGenBuffers(buffers);
            try {
                glBindVertexArray(vao);
                glBindBuffer(GL_ARRAY_BUFFER, buffers[0]);
                glBufferData(GL_ARRAY_BUFFER, mesh.positions(), GL_DYNAMIC_DRAW);
                glVertexAttribPointer(0, 2, GL_FLOAT, false, 0, 0);
                glEnableVertexAttribArray(0);
                glBindBuffer(GL_ARRAY_BUFFER, buffers[1]);
                glBufferData(GL_ARRAY_BUFFER, mesh.uvs(), GL_STATIC_DRAW);
                glVertexAttribPointer(1, 2, GL_FLOAT, false, 0, 0);
                glEnableVertexAttribArray(1);
                glBindBuffer(GL_ELEMENT_ARRAY_BUFFER, buffers[2]);
                glBufferData(GL_ELEMENT_ARRAY_BUFFER, mesh.indices(), GL_STATIC_DRAW);
                return new MeshBuffers(vao, buffers[0], buffers[1], buffers[2]);
            } catch (RuntimeException | Error failure) {
                glDeleteVertexArrays(vao);
                glDeleteBuffers(buffers);
                throw failure;
            }
        }
    }
}
