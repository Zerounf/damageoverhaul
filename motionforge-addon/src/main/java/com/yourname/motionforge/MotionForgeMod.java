package com.yourname.motionforge;

import com.mojang.logging.LogUtils;
import com.yourname.motionforge.data.ActionLibrary;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.server.ServerStartingEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.slf4j.Logger;

@Mod(MotionForgeMod.MOD_ID)
public final class MotionForgeMod {
    public static final String MOD_ID = "motionforge";
    public static final Logger LOGGER = LogUtils.getLogger();

    public MotionForgeMod() {
        MinecraftForge.EVENT_BUS.register(this);
        LOGGER.info("MotionForge bootstrap loaded. Combat hooks are not enabled yet.");
    }

    @SubscribeEvent
    public void onServerStarting(ServerStartingEvent event) {
        ActionLibrary.loadOrCreateDefault();
    }
}
