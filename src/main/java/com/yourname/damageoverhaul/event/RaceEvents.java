package com.yourname.damageoverhaul.event;

import com.yourname.damageoverhaul.capability.InternalAttributes;
import com.yourname.damageoverhaul.capability.InternalAttributesCapability;
import com.yourname.damageoverhaul.capability.PlayerRace;
import com.yourname.damageoverhaul.capability.PlayerRaceCapability;
import com.yourname.damageoverhaul.capability.PlayerRaceProvider;
import com.yourname.damageoverhaul.config.RaceConfigLoader;
import com.yourname.damageoverhaul.config.RaceConfigLoader.Race;
import com.yourname.damageoverhaul.registry.ModMessages;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.common.util.LazyOptional;
import net.minecraftforge.event.AttachCapabilitiesEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;

import java.util.Map;

/**
 * 玩家种族系统事件监听：
 * <ul>
 *   <li>挂载 / 死亡克隆 / 登录·重生·跨维度同步（镜像 InternalAttributesEvents 模式）</li>
 *   <li>assignRace —— 分配种族；首次分配（此前无种族）时一次性应用内部属性初始等级</li>
 * </ul>
 */
public class RaceEvents {

    // ---------------- 生命周期 ----------------

    /** 给所有玩家附加种族 Capability */
    @SubscribeEvent
    public static void onAttachCaps(AttachCapabilitiesEvent<Entity> event) {
        if (event.getObject() instanceof Player) {
            event.addCapability(PlayerRaceProvider.ID, new PlayerRaceProvider());
        }
    }

    /** 死亡/维度返回重生时克隆数据（种族跨死亡保留） */
    @SubscribeEvent
    public static void onPlayerClone(PlayerEvent.Clone event) {
        Player original = event.getOriginal();
        original.reviveCaps();
        LazyOptional<PlayerRace> oldCap = original.getCapability(PlayerRaceCapability.INSTANCE);
        LazyOptional<PlayerRace> newCap = event.getEntity().getCapability(PlayerRaceCapability.INSTANCE);
        oldCap.ifPresent(o -> newCap.ifPresent(n -> n.copyFrom(o)));
        original.invalidateCaps();
    }

    /** 登录：推送种族同步包（客户端无种族且列表非空时自动弹出选择界面） */
    @SubscribeEvent
    public static void onPlayerLoggedIn(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer sp) {
            ModMessages.sendRaceToPlayer(sp);
        }
    }

    /** 重生/跨维度：Capability 重建后重新同步 */
    @SubscribeEvent
    public static void onPlayerRespawn(PlayerEvent.PlayerRespawnEvent event) {
        if (event.getEntity() instanceof ServerPlayer sp) {
            ModMessages.sendRaceToPlayer(sp);
        }
    }

    @SubscribeEvent
    public static void onPlayerChangedDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer sp) {
            ModMessages.sendRaceToPlayer(sp);
        }
    }

    // ---------------- 分配 ----------------

    /**
     * 为玩家分配种族（服务端）。此前无种族视为首次分配，一次性应用内部属性初始等级。
     *
     * @return 是否分配成功（种族不存在时 false）
     */
    public static boolean assignRace(ServerPlayer sp, String raceId, boolean notify) {
        Race race = RaceConfigLoader.getRace(raceId);
        if (race == null) {
            if (notify) {
                sp.displayClientMessage(Component.literal(
                        "[DamageOverhaul] 无效种族: " + raceId + "（/damageoverhaul race list 查看可用列表）"), false);
            }
            return false;
        }
        PlayerRace cap = sp.getCapability(PlayerRaceCapability.INSTANCE).resolve().orElse(null);
        if (cap == null) {
            return false;
        }
        boolean firstAssignment = !cap.hasRace();
        cap.setRaceId(race.id);
        if (firstAssignment) {
            applyInitialAttributeLevels(sp, race);
        }
        ModMessages.sendRaceToPlayer(sp);
        if (notify) {
            sp.displayClientMessage(Component.literal(
                    "[DamageOverhaul] 种族已设置: " + race.name
                            + (firstAssignment ? "（已应用初始属性等级）" : "")), false);
        }
        return true;
    }

    /** 首次分配种族时一次性写入内部属性初始等级（内部属性休眠时数据仍保留，作为补正数据源） */
    private static void applyInitialAttributeLevels(ServerPlayer sp, Race race) {
        if (race.internalAttributeLevels.isEmpty()) {
            return;
        }
        InternalAttributes cap = sp.getCapability(InternalAttributesCapability.INTERNAL).resolve().orElse(null);
        if (cap == null) {
            return;
        }
        for (Map.Entry<String, Integer> e : race.internalAttributeLevels.entrySet()) {
            cap.setLevel(e.getKey(), e.getValue());
        }
    }
}
