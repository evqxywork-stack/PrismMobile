package net.kdt.pojavlaunch;

/** Render-buffer size and centered presentation bounds, independent of Android's UI density. */
public final class GameViewport {
    public static final int MIN_SIDE = 240;
    public static final int MAX_SIDE = 4096;
    public static final long MAX_PIXELS = 4096L * 2160L;

    public final int renderWidth, renderHeight;
    public final int left, top, width, height;

    private GameViewport(int renderWidth, int renderHeight, int left, int top, int width, int height) {
        this.renderWidth = renderWidth;
        this.renderHeight = renderHeight;
        this.left = left;
        this.top = top;
        this.width = width;
        this.height = height;
    }

    /** Reject unreasonable sizes before allocating GPU buffers. Do not silently round valid custom values. */
    public static boolean validResolution(int width, int height) {
        return width >= MIN_SIDE && width <= MAX_SIDE && height >= MIN_SIDE &&
                height <= MAX_SIDE && (long) width * height <= MAX_PIXELS;
    }

    public static GameViewport custom(int displayWidth, int displayHeight, int renderWidth, int renderHeight, boolean stretch) {
        if (!validResolution(renderWidth, renderHeight) || displayWidth <= 0 || displayHeight <= 0)
            throw new IllegalArgumentException("Invalid game viewport");
        int width = displayWidth, height = displayHeight;
        if (!stretch) {
            double scale = Math.min((double)displayWidth / renderWidth, (double)displayHeight / renderHeight);
            width = Math.max(1, Math.min(displayWidth, (int)Math.round(renderWidth * scale)));
            height = Math.max(1, Math.min(displayHeight, (int)Math.round(renderHeight * scale)));
        }
        return new GameViewport(renderWidth, renderHeight, (displayWidth - width) / 2,
                (displayHeight - height) / 2, width, height);
    }

    /** Preserve the exact presentation bounds/aspect or stretch of the original custom viewport. */
    public GameViewport withRenderScale(int percent) {
        if (percent >= 100) return this;
        int shortest = Math.min(renderWidth, renderHeight);
        int minimumPercent = (MIN_SIDE * 100 + shortest - 1) / shortest;
        int safe = Math.max(Math.max(50, minimumPercent), percent);
        if (safe >= 100) return this;
        int rw = Math.max(MIN_SIDE, ((int)((long)renderWidth * safe / 100)) & ~1);
        int rh = Math.max(MIN_SIDE, ((int)((long)renderHeight * safe / 100)) & ~1);
        return new GameViewport(rw, rh, left, top, width, height);
    }

    public float scaleX() { return (float) renderWidth / width; }
    public float scaleY() { return (float) renderHeight / height; }
    public float clampX(float x) { return Math.max(left, Math.min(left + width, x)); }
    public float clampY(float y) { return Math.max(top, Math.min(top + height, y)); }
    public boolean contains(float x, float y) {
        return x >= left && x < left + width && y >= top && y < top + height;
    }
    public float toRenderX(float x) { return (clampX(x) - left) * scaleX(); }
    public float toRenderY(float y) { return (clampY(y) - top) * scaleY(); }
    public float toDisplayX(float x) { return clampX(left + x / scaleX()); }
    public float toDisplayY(float y) { return clampY(top + y / scaleY()); }
}
