package com.yourname.motionforge.model;

/**
 * Boundary between Minecraft/mod-specific render models and MotionForge's neutral rig format.
 * Implementations must run on the client thread and must not be called by dedicated-server code.
 *
 * This interface deliberately does not promise that every third-party renderer can be introspected:
 * unsupported models will need a dedicated adapter or a manually authored rig mapping.
 */
public interface ModelCaptureAdapter<T> {
    /** Stable ID for the supported model family, e.g. "minecraft:player_biped". */
    String rigId();

    /** Capture the model's current part transforms into a neutral pose snapshot. */
    PoseFrame capturePose(T model, int tick);
}
