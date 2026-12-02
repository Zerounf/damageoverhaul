package com.yourname.damageoverhaul.capability;

import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.common.capabilities.CapabilityManager;
import net.minecraftforge.common.capabilities.CapabilityToken;
import net.minecraftforge.common.capabilities.RegisterCapabilitiesEvent;

/** 玩家种族 Capability 持有者 */
public final class PlayerRaceCapability {

    private PlayerRaceCapability() {}

    public static final Capability<PlayerRace> INSTANCE =
            CapabilityManager.get(new CapabilityToken<>() {});

    /** mod 总线 RegisterCapabilitiesEvent 中调用 */
    public static void register(RegisterCapabilitiesEvent event) {
        event.register(PlayerRace.class);
    }
}
