package com.yourname.damageoverhaul.event;

import com.yourname.damageoverhaul.DamageOverhaulMod;
import com.yourname.damageoverhaul.config.ConfigLoader;
import com.yourname.damageoverhaul.config.ConfigLoader.WeaponBlock;
import com.yourname.damageoverhaul.integration.ParCoolBridge;
import com.yourname.damageoverhaul.registry.ModMessages;
import net.minecraft.ChatFormatting;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.entity.living.LivingEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 武器格挡系统（类似 1.9 之前的剑格挡，数据驱动）。
 *
 * <h3>流程</h3>
 * 客户端按住右键 → C2S 包通知服务端进入格挡状态；服务端在受击时（本模组伤害结算完成后）
 * 按武器配置的各类型减伤率削减「作用于原版护甲的那部分」伤害，并按各类型比例把这部分伤害
 * 转换为精力伤害。格挡成功时不产生任何韧性伤害（由 DamageHandler 跳过 ImpactEffectHandler）。
 *
 * <h3>精力</h3>
 * 默认使用本模组自实现的精力值（存档在玩家 persistentData）；
 * 安装 ParCool 且 stamina_config.json 的 use_parcool_when_available=true 时，
 * 直接读写 ParCool 的精力条（数值按 max_stamina 的比例折算）。
 *
 * <h3>破防</h3>
 * 精力不足以支付本次格挡 → 精力归零、防御用品进入使用冷却、本次格挡失败（伤害不减免）。
 */
@Mod.EventBusSubscriber(modid = DamageOverhaulMod.MOD_ID)
public class WeaponBlockHandler {

    private static final Logger LOGGER = LoggerFactory.getLogger("DamageOverhaul|Block");

    /** 自实现精力值的 NBT 键 */
    public static final String STAMINA_NBT_KEY = "damageoverhaul.stamina";
    /** 上次消耗精力的游戏 tick（用于回复延迟） */
    private static final String LAST_USE_TICK_NBT_KEY = "damageoverhaul.stamina_last_use";

    /** 同步节流：至少间隔 tick */
    private static final int SYNC_INTERVAL_TICKS = 10;

    private static class BlockState {
        boolean blocking;
        long lastUseTick;
        long lastSyncTick = -SYNC_INTERVAL_TICKS;
        float lastSentValue = Float.NaN;
        float lastSentMax = Float.NaN;
        boolean lastSentVisible = false;
    }

    private static final Map<UUID, BlockState> STATES = new ConcurrentHashMap<>();

    private static BlockState state(Player player) {
        return STATES.computeIfAbsent(player.getUUID(), k -> new BlockState());
    }

    // ======================== 精力读写 ========================

    private static boolean useParCool(Player player) {
        return ParCoolBridge.shouldUse() && ParCoolBridge.getMax(player) > 0;
    }

    /** 精力上限（ParCool 模式下为其当前实际上限） */
    public static float getMaxStamina(Player player) {
        if (useParCool(player)) return ParCoolBridge.getMax(player);
        return ConfigLoader.getStaminaMax();
    }

    /** 当前精力 */
    public static float getStamina(Player player) {
        if (useParCool(player)) return ParCoolBridge.getValue(player);
        CompoundTag tag = player.getPersistentData();
        if (!tag.contains(STAMINA_NBT_KEY)) {
            tag.putFloat(STAMINA_NBT_KEY, ConfigLoader.getStaminaMax());
        }
        return tag.getFloat(STAMINA_NBT_KEY);
    }

    /** 设置当前精力（clamp 到 0..max） */
    public static void setStamina(Player player, float value) {
        float max = getMaxStamina(player);
        float clamped = Math.max(0f, Math.min(max, value));
        if (useParCool(player)) {
            ParCoolBridge.setValue(player, (int) Math.ceil(clamped));
            return;
        }
        player.getPersistentData().putFloat(STAMINA_NBT_KEY, clamped);
    }

    /**
     * 消耗精力。amount 以本模组 max_stamina 为标尺；ParCool 模式下按比例折算为 ParCool 数值。
     * @return 实际扣除后的剩余精力
     */
    private static float consumeStamina(Player player, float amount) {
        if (useParCool(player)) {
            int pcMax = ParCoolBridge.getMax(player);
            int cur = ParCoolBridge.getValue(player);
            float ratio = ConfigLoader.getStaminaMax() > 0
                    ? amount / ConfigLoader.getStaminaMax() : 0f;
            int cost = (int) Math.ceil(ratio * pcMax);
            int next = Math.max(0, cur - Math.max(0, cost));
            ParCoolBridge.setValue(player, next);
            return next;
        }
        float next = Math.max(0f, getStamina(player) - Math.max(0f, amount));
        player.getPersistentData().putFloat(STAMINA_NBT_KEY, next);
        return next;
    }

    // ======================== 格挡物品解析 ========================

    /** 主手优先、其次副手的可格挡物品（配置启用 + 不在使用冷却中）；无则返回 EMPTY */
    public static ItemStack resolveBlockStack(Player player) {
        ItemStack main = player.getMainHandItem();
        if (isBlockItemUsable(player, main)) return main;
        ItemStack off = player.getOffhandItem();
        if (isBlockItemUsable(player, off)) return off;
        return ItemStack.EMPTY;
    }

    private static boolean isBlockItemUsable(Player player, ItemStack stack) {
        if (stack == null || stack.isEmpty()) return false;
        ResourceLocation id = BuiltInRegistries.ITEM.getKey(stack.getItem());
        if (id == null) return false;
        WeaponBlock wb = ConfigLoader.getWeaponBlock(id.toString());
        if (wb == null || !wb.enabled) return false;
        return !player.getCooldowns().isOnCooldown(stack.getItem());
    }

    /** 该物品是否被配置为可格挡（不校验冷却，供盾牌取代原版判断使用） */
    public static boolean isBlockEnabledItem(ItemStack stack) {
        if (stack == null || stack.isEmpty()) return false;
        ResourceLocation id = BuiltInRegistries.ITEM.getKey(stack.getItem());
        if (id == null) return false;
        WeaponBlock wb = ConfigLoader.getWeaponBlock(id.toString());
        return wb != null && wb.enabled;
    }

    public static boolean isBlocking(Player player) {
        BlockState st = STATES.get(player.getUUID());
        return st != null && st.blocking;
    }

    /** 服务端设置格挡状态（C2S 包入口） */
    public static void setBlocking(ServerPlayer player, boolean want) {
        BlockState st = state(player);
        if (!want) {
            if (st.blocking) {
                st.blocking = false;
                sendSync(player, true);
            }
            return;
        }
        if (!ConfigLoader.isWeaponBlockingEnabled()) {
            st.blocking = false;
            return;
        }
        ItemStack stack = resolveBlockStack(player);
        if (stack.isEmpty()) {
            st.blocking = false;
            sendSync(player, true);
            return;
        }
        // 精力为 0 时无法起手格挡（破防后需等待回复/冷却）
        if (ConfigLoader.isStaminaEnabled() && getStamina(player) <= 0f) {
            st.blocking = false;
            sendSync(player, true);
            return;
        }
        st.blocking = true;
        sendSync(player, true);
    }

    // ======================== 受击结算 ========================

    /** 格挡结算结果 */
    public static class BlockResult {
        public final Map<String, Float> values;
        public final boolean blocked;
        public final boolean guardBroken;

        BlockResult(Map<String, Float> values, boolean blocked, boolean guardBroken) {
            this.values = values;
            this.blocked = blocked;
            this.guardBroken = guardBroken;
        }
    }

    /**
     * 在伤害分布各类型 value（已过本模组全部自定义减伤、尚未进入原版护甲）上应用格挡。
     *
     * @param target 受击者
     * @param source 伤害源
     * @param values 每类型伤害（可含负值=治疗）
     * @return 调整后的类型值 + 是否格挡成功
     */
    public static BlockResult resolveBlock(LivingEntity target, DamageSource source, Map<String, Float> values) {
        Map<String, Float> unchanged = values;
        if (!ConfigLoader.isWeaponBlockingEnabled()) return new BlockResult(unchanged, false, false);
        if (!(target instanceof Player player)) return new BlockResult(unchanged, false, false);
        if (target.level().isClientSide) return new BlockResult(unchanged, false, false);

        BlockState st = STATES.get(player.getUUID());
        if (st == null || !st.blocking) return new BlockResult(unchanged, false, false);

        ItemStack blockStack = resolveBlockStack(player);
        if (blockStack.isEmpty()) {
            st.blocking = false;
            return new BlockResult(unchanged, false, false);
        }

        // 来向角度校验
        Entity attackerEntity = source.getEntity() != null ? source.getEntity() : source.getDirectEntity();
        if (attackerEntity == null) {
            if (!ConfigLoader.isBlockEnvironmentalDamage()) {
                return new BlockResult(unchanged, false, false);
            }
        } else if (!withinBlockAngle(player, attackerEntity)) {
            return new BlockResult(unchanged, false, false);
        }

        ResourceLocation id = BuiltInRegistries.ITEM.getKey(blockStack.getItem());
        WeaponBlock wb = id == null ? null : ConfigLoader.getWeaponBlock(id.toString());
        if (wb == null || !wb.enabled) {
            st.blocking = false;
            return new BlockResult(unchanged, false, false);
        }

        // 逐类型：减伤 + 统计转精力伤害
        Map<String, Float> reduced = new LinkedHashMap<>();
        float staminaDamage = 0f;
        for (Map.Entry<String, Float> e : values.entrySet()) {
            String type = e.getKey();
            float v = e.getValue();
            if (v <= 0f) {
                reduced.put(type, v);
                continue;
            }
            staminaDamage += v * wb.staminaRatioFor(type);
            reduced.put(type, v * (1f - wb.reductionFor(type)));
        }

        boolean spendStamina = ConfigLoader.isStaminaEnabled() && staminaDamage > 0f;
        if (spendStamina) {
            float current = getStamina(player);
            // ParCool 模式下把精力伤害折算为 ParCool 数值再比较
            float required = staminaDamage;
            if (useParCool(player)) {
                int pcMax = ParCoolBridge.getMax(player);
                required = ConfigLoader.getStaminaMax() > 0
                        ? staminaDamage / ConfigLoader.getStaminaMax() * pcMax : 0f;
            }
            if (current < required) {
                // 破防：精力归零 + 防御用品使用冷却 + 本次格挡失败
                setStamina(player, 0f);
                Item blockItem = blockStack.getItem();
                int cd = ConfigLoader.getStaminaGuardBreakCooldownTicks();
                if (cd > 0) player.getCooldowns().addCooldown(blockItem, cd);
                st.blocking = false;
                st.lastUseTick = player.level().getGameTime();
                player.displayClientMessage(
                        Component.translatable("message.damageoverhaul.guard_broken").withStyle(ChatFormatting.RED),
                        true);
                LOGGER.debug("[Block] {} 精力不足（需要 {}，剩余 {}）→ 破防，{} 进入冷却 {}t",
                        player.getName().getString(), required, current, blockItem, cd);
                if (player instanceof ServerPlayer sp) sendSync(sp, true);
                return new BlockResult(unchanged, false, true);
            }
            consumeStamina(player, staminaDamage);
            st.lastUseTick = player.level().getGameTime();
        }

        if (player instanceof ServerPlayer sp) sendSync(sp, true);
        return new BlockResult(reduced, true, false);
    }

    /** 攻击者是否位于可格挡方向内（block_angle_degrees 为与视线的最大夹角） */
    private static boolean withinBlockAngle(Player player, Entity attacker) {
        float limit = ConfigLoader.getBlockAngleDegrees();
        if (limit >= 180f) return true;
        Vec3 look = player.getLookAngle();
        Vec3 eye = player.position().add(0, player.getEyeHeight(), 0);
        Vec3 targetPos = attacker.position().add(0, attacker.getBbHeight() * 0.5, 0);
        Vec3 dir = targetPos.subtract(eye);
        if (dir.lengthSqr() < 1e-6) return true;
        double dot = look.normalize().dot(dir.normalize());
        double angle = Math.toDegrees(Math.acos(Math.max(-1.0, Math.min(1.0, dot))));
        return angle <= limit;
    }

    // ======================== 精力回复与状态同步 ========================

    @SubscribeEvent
    public static void onLivingTick(LivingEvent.LivingTickEvent event) {
        LivingEntity entity = event.getEntity();
        if (!(entity instanceof ServerPlayer player) || player.level().isClientSide) return;
        if (!ConfigLoader.isWeaponBlockingEnabled() || !ConfigLoader.isStaminaEnabled()) {
            BlockState s = STATES.get(player.getUUID());
            if (s != null) {
                boolean wasBlocking = s.blocking;
                s.blocking = false;
                if (wasBlocking) sendSync(player, true);
            }
            return;
        }

        BlockState st = state(player);
        long now = player.level().getGameTime();

        // 自实现精力回复（ParCool 由其自身 tick 回复，这里不干预）
        if (!useParCool(player)) {
            float max = getMaxStamina(player);
            CompoundTag tag = player.getPersistentData();
            if (!tag.contains(STAMINA_NBT_KEY)) tag.putFloat(STAMINA_NBT_KEY, max);
            float cur = tag.getFloat(STAMINA_NBT_KEY);
            long lastUse = tag.getLong(LAST_USE_TICK_NBT_KEY);
            if (cur >= max) {
                if (cur > max) tag.putFloat(STAMINA_NBT_KEY, max);
            } else if (now - Math.max(lastUse, st.lastUseTick) >= ConfigLoader.getStaminaRegenDelayTicks()) {
                tag.putFloat(STAMINA_NBT_KEY, Math.min(max, cur + ConfigLoader.getStaminaRegenPerTick()));
            }
        }
        player.getPersistentData().putLong(LAST_USE_TICK_NBT_KEY, Math.max(
                player.getPersistentData().getLong(LAST_USE_TICK_NBT_KEY), st.lastUseTick));

        // 格挡中校验持有物仍然有效（换手/丢弃/冷却中 → 自动停止）
        if (st.blocking && resolveBlockStack(player).isEmpty()) {
            st.blocking = false;
        }

        // 节流同步
        float cur = getStamina(player);
        float max = getMaxStamina(player);
        boolean visible = shouldShowStamina(player);
        if (now - st.lastSyncTick >= SYNC_INTERVAL_TICKS
                && (Math.abs(cur - st.lastSentValue) >= 0.5f
                || Math.abs(max - st.lastSentMax) >= 0.5f
                || visible != st.lastSentVisible)) {
            sendSync(player, false);
        }
    }

    /** HUD 显示条件：格挡中或手持可格挡物品 */
    public static boolean shouldShowStamina(Player player) {
        if (!ConfigLoader.isStaminaEnabled() || !ConfigLoader.isWeaponBlockingEnabled()) return false;
        if (isBlocking(player)) return true;
        return !resolveBlockStack(player).isEmpty();
    }

    /** 推送精力状态到客户端（force=true 时忽略节流） */
    public static void sendSync(ServerPlayer player, boolean force) {
        BlockState st = state(player);
        long now = player.level().getGameTime();
        float cur = getStamina(player);
        float max = getMaxStamina(player);
        boolean visible = shouldShowStamina(player);
        if (!force && now - st.lastSyncTick < SYNC_INTERVAL_TICKS) return;
        st.lastSyncTick = now;
        st.lastSentValue = cur;
        st.lastSentMax = max;
        st.lastSentVisible = visible;
        ModMessages.sendStaminaToPlayer(player, cur, max, visible);
    }

    // ======================== 玩家生命周期 ========================

    @SubscribeEvent
    public static void onPlayerLoggedIn(PlayerEvent.PlayerLoggedInEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer sp)) return;
        // 登录时初始化精力并同步一次
        if (!useParCool(sp)) {
            CompoundTag tag = sp.getPersistentData();
            float max = ConfigLoader.getStaminaMax();
            if (!tag.contains(STAMINA_NBT_KEY)) tag.putFloat(STAMINA_NBT_KEY, max);
            else if (tag.getFloat(STAMINA_NBT_KEY) > max) tag.putFloat(STAMINA_NBT_KEY, max);
        }
        sendSync(sp, true);
    }

    @SubscribeEvent
    public static void onPlayerLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        STATES.remove(event.getEntity().getUUID());
    }

    @SubscribeEvent
    public static void onPlayerClone(PlayerEvent.Clone event) {
        CompoundTag oldTag = event.getOriginal().getPersistentData();
        CompoundTag newTag = event.getEntity().getPersistentData();
        if (oldTag.contains(STAMINA_NBT_KEY)) {
            newTag.putFloat(STAMINA_NBT_KEY, oldTag.getFloat(STAMINA_NBT_KEY));
        }
        STATES.remove(event.getEntity().getUUID());
    }
}
