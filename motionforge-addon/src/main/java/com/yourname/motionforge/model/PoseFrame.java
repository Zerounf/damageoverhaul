package com.yourname.motionforge.model;

import java.util.LinkedHashMap;
import java.util.Map;

/** A sampled pose at a tick offset within an animation clip. */
public final class PoseFrame {
    public int tick;
    public Map<String, BoneTransform> bones = new LinkedHashMap<>();

    public boolean isValid(int durationTicks) {
        if (tick < 0 || tick > durationTicks || bones == null) return false;
        for (Map.Entry<String, BoneTransform> entry : bones.entrySet()) {
            if (entry.getKey() == null || entry.getValue() == null || !entry.getValue().isValid()) return false;
        }
        return true;
    }
}
