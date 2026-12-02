package com.yourname.damageoverhaul.client;

import com.yourname.damageoverhaul.DamageOverhaulMod;
import com.yourname.damageoverhaul.registry.ModMessages;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * 客户端格挡输入：按住右键即格挡（类似 1.9 之前的剑格挡）。
 * 仅在状态变化时向服务端发送 C2S 包，服务端做权威校验。
 *
 * 眩晕（冲击力效果）期间不发格挡意图（ClientStunHandler 会清掉右键按下状态）。
 */
@Mod.EventBusSubscriber(modid = DamageOverhaulMod.MOD_ID,
        bus = Mod.EventBusSubscriber.Bus.FORGE, value = Dist.CLIENT)
public class WeaponBlockClientHandler {

    private static final String STUN_END_TICK_KEY = "damageoverhaul.stun_end_tick";

    private static boolean lastSentBlocking = false;

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getInstance();

        if (mc.player == null || mc.level == null) {
            // 退出世界：清空本地状态，不发送（连接已断开）
            lastSentBlocking = false;
            StaminaClientState.clear();
            return;
        }

        boolean want = mc.screen == null
                && mc.options.keyUse.isDown()
                && !isStunned(mc.player, mc);

        if (want != lastSentBlocking) {
            lastSentBlocking = want;
            ModMessages.sendBlockStateToServer(want);
        }
    }

    private static boolean isStunned(Player player, Minecraft mc) {
        long endTick = player.getPersistentData().getLong(STUN_END_TICK_KEY);
        return endTick > 0 && mc.level.getGameTime() < endTick;
    }
}
