package com.yourname.damageoverhaul.client;

import com.yourname.damageoverhaul.config.RaceConfigLoader;
import com.yourname.damageoverhaul.registry.ModMessages.RaceSyncPacket.RaceSummary;
import net.minecraft.client.Minecraft;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;

import java.util.Collections;
import java.util.List;

/**
 * 客户端种族状态缓存（仅由 RaceSyncPacket 在客户端主线程调用）。
 * 数据源为服务端同步，客户端不读本地种族配置。
 */
public class RaceClientState {

    private static volatile String ownRaceId = "";
    private static volatile List<RaceSummary> races = Collections.emptyList();
    /** 本次客户端会话是否已自动弹出过选择界面（避免重生/跨维度重复打扰） */
    private static boolean selectionAutoShown = false;

    private RaceClientState() {}

    public static String getOwnRaceId() {
        return ownRaceId;
    }

    public static boolean hasRace() {
        return !ownRaceId.isEmpty();
    }

    public static List<RaceSummary> getRaces() {
        return races;
    }

    public static RaceSummary getOwnRace() {
        return getRaceById(ownRaceId);
    }

    public static RaceSummary getRaceById(String id) {
        if (id == null || id.isEmpty()) return null;
        for (RaceSummary r : races) {
            if (r.id.equals(id)) return r;
        }
        return null;
    }

    /** 同步包应用入口：更新缓存；未选种族且列表非空时自动弹出选择界面 */
    public static void apply(String raceId, List<RaceSummary> summaryList) {
        ownRaceId = raceId == null ? "" : raceId;
        races = summaryList == null ? Collections.emptyList() : List.copyOf(summaryList);

        if (ownRaceId.isEmpty() && !races.isEmpty() && !selectionAutoShown) {
            Minecraft mc = Minecraft.getInstance();
            if (mc.player != null && !(mc.screen instanceof RaceSelectionScreen)) {
                selectionAutoShown = true;
                mc.setScreen(new RaceSelectionScreen());
            }
        }
    }

    /** 手动打开选择界面（不受自动弹出一次性标记限制） */
    public static void openSelectionScreen() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null) {
            mc.setScreen(new RaceSelectionScreen());
        }
    }

    // ---------------- 显示名（lang 键覆盖，json 值兜底） ----------------

    public static net.minecraft.network.chat.MutableComponent displayName(RaceSummary race) {
        String key = RaceConfigLoader.nameLangKey(race.id);
        return Language.getInstance().has(key)
                ? Component.translatable(key)
                : Component.literal(race.name);
    }

    public static net.minecraft.network.chat.MutableComponent displayDescription(RaceSummary race) {
        String key = RaceConfigLoader.descLangKey(race.id);
        return Language.getInstance().has(key)
                ? Component.translatable(key)
                : Component.literal(race.description);
    }
}
