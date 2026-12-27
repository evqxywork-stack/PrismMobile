package net.kdt.pojavlaunch;

import com.movtery.zalithlauncher.setting.AllSettings;
import com.movtery.zalithlauncher.setting.AllStaticSettings;
import org.lwjgl.glfw.CallbackBridge;

/** Shared game-only viewport mapping. Other activities retain the existing scale factor. */
public final class GameResolution {
    private static volatile GameViewport activeViewport;
    // Runtime multiplier only. Never write the user's custom size or preset ratio.
    private static volatile int adaptivePercent = 100;
    public static void setAdaptivePercent(int value) { adaptivePercent = Math.max(50, Math.min(100, value)); }
    public static int getAdaptivePercent() { return adaptivePercent; }
    private static float effectiveScale() { return AllStaticSettings.scaleFactor * adaptivePercent / 100f; }

    private GameResolution() {}

    public static boolean isCustom() {
        return AllSettings.getCustomResolutionEnabled().getValue() &&
                GameViewport.validResolution(AllSettings.getCustomResolutionWidth().getValue(),
                        AllSettings.getCustomResolutionHeight().getValue());
    }

    static void updateViewport(int displayWidth, int displayHeight) {
        activeViewport = isCustom() && displayWidth > 0 && displayHeight > 0
                ? GameViewport.custom(displayWidth, displayHeight,
                AllSettings.getCustomResolutionWidth().getValue(),
                AllSettings.getCustomResolutionHeight().getValue(),
                AllSettings.getStretchGameResolution().getValue()).withRenderScale(adaptivePercent)
                : null;
    }

    public static GameViewport viewport() { return activeViewport; }

    /** Called only by the game render view, including before GLFW initialization. */
    static int renderWidth(int defaultWidth) {
        GameViewport v = activeViewport;
        return v == null ? Tools.getDisplayFriendlyRes(defaultWidth, effectiveScale()) : v.renderWidth;
    }
    static int renderHeight(int defaultHeight) {
        GameViewport v = activeViewport;
        return v == null ? Tools.getDisplayFriendlyRes(defaultHeight, effectiveScale()) : v.renderHeight;
    }

    public static float scaleX() {
        GameViewport v = activeViewport;
        return v == null ? effectiveScale() : v.scaleX();
    }
    public static float scaleY() {
        GameViewport v = activeViewport;
        return v == null ? effectiveScale() : v.scaleY();
    }

    public static boolean contains(float x, float y) {
        GameViewport v = activeViewport;
        return v == null || v.contains(x, y);
    }
    public static float toRenderX(float x) {
        GameViewport v = activeViewport;
        return v == null ? x * effectiveScale() : v.toRenderX(x);
    }
    public static float toRenderY(float y) {
        GameViewport v = activeViewport;
        return v == null ? y * effectiveScale() : v.toRenderY(y);
    }
    public static float toDisplayX(float x) {
        GameViewport v = activeViewport;
        return v == null ? x / effectiveScale() : v.toDisplayX(x);
    }
    public static float toDisplayY(float y) {
        GameViewport v = activeViewport;
        return v == null ? y / effectiveScale() : v.toDisplayY(y);
    }
    public static float clampDisplayX(float x) {
        GameViewport v = activeViewport;
        return v == null ? Math.max(0, Math.min(CallbackBridge.physicalWidth, x)) : v.clampX(x);
    }
    public static float clampDisplayY(float y) {
        GameViewport v = activeViewport;
        return v == null ? Math.max(0, Math.min(CallbackBridge.physicalHeight, y)) : v.clampY(y);
    }
    public static int displayLeft() { GameViewport v = activeViewport; return v == null ? 0 : v.left; }
    public static int displayTop() { GameViewport v = activeViewport; return v == null ? 0 : v.top; }
    public static int displayWidth() { GameViewport v = activeViewport; return v == null ? CallbackBridge.physicalWidth : v.width; }
    public static int displayHeight() { GameViewport v = activeViewport; return v == null ? CallbackBridge.physicalHeight : v.height; }
}
