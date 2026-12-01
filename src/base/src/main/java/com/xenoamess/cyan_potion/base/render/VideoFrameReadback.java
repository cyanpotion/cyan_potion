package com.xenoamess.cyan_potion.base.render;

import com.xenoamess.cyan_potion.base.GameWindow;
import org.lwjgl.system.MemoryUtil;

import java.nio.ByteBuffer;

import static org.lwjgl.opengl.GL11.glGetInteger;
import static org.lwjgl.opengl.GL15.GL_STREAM_READ;
import static org.lwjgl.opengl.GL15.glBindBuffer;
import static org.lwjgl.opengl.GL15.glBufferData;
import static org.lwjgl.opengl.GL15.glDeleteBuffers;
import static org.lwjgl.opengl.GL15.glGenBuffers;
import static org.lwjgl.opengl.GL15.glUnmapBuffer;
import static org.lwjgl.opengl.GL21.GL_PIXEL_PACK_BUFFER;
import static org.lwjgl.opengl.GL21.GL_PIXEL_PACK_BUFFER_BINDING;
import static org.lwjgl.opengl.GL30.GL_MAP_READ_BIT;
import static org.lwjgl.opengl.GL30.glMapBufferRange;
import static org.lwjgl.opengl.GL32.GL_ALREADY_SIGNALED;
import static org.lwjgl.opengl.GL32.GL_CONDITION_SATISFIED;
import static org.lwjgl.opengl.GL32.GL_SYNC_GPU_COMMANDS_COMPLETE;
import static org.lwjgl.opengl.GL32.GL_TIMEOUT_EXPIRED;
import static org.lwjgl.opengl.GL32.glClientWaitSync;
import static org.lwjgl.opengl.GL32.glDeleteSync;
import static org.lwjgl.opengl.GL32.glFenceSync;

/** One in-flight packed frame, owned by the game window's OpenGL context. */
final class VideoFrameReadback implements AutoCloseable {
    private int buffer;
    private int capacity;
    private long fence;

    void queue(GameWindow window, int bytes) {
        if (buffer == 0) {
            buffer = glGenBuffers();
            if (buffer == 0) throw new IllegalStateException("OpenGL did not create a video pack buffer");
        }
        if (bytes > capacity) {
            int callerBuffer = glGetInteger(GL_PIXEL_PACK_BUFFER_BINDING);
            glBindBuffer(GL_PIXEL_PACK_BUFFER, buffer);
            try {
                glBufferData(GL_PIXEL_PACK_BUFFER, bytes, GL_STREAM_READ);
                capacity = bytes;
            } finally {
                glBindBuffer(GL_PIXEL_PACK_BUFFER, callerBuffer);
            }
        }
        FramebufferCapture.queuePackedBackBuffer(window, buffer);
        fence = glFenceSync(GL_SYNC_GPU_COMMANDS_COMPLETE, 0);
        if (fence == 0) throw new IllegalStateException("OpenGL did not create a video readback fence");
    }

    boolean copyWhenReady(ByteBuffer destination) {
        int status = glClientWaitSync(fence, 0, 0);
        if (status == GL_TIMEOUT_EXPIRED) return false;
        if (status != GL_ALREADY_SIGNALED && status != GL_CONDITION_SATISFIED) {
            throw new IllegalStateException("OpenGL video readback fence wait failed: " + status);
        }
        int callerBuffer = glGetInteger(GL_PIXEL_PACK_BUFFER_BINDING);
        glBindBuffer(GL_PIXEL_PACK_BUFFER, buffer);
        try {
            ByteBuffer pixels = glMapBufferRange(GL_PIXEL_PACK_BUFFER, 0, destination.remaining(), GL_MAP_READ_BIT);
            if (pixels == null) throw new IllegalStateException("Unable to map video readback pixels");
            try {
                MemoryUtil.memCopy(pixels, destination);
            } finally {
                if (!glUnmapBuffer(GL_PIXEL_PACK_BUFFER)) {
                    throw new IllegalStateException("OpenGL invalidated the mapped video readback pixels");
                }
            }
        } finally {
            glBindBuffer(GL_PIXEL_PACK_BUFFER, callerBuffer);
            glDeleteSync(fence);
            fence = 0;
        }
        return true;
    }

    @Override
    public void close() {
        if (fence != 0) {
            glDeleteSync(fence);
            fence = 0;
        }
        if (buffer != 0) {
            glDeleteBuffers(buffer);
            buffer = 0;
            capacity = 0;
        }
    }
}
