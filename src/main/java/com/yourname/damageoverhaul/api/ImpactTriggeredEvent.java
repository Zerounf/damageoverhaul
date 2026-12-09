package com.yourname.damageoverhaul.api;

import net.minecraft.world.entity.LivingEntity;
import net.minecraftforge.eventbus.api.Event;

/**
 * Posted on the Forge event bus when a hit breaks a target's toughness and an impact effect actually triggers.
 *
 * <p>Other combat mods can listen to this to present the impact (camera shake, stagger animation, sounds, HUD):
 * the event carries the final, per-hit scaled numbers.
 */
public class ImpactTriggeredEvent extends Event {

    private final LivingEntity target;
    private final LivingEntity attacker;
    private final String effectId;
    private final float guardBreak;
    private final double distance;
    private final int stunTicks;

    public ImpactTriggeredEvent(LivingEntity target, LivingEntity attacker, String effectId, float guardBreak,
                                double distance, int stunTicks) {
        this.target = target;
        this.attacker = attacker;
        this.effectId = effectId;
        this.guardBreak = guardBreak;
        this.distance = distance;
        this.stunTicks = stunTicks;
    }

    public LivingEntity getTarget() {
        return target;
    }

    public LivingEntity getAttacker() {
        return attacker;
    }

    public String getEffectId() {
        return effectId;
    }

    public float getGuardBreak() {
        return guardBreak;
    }

    /** Final push distance after the per-hit impact multiplier. */
    public double getDistance() {
        return distance;
    }

    public int getStunTicks() {
        return stunTicks;
    }
}
