package com.yourname.damageoverhaul.event;

import com.yourname.damageoverhaul.DamageOverhaulMod;
import com.yourname.damageoverhaul.config.ConfigLoader;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ShieldItem;
import net.minecraftforge.event.entity.living.ShieldBlockEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * 盾牌接管：当盾牌被配置为可格挡（weapon_blocking.json 中 enabled=true）且
 * shield_replaces_vanilla=true 时，取消原版盾牌 100% 吸收，
 * 改由 {@link WeaponBlockHandler} 在 LivingHurtEvent 中按数据配置的减伤率/精力消耗处理。
 *
 * 说明：ShieldBlockEvent 在 LivingEntity#hurt 中先于 LivingHurtEvent 触发，
 * 取消后原版不会扣减伤害，也不会消耗盾牌耐久，伤害完整进入本模组的结算链。
 */
@Mod.EventBusSubscriber(modid = DamageOverhaulMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public class ShieldBlockHandler {

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onShieldBlock(ShieldBlockEvent event) {
        if (!ConfigLoader.isWeaponBlockingEnabled() || !ConfigLoader.isShieldReplacesVanilla()) return;
        LivingEntity entity = event.getEntity();
        if (!(entity instanceof Player)) return;
        ItemStack used = entity.getUseItem();
        if (used.isEmpty() || !(used.getItem() instanceof ShieldItem)) return;
        if (!WeaponBlockHandler.isBlockEnabledItem(used)) return;
        event.setCanceled(true);
    }
}
