package com.xenoamess.cyan_potion.base;

/** The three coordinate spaces of a window, sampled on its game thread. */
public record WindowViewport(int logicalWidth, int logicalHeight, int clientWidth, int clientHeight,
                             int framebufferWidth, int framebufferHeight) {
    /** Converts an unclamped GLFW client x coordinate into the game's logical coordinates. */
    public float logicalX(double clientX) {
        return toLogical(clientX, clientWidth, logicalWidth);
    }

    /** Converts an unclamped GLFW client y coordinate into the game's logical coordinates. */
    public float logicalY(double clientY) {
        return toLogical(clientY, clientHeight, logicalHeight);
    }

    static float toLogical(double coordinate, int clientSize, int logicalSize) {
        return (float) (coordinate / Math.max(1, clientSize) * logicalSize);
    }

    /**
     * Converts a top-left logical rectangle into a bottom-left OpenGL scissor within the framebuffer.
     * A pixel is included when its center lies inside the half-open rectangle.
     */
    public Scissor scissor(double x, double y, double width, double height) {
        if (logicalWidth <= 0 || logicalHeight <= 0 || framebufferWidth <= 0 || framebufferHeight <= 0
                || !(width > 0 && height > 0)) {
            return new Scissor(0, 0, 0, 0);
        }
        double scaleX = (double) framebufferWidth / logicalWidth;
        double scaleY = (double) framebufferHeight / logicalHeight;
        int left = pixelEdge(x * scaleX, framebufferWidth);
        int right = pixelEdge((x + width) * scaleX, framebufferWidth);
        int top = pixelEdge(y * scaleY, framebufferHeight);
        int bottom = pixelEdge((y + height) * scaleY, framebufferHeight);
        return new Scissor(left, framebufferHeight - bottom, Math.max(0, right - left), Math.max(0, bottom - top));
    }

    private static int pixelEdge(double edge, int limit) {
        return Math.max(0, Math.min(limit, (int) Math.ceil(edge - 0.5)));
    }

    /** A rectangle in physical framebuffer pixels with an OpenGL bottom-left origin. */
    public record Scissor(int x, int y, int width, int height) {
        public Scissor intersect(Scissor other) {
            int left = Math.max(x, other.x);
            int bottom = Math.max(y, other.y);
            long right = Math.min((long) x + width, (long) other.x + other.width);
            long top = Math.min((long) y + height, (long) other.y + other.height);
            return new Scissor(left, bottom, (int) Math.max(0, right - left), (int) Math.max(0, top - bottom));
        }
    }
}
