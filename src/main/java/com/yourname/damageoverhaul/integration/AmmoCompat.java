package com.yourname.damageoverhaul.integration;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import java.lang.reflect.Method;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 枪械模组的弹药识别（软依赖：只按类名反射，不编译依赖 TACZ / 焦土）。
 *
 * <p>目的：把伤害分布绑定在“弹药”上，而不是武器或射弹实体上。</p>
 * <ul>
 *   <li>TACZ：{@code EntityKineticBullet#getAmmoId()} → {@code tacz:762x39} 等</li>
 *   <li>焦土（Scorched Guns）：{@code ProjectileEntity#getProjectile().getItem()}
 *       → 弹药物品 ID，如 {@code scguns:standard_copper_round}</li>
 * </ul>
 *
 * <p>只有识别为枪械子弹时才反射；原版箭、近战、其他射弹不会进入这里，
 * 因此对非枪械内容零影响。</p>
 *
 * <p>另外提供 {@link #firstHit(Entity, LivingEntity, String)}：
 * TACZ 的双伤害源（穿透 + 非穿透）会让同一颗子弹对同一目标触发两次
 * {@code LivingHurtEvent}，冲击/经验等副作用用本方法去重。</p>
 */
public final class AmmoCompat {

    private AmmoCompat() {}

    private static final String TACZ_BULLET = "com.tacz.guns.entity.EntityKineticBullet";
    private static final String SCGUNS_PROJECTILE = "top.ribs.scguns.entity.projectile.ProjectileEntity";

    private static final Map<Class<?>, Method> AMMO_METHODS = new ConcurrentHashMap<>();
    private static final Map<Class<?>, Method> PROJECTILE_METHODS = new ConcurrentHashMap<>();
    private static final Map<Class<?>, Method> ITEM_METHODS = new ConcurrentHashMap<>();
    private static final Map<Class<?>, Method> WEAPON_METHODS = new ConcurrentHashMap<>();

    /** 子弹实体 → 去重通道 → 已结算目标 UUID。WeakHashMap 防止子弹销毁后泄漏。 */
    private static final Map<Entity, Map<String, Set<UUID>>> FIRST_HITS = new WeakHashMap<>();

    /** 是否为 TACZ / 焦土的枪械子弹（沿继承链匹配，兼容附属子弹）。 */
    public static boolean isGunBullet(Entity entity) {
        if (entity == null) return false;
        Class<?> c = entity.getClass();
        return isAssignable(c, TACZ_BULLET) || isAssignable(c, SCGUNS_PROJECTILE);
    }

    /**
     * 取子弹对应的弹药 ID。
     * @return 焦土为弹药物品 ID；TACZ 为 ammoId；无法识别/旧版本无对应方法时返回 null
     */
    public static ResourceLocation getAmmoId(Entity bullet) {
        if (!isGunBullet(bullet)) return null;
        try {
            if (isAssignable(bullet.getClass(), TACZ_BULLET)) {
                Method m = AMMO_METHODS.computeIfAbsent(bullet.getClass(), c -> findMethod(c, "getAmmoId"));
                if (m == null) return null;
                return toResourceLocation(m.invoke(bullet));
            }

            // Scorched Guns：getProjectile() 是枪数据（Gun.Projectile），其中的 item 是弹药
            // （ProjectileEntity#getItem() 只是实际弹药栈，区块重载后可能为空，所以优先用前者）
            Method pm = PROJECTILE_METHODS.computeIfAbsent(bullet.getClass(), c -> findMethod(c, "getProjectile"));
            if (pm != null) {
                Object proj = pm.invoke(bullet);
                if (proj != null) {
                    Method im = ITEM_METHODS.computeIfAbsent(proj.getClass(), c -> findMethod(c, "getItem"));
                    if (im != null) {
                        Object item = im.invoke(proj);
                        if (item instanceof Item it) {
                            ResourceLocation id = BuiltInRegistries.ITEM.getKey(it);
                            if (id != null) return id;
                        }
                    }
                }
            }

            // 兜底：ProjectileEntity#getItem() -> ItemStack（正常飞行时可用）
            Method sim = ITEM_METHODS.computeIfAbsent(bullet.getClass(), c -> findMethod(c, "getItem"));
            if (sim != null) {
                Object st = sim.invoke(bullet);
                if (st instanceof ItemStack stack && !stack.isEmpty()) {
                    return BuiltInRegistries.ITEM.getKey(stack.getItem());
                }
            }
        } catch (Throwable ignored) {
            // 版本差异/反射失败：按“无弹药信息”处理，回退到现有武器/射弹链路
        }
        return null;
    }

    /**
     * 取子弹发射时记录的武器（焦土 ProjectileEntity#getWeapon()）。
     * TACZ 没有对应方法，返回 {@link ItemStack#EMPTY}，调用方回退到射手主手。
     */
    public static ItemStack getFiredWeapon(Entity bullet) {
        if (bullet == null) return ItemStack.EMPTY;
        try {
            Method m = WEAPON_METHODS.computeIfAbsent(bullet.getClass(), c -> findMethod(c, "getWeapon"));
            if (m == null) return ItemStack.EMPTY;
            Object v = m.invoke(bullet);
            return (v instanceof ItemStack stack) ? stack : ItemStack.EMPTY;
        } catch (Throwable t) {
            return ItemStack.EMPTY;
        }
    }

    /**
     * 同一颗子弹对同一目标、同一通道是否首次命中。
     * 用于 TACZ 双伤害源去重（冲击/经验），以及霰弹多弹丸的按颗结算。
     *
     * @param channel 去重通道（如 "impact" / "xp_deal" / "xp_take"）
     * @return true 表示首次（调用方应继续结算）
     */
    public static boolean firstHit(Entity bullet, LivingEntity target, String channel) {
        if (bullet == null || target == null) return true;
        synchronized (FIRST_HITS) {
            Map<String, Set<UUID>> per = FIRST_HITS.computeIfAbsent(bullet, k -> new HashMap<>());
            return per.computeIfAbsent(channel, k -> new HashSet<>()).add(target.getUUID());
        }
    }

    private static ResourceLocation toResourceLocation(Object v) {
        if (v instanceof ResourceLocation rl) return rl;
        if (v instanceof String s && !s.isEmpty()) {
            try {
                return new ResourceLocation(s);
            } catch (Exception ignored) {
                return null;
            }
        }
        return null;
    }

    private static boolean isAssignable(Class<?> c, String className) {
        for (Class<?> k = c; k != null; k = k.getSuperclass()) {
            if (k.getName().equals(className)) return true;
        }
        return false;
    }

    private static Method findMethod(Class<?> c, String name) {
        for (Class<?> k = c; k != null; k = k.getSuperclass()) {
            try {
                Method m = k.getDeclaredMethod(name);
                m.setAccessible(true);
                return m;
            } catch (NoSuchMethodException ignored) {
                // 继续向上找
            }
        }
        return null;
    }
}
