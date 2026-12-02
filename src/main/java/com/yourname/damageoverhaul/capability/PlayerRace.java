package com.yourname.damageoverhaul.capability;

import net.minecraft.nbt.CompoundTag;

/**
 * 玩家种族数据（服务端权威，NBT 持久化，重生/跨维度保留）。
 * 仅存种族 id；抗性/韧性/空手分布/初始属性等级均实时查 RaceConfigLoader。
 * 空字符串 = 尚未选择种族。
 */
public class PlayerRace {

    private String raceId = "";

    public String getRaceId() {
        return raceId;
    }

    public void setRaceId(String id) {
        this.raceId = id == null ? "" : id;
    }

    public boolean hasRace() {
        return !raceId.isEmpty();
    }

    public void copyFrom(PlayerRace other) {
        this.raceId = other.raceId;
    }

    public CompoundTag serializeNBT() {
        CompoundTag tag = new CompoundTag();
        tag.putString("race", raceId);
        return tag;
    }

    public void deserializeNBT(CompoundTag tag) {
        this.raceId = tag.contains("race") ? tag.getString("race") : "";
    }
}
