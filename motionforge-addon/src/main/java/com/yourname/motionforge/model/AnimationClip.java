package com.yourname.motionforge.model;

import java.util.ArrayList;
import java.util.List;

/**
 * A recorded/editable animation represented against MotionForge's normalized rig.
 * This is data only; renderer-specific capture and playback are implemented by adapters later.
 */
public final class AnimationClip {
    public String id = "new_action";
    public String rigId = "minecraft:player_biped";
    public int durationTicks = 12;
    public boolean loop;
    public List<PoseFrame> frames = new ArrayList<>();

    public boolean isValid() {
        if (id == null || !id.matches("[a-z0-9_.:/-]+")) return false;
        if (rigId == null || !rigId.matches("[a-zA-Z0-9_.:/-]+")) return false;
        if (durationTicks < 1 || durationTicks > 20 * 60 || frames == null) return false;
        for (PoseFrame frame : frames) {
            if (frame == null || !frame.isValid(durationTicks)) return false;
        }
        return true;
    }
}
