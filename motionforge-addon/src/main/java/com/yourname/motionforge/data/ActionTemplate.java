package com.yourname.motionforge.data;

import java.util.ArrayList;
import java.util.List;

/**
 * JSON-facing action definition. Intentionally independent from Minecraft classes so
 * the editor, config loader, and combat runtime can share one stable data contract.
 */
public final class ActionTemplate {
    public String id = "light_slash";
    public String category = "LIGHT_ATTACK";
    public int durationTicks = 12;
    public float damageMultiplier = 1.0f;
    public float poise = 0.0f;
    public boolean interruptible = true;
    public List<HitboxKeyframe> hitboxKeyframes = new ArrayList<>();

    public boolean isValid() {
        if (id == null || !id.matches("[a-z0-9_.-]+")) return false;
        if (category == null || category.isBlank()) return false;
        if (durationTicks < 1 || durationTicks > 20 * 60) return false;
        if (!Float.isFinite(damageMultiplier) || damageMultiplier < 0.0f || damageMultiplier > 100.0f) return false;
        if (!Float.isFinite(poise) || poise < 0.0f || poise > 10000.0f) return false;
        if (hitboxKeyframes == null) return false;
        for (HitboxKeyframe frame : hitboxKeyframes) {
            if (frame == null || !frame.isValid(durationTicks)) return false;
        }
        return true;
    }

    public static final class HitboxKeyframe {
        public int tick;
        public boolean active = true;
        public float x;
        public float y;
        public float z;
        public float sizeX = 0.5f;
        public float sizeY = 0.5f;
        public float sizeZ = 0.5f;
        public float yaw;
        public float pitch;

        public boolean isValid(int durationTicks) {
            return tick >= 0 && tick <= durationTicks
                    && finite(x) && finite(y) && finite(z)
                    && finite(sizeX) && finite(sizeY) && finite(sizeZ)
                    && sizeX > 0 && sizeY > 0 && sizeZ > 0
                    && finite(yaw) && finite(pitch);
        }

        private static boolean finite(float value) {
            return Float.isFinite(value) && Math.abs(value) <= 1024.0f;
        }
    }
}
