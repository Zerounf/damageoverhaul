package com.yourname.damageoverhaul.client;

/**
 * 客户端精力缓存（由 StaminaSyncPacket 推送）。
 * 仅用于 HUD 显示，实际格挡结算完全在服务端进行。
 */
public class StaminaClientState {

    private static float current = 0f;
    private static float max = 0f;
    private static boolean visible = false;

    public static void apply(float cur, float maxValue, boolean show) {
        current = cur;
        max = maxValue;
        visible = show;
    }

    public static void clear() {
        current = 0f;
        max = 0f;
        visible = false;
    }

    public static float getCurrent() { return current; }
    public static float getMax() { return max; }
    public static boolean isVisible() { return visible && max > 0f; }

    /** 当前比例（0..1） */
    public static float getFraction() {
        if (max <= 0f) return 0f;
        return Math.max(0f, Math.min(1f, current / max));
    }
}
