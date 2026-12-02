package com.yourname.damageoverhaul.client;

import com.yourname.damageoverhaul.DamageOverhaulMod;
import net.minecraft.client.Minecraft;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterGuiOverlaysEvent;
import net.minecraftforge.client.gui.overlay.ForgeGui;
import net.minecraftforge.client.gui.overlay.IGuiOverlay;
import net.minecraftforge.client.gui.overlay.VanillaGuiOverlay;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.common.Mod;

/**
 * 精力条 HUD：手持可格挡物品或格挡中时显示在快捷栏上方。
 * 安装 ParCool 时隐藏（精力条改由 ParCool 自身显示）。
 */
public class StaminaHudOverlay implements IGuiOverlay {

    private static final String OVERLAY_ID = DamageOverhaulMod.MOD_ID + "_stamina";

    @Mod.EventBusSubscriber(modid = DamageOverhaulMod.MOD_ID,
            bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
    public static class ModBusEvents {
        @SubscribeEvent
        public static void onRegisterOverlays(RegisterGuiOverlaysEvent event) {
            event.registerAbove(VanillaGuiOverlay.HOTBAR.id(), OVERLAY_ID, new StaminaHudOverlay());
        }
    }

    @Override
    public void render(ForgeGui gui, net.minecraft.client.gui.GuiGraphics graphics,
                       float partialTick, int screenWidth, int screenHeight) {
        if (isParCoolLoaded()) return;
        if (!StaminaClientState.isVisible()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.options.hideGui) return;

        float fraction = StaminaClientState.getFraction();

        int barWidth = 120;
        int barHeight = 4;
        int x = (screenWidth - barWidth) / 2;
        int y = screenHeight - 48;

        // 背景
        graphics.fill(x - 1, y - 1, x + barWidth + 1, y + barHeight + 1, 0xB0000000);
        // 前景：满→绿，中→黄，低→红
        int color = colorFor(fraction);
        int filled = (int) (barWidth * fraction);
        if (filled > 0) {
            graphics.fill(x, y, x + filled, y + barHeight, color);
        }
        // 低精力闪烁提示
        if (fraction <= 0.15f && mc.player.tickCount % 20 < 10) {
            graphics.fill(x, y, x + barWidth, y + barHeight, 0x40FF0000);
        }
    }

    private static int colorFor(float fraction) {
        if (fraction > 0.6f) return 0xFF3FBF3F;
        if (fraction > 0.3f) return 0xFFD9C23A;
        return 0xFFC43A2F;
    }

    private static boolean isParCoolLoaded() {
        return ModList.get().isLoaded("parcool");
    }
}
