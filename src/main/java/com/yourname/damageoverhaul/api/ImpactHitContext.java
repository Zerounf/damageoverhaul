package com.yourname.damageoverhaul.api;

import java.util.ArrayDeque;
import java.util.Deque;

/**
 * Public bridge for combat mods that want to scale or drive this mod's toughness/impact hit.
 *
 * <p>Usage mirrors {@code DamageHandler.beginDistributionOverride}: set the context on the attacking thread right
 * before calling {@code target.hurt(...)} and always clear it in a finally block.
 *
 * <p>Two modes:
 * <ul>
 *   <li><b>scaling</b> (default): DO computes toughness and applies the configured impact effect itself, multiplied
 *       by the pushed values;</li>
 *   <li><b>claimed</b> ({@link #push(double, double, boolean)} with {@code claim=true} or {@link #claimImpact()}):
 *       DO still consumes toughness but does <em>not</em> apply the effect. It stores the broken result in the
 *       context ({@link #consumeBrokenHit()}); the caller decides the final effect (e.g. a light or heavy attack
 *       section) and calls {@code ImpactEffectHandler.applyImpact(...)} itself. This lets a combat overhaul own the
 *       impact decision while the base values still come from DO's weapon configuration.</li>
 * </ul>
 *
 * <p>Nested calls are supported (a stack per thread); {@link #pop()} restores the previous frame.
 */
public final class ImpactHitContext {

    /** Result of a claimed toughness break: DO only computed it, the caller applies the effect. */
    public record BrokenHit(String baseEffectId, float guardBreak) {
    }

    private static final class Frame {
        final double guardBreakMultiplier;
        final double impactMultiplier;
        boolean claimed;
        BrokenHit broken;

        Frame(double guardBreakMultiplier, double impactMultiplier) {
            this.guardBreakMultiplier = guardBreakMultiplier;
            this.impactMultiplier = impactMultiplier;
        }
    }

    private static final ThreadLocal<Deque<Frame>> STACK = ThreadLocal.withInitial(ArrayDeque::new);

    private ImpactHitContext() {
    }

    /** Pushes one hit's multipliers (scaling mode); both default to 1.0 and are clamped to [0, 10]. */
    public static void push(double guardBreakMultiplier, double impactMultiplier) {
        push(guardBreakMultiplier, impactMultiplier, false);
    }

    /**
     * Pushes one hit's multipliers.
     *
     * @param claim true when the caller wants to drive the impact effect itself; DO only consumes toughness and
     *              reports the break through {@link #consumeBrokenHit()}
     */
    public static void push(double guardBreakMultiplier, double impactMultiplier, boolean claim) {
        Frame frame = new Frame(clamp(guardBreakMultiplier), clamp(impactMultiplier));
        frame.claimed = claim;
        STACK.get().push(frame);
    }

    /** Restores the previous context (or the neutral 1.0 one). */
    public static void pop() {
        Deque<Frame> stack = STACK.get();
        if (!stack.isEmpty()) {
            stack.pop();
        }
        if (stack.isEmpty()) {
            STACK.remove();
        }
    }

    public static double guardBreakMultiplier() {
        Frame current = STACK.get().peek();
        return current == null ? 1.0 : current.guardBreakMultiplier;
    }

    public static double impactMultiplier() {
        Frame current = STACK.get().peek();
        return current == null ? 1.0 : current.impactMultiplier;
    }

    /** Marks the current hit as driven by the caller (DO will not apply the impact effect). */
    public static void claimImpact() {
        Frame current = STACK.get().peek();
        if (current != null) {
            current.claimed = true;
        }
    }

    public static boolean claimed() {
        Frame current = STACK.get().peek();
        return current != null && current.claimed;
    }

    /** Called by DO's impact handler when a claimed hit broke toughness. */
    public static void setBrokenHit(BrokenHit hit) {
        Frame current = STACK.get().peek();
        if (current != null) {
            current.broken = hit;
        }
    }

    /**
     * Reads and clears the broken-toughness result of the current hit, or null when the toughness was not broken
     * (or this was not a claimed hit).
     */
    public static BrokenHit consumeBrokenHit() {
        Frame current = STACK.get().peek();
        if (current == null) {
            return null;
        }
        BrokenHit broken = current.broken;
        current.broken = null;
        return broken;
    }

    public static void clear() {
        STACK.remove();
    }

    private static double clamp(double value) {
        if (Double.isNaN(value)) {
            return 1.0;
        }
        return Math.max(0.0, Math.min(10.0, value));
    }
}
