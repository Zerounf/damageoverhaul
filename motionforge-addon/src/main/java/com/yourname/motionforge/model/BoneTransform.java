package com.yourname.motionforge.model;

/**
 * Engine-independent transform used by MotionForge's internal rig and animation format.
 * Rotations are stored in radians. Positions are model-space units as reported by the adapter.
 */
public final class BoneTransform {
    public float x, y, z;
    public float rotX, rotY, rotZ;
    public float scaleX = 1.0f, scaleY = 1.0f, scaleZ = 1.0f;

    public BoneTransform() {}

    public BoneTransform(float x, float y, float z,
                         float rotX, float rotY, float rotZ,
                         float scaleX, float scaleY, float scaleZ) {
        this.x = x; this.y = y; this.z = z;
        this.rotX = rotX; this.rotY = rotY; this.rotZ = rotZ;
        this.scaleX = scaleX; this.scaleY = scaleY; this.scaleZ = scaleZ;
    }

    public boolean isValid() {
        return finite(x) && finite(y) && finite(z)
                && finite(rotX) && finite(rotY) && finite(rotZ)
                && finite(scaleX) && finite(scaleY) && finite(scaleZ)
                && scaleX > 0 && scaleY > 0 && scaleZ > 0;
    }

    private static boolean finite(float value) {
        return Float.isFinite(value) && Math.abs(value) <= 10000.0f;
    }
}
