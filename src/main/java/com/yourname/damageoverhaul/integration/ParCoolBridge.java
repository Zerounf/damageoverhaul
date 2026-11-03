package com.yourname.damageoverhaul.integration;

import com.yourname.damageoverhaul.DamageOverhaulMod;
import com.yourname.damageoverhaul.config.ConfigLoader;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.fml.ModList;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.reflect.Method;

/**
 * ParCool 软依赖桥接（反射实现，避免编译期依赖）。
 *
 * 仅使用 {@code com.alrex.parcool.api.Stamina} 的公共方法：
 *   static Stamina get(Player)
 *   int getMaxValue() / int getValue() / void setValue(int) / void consume(int)
 *
 * 当 ParCool 未安装或反射失败时 {@link #isPresent()} 返回 false，
 * 由调用方回退到本模组自实现的精力值。
 */
public class ParCoolBridge {

    private static final Logger LOGGER = LoggerFactory.getLogger("DamageOverhaul|ParCool");
    private static final String MOD_ID = "parcool";
    private static final String STAMINA_CLASS = "com.alrex.parcool.api.Stamina";

    private static boolean initialized = false;
    private static boolean available = false;
    private static Method mGet;
    private static Method mGetMaxValue;
    private static Method mGetValue;
    private static Method mSetValue;
    private static Method mConsume;

    private static synchronized void init() {
        if (initialized) return;
        initialized = true;
        if (!ModList.get().isLoaded(MOD_ID)) return;
        try {
            Class<?> cls = Class.forName(STAMINA_CLASS);
            mGet = cls.getMethod("get", Player.class);
            mGetMaxValue = cls.getMethod("getMaxValue");
            mGetValue = cls.getMethod("getValue");
            mSetValue = cls.getMethod("setValue", int.class);
            mConsume = cls.getMethod("consume", int.class);
            available = true;
            LOGGER.info("[ParCool] 已连接 ParCool 精力条（Stamina API 可用）");
        } catch (Throwable t) {
            available = false;
            LOGGER.warn("[ParCool] 反射初始化失败，回退到本模组精力值: {}", t.toString());
        }
    }

    /** ParCool 是否已安装且 API 可用 */
    public static boolean isPresent() {
        init();
        return available;
    }

    /** 当前是否应当使用 ParCool 精力（装配了 ParCool 且配置开启） */
    public static boolean shouldUse() {
        return ConfigLoader.isStaminaUseParCool() && isPresent();
    }

    private static Object staminaOf(Player player) {
        try {
            return mGet.invoke(null, player);
        } catch (Throwable t) {
            available = false;
            LOGGER.warn("[ParCool] 获取 Stamina 失败，禁用桥接: {}", t.toString());
            return null;
        }
    }

    public static int getMax(Player player) {
        Object s = staminaOf(player);
        if (s == null) return 0;
        try {
            return (int) mGetMaxValue.invoke(s);
        } catch (Throwable t) {
            return 0;
        }
    }

    public static int getValue(Player player) {
        Object s = staminaOf(player);
        if (s == null) return 0;
        try {
            return (int) mGetValue.invoke(s);
        } catch (Throwable t) {
            return 0;
        }
    }

    public static void setValue(Player player, int value) {
        Object s = staminaOf(player);
        if (s == null) return;
        try {
            mSetValue.invoke(s, value);
        } catch (Throwable ignored) {
        }
    }

    public static void consume(Player player, int value) {
        Object s = staminaOf(player);
        if (s == null) return;
        try {
            mConsume.invoke(s, Math.max(0, value));
        } catch (Throwable ignored) {
        }
    }
}
