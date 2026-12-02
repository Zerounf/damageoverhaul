package com.yourname.motionforge.model;

import java.util.ArrayList;
import java.util.List;

/** A named node in MotionForge's normalized model hierarchy. */
public final class RigBone {
    public String id;
    /** Parent bone ID; null for a root bone. */
    public String parentId;
    public BoneTransform restPose = new BoneTransform();
    public List<String> children = new ArrayList<>();

    public RigBone() {}

    public RigBone(String id, String parentId) {
        this.id = id;
        this.parentId = parentId;
    }

    public boolean isValid() {
        return id != null && id.matches("[a-zA-Z0-9_.:/-]+")
                && (parentId == null || parentId.matches("[a-zA-Z0-9_.:/-]+"))
                && restPose != null && restPose.isValid() && children != null;
    }
}
