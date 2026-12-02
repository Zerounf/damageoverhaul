package com.yourname.damageoverhaul.registry;

import com.google.common.collect.Multimap;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.yourname.damageoverhaul.DamageOverhaulMod;
import com.yourname.damageoverhaul.config.ConfigLoader;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.*;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentCategory;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraftforge.event.AnvilUpdateEvent;
import net.minecraftforge.event.BuildCreativeModeTabContentsEvent;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

/**
 * 伤害类型附魔：每个伤害类型只有一件「XX缠绕」附魔（id: twine_&lt;type&gt;）。
 *
 * 一件附魔覆盖三种用途：
 * <ul>
 *   <li>护甲：提供对应伤害类型的抗性（{@link DamageTypeTwineEnchantment#getResistancePerLevel()}，每级 5%）</li>
 *   <li>武器：提高对应伤害类型在武器分布中的占比（{@link DamageTypeTwineEnchantment#getRatioPerLevel()}，每级 10%），
 *       并按 enchantment_config.json 的 weapon_twine_defense_ratio 折算，同时提升对应防御面板</li>
 *   <li>纯射弹物品（弓/弩/箭等）：提高对应射弹伤害分布占比（等级 → bonus_levels 配置）</li>
 * </ul>
 */
public class ModEnchantments {

    private static final Logger LOGGER = LoggerFactory.getLogger("DamageOverhaul|AnvilEnchant");

    public static final DeferredRegister<Enchantment> ENCHANTMENTS =
            DeferredRegister.create(ForgeRegistries.ENCHANTMENTS, DamageOverhaulMod.MOD_ID);

    /** 统一后的「缠绕」附魔：damageType → 附魔 */
    public static final Map<String, RegistryObject<DamageTypeTwineEnchantment>> TWINE_ENCHANTMENTS = new LinkedHashMap<>();

    private static List<String> INITIAL_DAMAGE_TYPES;

    public static List<String> getInitialDamageTypes() {
        if (INITIAL_DAMAGE_TYPES != null) return INITIAL_DAMAGE_TYPES;

        List<String> types = new ArrayList<>();
        try {
            Path configDir = net.minecraftforge.fml.loading.FMLPaths.CONFIGDIR.get()
                    .resolve(DamageOverhaulMod.MOD_ID);
            Path typesFile = configDir.resolve("damage_types.json");
            if (Files.exists(typesFile)) {
                try (InputStreamReader reader = new InputStreamReader(
                        Files.newInputStream(typesFile), StandardCharsets.UTF_8)) {
                    JsonObject root = JsonParser.parseReader(reader).getAsJsonObject();
                    JsonArray arr = root.getAsJsonArray("damage_types");
                    if (arr != null) {
                        for (var e : arr) types.add(e.getAsString());
                    }
                }
            }
        } catch (Exception ignored) {
        }

        if (types.isEmpty()) {
            types.addAll(Arrays.asList("slashing", "blunt", "piercing", "magic",
                    "fire", "lightning", "dark", "holy"));
        }
        INITIAL_DAMAGE_TYPES = types;
        return types;
    }

    private static Integer INITIAL_MAX_ENCHANT_LEVEL;

    /**
     * 启动时早期预读 damage_types.json 的 max_enchant_level（附魔等级上限，默认255）。
     * 与 getInitialDamageTypes 同模式：附魔注册在注册表冻结前，此时 ConfigLoader 尚未加载，
     * 需直接从文件预读。解耦原版4级上限后，超高级附魔（铁砧叠加/指令）按线性公式正常生效。
     */
    public static int getMaxEnchantLevel() {
        if (INITIAL_MAX_ENCHANT_LEVEL != null) return INITIAL_MAX_ENCHANT_LEVEL;
        int result = 255;
        try {
            Path configDir = net.minecraftforge.fml.loading.FMLPaths.CONFIGDIR.get()
                    .resolve(DamageOverhaulMod.MOD_ID);
            Path typesFile = configDir.resolve("damage_types.json");
            if (Files.exists(typesFile)) {
                try (InputStreamReader reader = new InputStreamReader(
                        Files.newInputStream(typesFile), StandardCharsets.UTF_8)) {
                    JsonObject root = JsonParser.parseReader(reader).getAsJsonObject();
                    if (root.has("max_enchant_level")) {
                        result = Math.max(1, root.get("max_enchant_level").getAsInt());
                    }
                }
            }
        } catch (Exception ignored) {
        }
        INITIAL_MAX_ENCHANT_LEVEL = result;
        return result;
    }

    /** 统一附魔的可附魔判定：护甲 + 近战武器 + 纯射弹物品 */
    private static final EnchantmentCategory TWINE_CATEGORY = EnchantmentCategory.create(
            DamageOverhaulMod.MOD_ID + "_twine",
            ModEnchantments::isTwineApplicable
    );

    private static final EquipmentSlot[] TWINE_SLOTS = new EquipmentSlot[]{
            EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET,
            EquipmentSlot.MAINHAND, EquipmentSlot.OFFHAND
    };

    private static boolean isTwineApplicable(Item item) {
        return EnchantmentCategory.ARMOR.canEnchant(item)
                || EnchantmentCategory.WEAPON.canEnchant(item)
                || isPureProjectileItem(new ItemStack(item));
    }

    public static void registerAll() {
        List<String> types = getInitialDamageTypes();

        for (String type : types) {
            String twineKey = "twine_" + type;
            TWINE_ENCHANTMENTS.put(type, ENCHANTMENTS.register(twineKey,
                    () -> new DamageTypeTwineEnchantment(type)));
        }
    }

    public static void registerBus(IEventBus bus) {
        ENCHANTMENTS.register(bus);
    }

    /**
     * 「XX缠绕」附魔：护甲抗性 + 武器占比 + 射弹占比 + 武器防御，三种用途合一。
     */
    public static class DamageTypeTwineEnchantment extends Enchantment {
        public final String damageType;

        public DamageTypeTwineEnchantment(String damageType) {
            super(Rarity.RARE, TWINE_CATEGORY, TWINE_SLOTS);
            this.damageType = damageType;
        }

        @Override public int getMaxLevel() { return getMaxEnchantLevel(); }
        @Override public int getMinCost(int level) { return 1 + (level - 1) * 8; }
        @Override public int getMaxCost(int level) { return this.getMinCost(level) + 20; }

        /** 护甲上的抗性：每级 +5% */
        public float getResistancePerLevel() { return 5.0f; }

        /** 武器/射弹上的伤害类型占比：每级 +0.1（+10%） */
        public float getRatioPerLevel() { return 0.1f; }

        /**
         * 该附魔为物品提供的「防御/抗性」百分比（每级）。
         * 护甲物品直接用抗性值；非护甲（武器）按 enchantment_config.json 的
         * weapon_twine_defense_ratio 从攻击加成折算（默认 0.5：攻击每级+10% → 防御每级+5%）。
         */
        public float getDefensePercentPerLevel(boolean armorItem) {
            if (armorItem) return getResistancePerLevel();
            return getRatioPerLevel() * 100f * ConfigLoader.getWeaponTwineDefenseRatio();
        }

        /**
         * 附魔台判定：护甲/武器按原版分类，纯射弹物品（isEnchantable=false）强制放行。
         */
        @Override
        public boolean canApplyAtEnchantingTable(ItemStack stack) {
            return isTwineApplicable(stack.getItem());
        }
    }

    /**
     * 公共静态判定：物品是否是"纯射弹物品"（可被缠绕附魔）。
     * 复用于：AnvilUpdateEvent（铁砧）、DamageHandler、附魔判定。
     * 判定规则：
     *   a) 非武器（非传统武器类且无 ATTACK_DAMAGE 正属性）
     *   b) 同 ID 的 ENTITY_TYPE 存在（Forge 1.20.1 的 getBaseClass() 对很多实体返回 Entity，不可靠）
     */
    public static boolean isPureProjectileItem(ItemStack stack) {
        if (stack == null || stack.isEmpty()) return false;
        Item item = stack.getItem();
        ResourceLocation itemId = BuiltInRegistries.ITEM.getKey(item);
        if (itemId == null) return false;

        // a) 非武器
        boolean isTraditionalWeapon = item instanceof SwordItem || item instanceof AxeItem ||
                item instanceof BowItem || item instanceof CrossbowItem ||
                item instanceof TridentItem || item instanceof PickaxeItem ||
                item instanceof ShovelItem || item instanceof HoeItem;
        if (isTraditionalWeapon) return false;

        Multimap<Attribute, AttributeModifier> mods = stack.getAttributeModifiers(EquipmentSlot.MAINHAND);
        float dmg = 0;
        for (AttributeModifier mod : mods.get(Attributes.ATTACK_DAMAGE)) dmg += (float) mod.getAmount();
        if (dmg > 0) return false;

        // b) 同名实体类型存在
        // 注：Forge 1.20.1 的 EntityType.getBaseClass() 对 arrow 等实体返回 Entity（非 AbstractArrow），
        //     无法可靠判断是否为 Projectile 子类。条件 a) 已排除所有武器，此处只需确认同名实体存在。
        return BuiltInRegistries.ENTITY_TYPE.containsKey(itemId);
    }

    /** 查询某 ItemStack 上的所有缠绕附魔等级之和（用于快速判定/日志） */
    public static int countTwineEnchantments(ItemStack stack) {
        if (stack == null || stack.isEmpty()) return 0;
        int c = 0;
        Map<Enchantment, Integer> em = EnchantmentHelper.getEnchantments(stack);
        for (var entry : TWINE_ENCHANTMENTS.entrySet()) {
            Enchantment enc = entry.getValue().get();
            c += em.getOrDefault(enc, 0);
        }
        return c;
    }

    /** 查询某物品上指定伤害类型的缠绕等级（0 = 没有） */
    public static int getTwineLevel(ItemStack stack, String damageType) {
        if (stack == null || stack.isEmpty()) return 0;
        RegistryObject<DamageTypeTwineEnchantment> ro = TWINE_ENCHANTMENTS.get(damageType);
        if (ro == null) return 0;
        return EnchantmentHelper.getEnchantments(stack).getOrDefault(ro.get(), 0);
    }

    // =============== Forge EventBus Subscriber（AnvilUpdateEvent 等 FORGE 总线上的事件） ===============
    @Mod.EventBusSubscriber(modid = DamageOverhaulMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
    public static class ForgeBusHandlers {

        /**
         * 铁砧合并的核心补救：原版对于 ArrowItem 这类 isEnchantable()=false 的物品，
         * 即使拿着缠绕附魔书在铁砧上合并也无法通过（AnvilMenu 里需要
         * enchantment.canApplyAtEnchantingTable(left) && left.isEnchantable() 才能写入）。
         * 我们在 AnvilUpdateEvent 里手动处理：当左输入是纯射弹物品、右输入是含任意
         * 缠绕附魔的附魔书时，直接生成输出物品、计算 cost，绕过原版限制。
         */
        @SubscribeEvent
        public static void onAnvilUpdate(AnvilUpdateEvent event) {
            ItemStack left = event.getLeft();
            ItemStack right = event.getRight();
            if (left == null || left.isEmpty() || right == null || right.isEmpty()) return;

            // 左：纯射弹物品（可附缠绕）
            if (!isPureProjectileItem(left)) return;
            // 右：必须是附魔书
            if (!(right.getItem() instanceof EnchantedBookItem)) return;

            // 从附魔书中取附魔列表
            Map<Enchantment, Integer> bookEnchants = EnchantmentHelper.getEnchantments(right);
            if (bookEnchants == null || bookEnchants.isEmpty()) return;

            // 只取出缠绕相关附魔（以及其他允许的、可附在该物品上的附魔）
            Map<Enchantment, Integer> applicable = new LinkedHashMap<>();
            for (var e : bookEnchants.entrySet()) {
                Enchantment enc = e.getKey();
                int level = e.getValue();
                if (enc instanceof DamageTypeTwineEnchantment) {
                    applicable.put(enc, level);
                }
                // 通用兼容：如果附魔自己的 canApplyAtEnchantingTable(left) 返回 true 也允许
                else if (enc.canApplyAtEnchantingTable(left)) {
                    applicable.put(enc, level);
                }
            }
            if (applicable.isEmpty()) return; // 这本书没有任何可合并的附魔，跳过交给原版

            // 构造输出物品：左物品的副本
            ItemStack output = left.copy();
            Map<Enchantment, Integer> currentEnchants = new LinkedHashMap<>(EnchantmentHelper.getEnchantments(output));
            int cost = 0;

            // 合并 applicable（取 max，同原版铁砧合并策略）
            for (var newEntry : applicable.entrySet()) {
                Enchantment enc = newEntry.getKey();
                int newLvl = newEntry.getValue();
                int curLvl = currentEnchants.getOrDefault(enc, 0);
                int merged = (newLvl == curLvl) ? Math.min(newLvl + 1, enc.getMaxLevel()) : Math.max(newLvl, curLvl);
                currentEnchants.put(enc, merged);
                // 计算经验消耗（参考原版铁砧：稀有度 RARE 每级 4）
                int rarityMultiplier = switch (enc.getRarity()) {
                    case COMMON -> 1; case UNCOMMON -> 2; case RARE -> 4; case VERY_RARE -> 8;
                };
                cost += Math.abs(merged) * rarityMultiplier;
            }

            // 处理命名（铁砧重命名）
            String newName = event.getName();
            if (newName != null && !newName.isBlank() && !newName.equals(output.getHoverName().getString())) {
                output.setHoverName(net.minecraft.network.chat.Component.literal(newName));
                cost += 1; // 原版命名成本
            }
            cost = Math.max(1, cost); // 最少收1级经验

            EnchantmentHelper.setEnchantments(currentEnchants, output);
            int twineCount = countTwineEnchantments(output);
            LOGGER.info("[Anvil] 合并缠绕附魔: 左={}, 附魔书缠绕等级和={}, 输出缠绕等级和={}, 经验消耗={}lv",
                    left.getItem(), countTwineEnchantments(right), twineCount, cost);

            event.setOutput(output);
            event.setCost(cost);
            event.setMaterialCost(1); // 消耗 1 本附魔书（右侧）
        }
    }

    // =============== MOD EventBus Subscriber（创造模式物品栏过滤等 MOD 总线事件） ===============
    @Mod.EventBusSubscriber(modid = DamageOverhaulMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.MOD)
    public static class ModBusHandlers {

        /**
         * 创造模式物品栏中，本模组附魔书只展示 1~4 级。
         * 更高等级的附魔书从创造标签页中移除，但 getMaxLevel() 仍返回配置上限（默认255），
         * 因此铁砧叠加、/give 指令赋予的高等级附魔仍按线性公式正常生效。
         * 仅过滤本模组（damageoverhaul）命名空间下的附魔，不影响原版/其他模组。
         */
        @SubscribeEvent
        public static void onCreativeTabContents(BuildCreativeModeTabContentsEvent event) {
            // Forge 1.20.1：getEntries() 返回 MutableHashedLinkedMap<ItemStack, TabVisibility>，
            // 该类实现 Iterable<Map.Entry<K,V>>，用 iterator() 遍历并 remove()。
            var entries = event.getEntries();
            Iterator<Map.Entry<ItemStack, CreativeModeTab.TabVisibility>> it = entries.iterator();
            while (it.hasNext()) {
                ItemStack stack = it.next().getKey();
                if (!(stack.getItem() instanceof EnchantedBookItem)) continue;
                Map<Enchantment, Integer> enchants = EnchantmentHelper.getEnchantments(stack);
                boolean hide = false;
                for (Map.Entry<Enchantment, Integer> e : enchants.entrySet()) {
                    if (e.getValue() != null && e.getValue() > 4 && isModEnchantment(e.getKey())) {
                        hide = true;
                        break;
                    }
                }
                if (hide) it.remove();
            }
        }

        private static boolean isModEnchantment(Enchantment enc) {
            ResourceLocation id = BuiltInRegistries.ENCHANTMENT.getKey(enc);
            return id != null && DamageOverhaulMod.MOD_ID.equals(id.getNamespace());
        }
    }
}
