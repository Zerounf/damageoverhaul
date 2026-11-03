package com.yourname.damageoverhaul.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.yourname.damageoverhaul.DamageOverhaulMod;
import com.yourname.damageoverhaul.capability.PlayerRaceCapability;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.fml.loading.FMLPaths;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

/**
 * 玩家种族配置（config/damageoverhaul/races/&lt;race_id&gt;.json，一种族一文件）。
 *
 * <p>每个种族定义：
 * <ul>
 *   <li>name / description —— 显示名与描述（可被 lang 键 {@code race.damageoverhaul.<id>.name/.desc} 覆盖，json 值作兜底）</li>
 *   <li>internal_attribute_levels —— 内部属性初始等级（仅在首次分配种族时一次性应用）</li>
 *   <li>resistances —— 各伤害类型基础抗性（百分比，结算中作为独立乘区与装备抗性乘算叠加）</li>
 *   <li>base_toughness —— 基础韧性加值（加到 player_config.base_toughness 之上）</li>
 *   <li>unarmed_distribution —— 空手伤害分布（优先于 unarmed_config 的玩家条目）</li>
 * </ul>
 *
 * <p>文件夹为空时自动生成默认种族 human.json（全零，仅作选择列表兜底与模板）。
 * 未知伤害类型/属性名仅告警不丢弃（宽松迁移，兼容后续新增）。
 */
public final class RaceConfigLoader {

    private static final Logger LOGGER = LoggerFactory.getLogger("DamageOverhaul|Race");
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final int SCHEMA_VERSION = 1;

    /** config/damageoverhaul/races/ */
    private static final Path RACES_DIR = FMLPaths.CONFIGDIR.get()
            .resolve(DamageOverhaulMod.MOD_ID).resolve("races");

    /** 种族 id → 种族数据（保持文件名字典序） */
    private static final Map<String, Race> RACES = new LinkedHashMap<>();

    private RaceConfigLoader() {}

    // ======================== 种族数据结构 ========================

    public static final class Race {
        public final String id;
        public final String name;
        public final String description;
        /** 内部属性初始等级（属性名 → 等级，仅首次分配种族时应用一次） */
        public final Map<String, Integer> internalAttributeLevels;
        /** 伤害类型 → 基础抗性（百分比） */
        public final Map<String, Float> resistances;
        /** 基础韧性加值 */
        public final float baseToughness;
        /** 空手伤害分布（null = 不覆盖，走 unarmed_config 兜底） */
        public final Map<String, Float> unarmedDistribution;

        Race(String id, String name, String description,
             Map<String, Integer> internalAttributeLevels,
             Map<String, Float> resistances,
             float baseToughness,
             Map<String, Float> unarmedDistribution) {
            this.id = id;
            this.name = name;
            this.description = description;
            this.internalAttributeLevels = internalAttributeLevels;
            this.resistances = resistances;
            this.baseToughness = baseToughness;
            this.unarmedDistribution = unarmedDistribution;
        }
    }

    // ======================== 加载 ========================

    /** 扫描并加载全部种族（启动 / /damageoverhaul reload 时调用） */
    public static synchronized void loadAll() {
        RACES.clear();
        try {
            if (!Files.exists(RACES_DIR)) {
                Files.createDirectories(RACES_DIR);
            }
            List<Path> files;
            try (Stream<Path> stream = Files.list(RACES_DIR)) {
                files = stream.filter(p -> p.getFileName().toString().toLowerCase().endsWith(".json"))
                        .sorted(Comparator.comparing(p -> p.getFileName().toString()))
                        .toList();
            }
            if (files.isEmpty()) {
                writeDefaultRace();
                files = List.of(RACES_DIR.resolve("human.json"));
            }
            for (Path file : files) {
                String fileName = file.getFileName().toString();
                try (Reader reader = new InputStreamReader(Files.newInputStream(file), StandardCharsets.UTF_8)) {
                    JsonObject root = JsonParser.parseReader(reader).getAsJsonObject();
                    Race race = parseRace(fileName, root, file);
                    if (race != null) {
                        Race old = RACES.put(race.id, race);
                        if (old != null) {
                            LOGGER.warn("种族 id '{}' 重复定义（文件 {} 与 {}），后者覆盖前者", race.id, old.name, fileName);
                        }
                    }
                } catch (Exception e) {
                    LOGGER.error("种族配置解析失败: {} ({})", fileName, e.toString());
                }
            }
            LOGGER.info("[Race] 已加载 {} 个种族配置: {}", RACES.size(), RACES.keySet());
        } catch (IOException e) {
            LOGGER.error("[Race] 种族配置目录访问失败: {}", e.toString());
        }
    }

    /** 解析单个种族 json；缺失字段用默认值补齐并回写（自动迁移） */
    private static Race parseRace(String fileName, JsonObject root, Path file) {
        boolean needRewrite = false;

        if (!root.has("_schema_version")) {
            root.addProperty("_schema_version", SCHEMA_VERSION);
            needRewrite = true;
        }
        // id：缺省取文件名去后缀
        String id = root.has("id") && !root.get("id").getAsString().isBlank()
                ? root.get("id").getAsString().trim()
                : fileName.substring(0, fileName.length() - 5);
        if (!root.has("id")) {
            root.addProperty("id", id);
            needRewrite = true;
        }
        String name = root.has("name") ? root.get("name").getAsString() : id;
        if (!root.has("name")) {
            root.addProperty("name", name);
            needRewrite = true;
        }
        String description = root.has("description") ? root.get("description").getAsString() : "";
        if (!root.has("description")) {
            root.addProperty("description", description);
            needRewrite = true;
        }

        // 内部属性初始等级（校验属性名，未知仅告警）
        Map<String, Integer> attrLevels = new LinkedHashMap<>();
        if (root.has("internal_attribute_levels") && root.get("internal_attribute_levels").isJsonObject()) {
            for (Map.Entry<String, com.google.gson.JsonElement> e
                    : root.getAsJsonObject("internal_attribute_levels").entrySet()) {
                String attr = e.getKey();
                if (!ConfigLoader.getInternalAttributeNames().contains(attr)) {
                    LOGGER.warn("[Race] 种族 '{}' 的内部属性 '{}' 未在 internal_attributes.json 中定义（保留数据，暂不生效）", id, attr);
                }
                attrLevels.put(attr, e.getValue().getAsInt());
            }
        } else {
            root.add("internal_attribute_levels", new JsonObject());
            needRewrite = true;
        }

        // 类型抗性（校验伤害类型名，未知仅告警）
        Map<String, Float> resistances = new LinkedHashMap<>();
        if (root.has("resistances") && root.get("resistances").isJsonObject()) {
            for (Map.Entry<String, com.google.gson.JsonElement> e
                    : root.getAsJsonObject("resistances").entrySet()) {
                String type = e.getKey();
                if (!ConfigLoader.getDamageTypes().contains(type)) {
                    LOGGER.warn("[Race] 种族 '{}' 的抗性类型 '{}' 不在 damage_types.json 中（保留数据，暂不生效）", id, type);
                }
                resistances.put(type, e.getValue().getAsFloat());
            }
        } else {
            root.add("resistances", new JsonObject());
            needRewrite = true;
        }

        float baseToughness = 0f;
        if (root.has("base_toughness")) {
            baseToughness = root.get("base_toughness").getAsFloat();
        } else {
            root.addProperty("base_toughness", 0f);
            needRewrite = true;
        }

        // 空手分布（可省略/null = 走通用空手配置）
        Map<String, Float> unarmed = null;
        if (root.has("unarmed_distribution") && root.get("unarmed_distribution").isJsonObject()
                && root.getAsJsonObject("unarmed_distribution").size() > 0) {
            unarmed = new LinkedHashMap<>();
            for (Map.Entry<String, com.google.gson.JsonElement> e
                    : root.getAsJsonObject("unarmed_distribution").entrySet()) {
                String type = e.getKey();
                if (!ConfigLoader.getDamageTypes().contains(type)) {
                    LOGGER.warn("[Race] 种族 '{}' 的空手分布类型 '{}' 不在 damage_types.json 中（保留数据，暂不生效）", id, type);
                }
                unarmed.put(type, e.getValue().getAsFloat());
            }
        } else if (!root.has("unarmed_distribution")) {
            root.add("unarmed_distribution", new JsonObject());
            needRewrite = true;
        }

        if (needRewrite) {
            try {
                Files.write(file, GSON.toJson(root).getBytes(StandardCharsets.UTF_8));
                LOGGER.info("[Race] 种族配置 {} 缺少字段，已补齐默认值并回写", fileName);
            } catch (IOException e) {
                LOGGER.warn("[Race] 种族配置 {} 回写失败: {}", fileName, e.toString());
            }
        }
        return new Race(id, name, description, attrLevels, resistances, baseToughness, unarmed);
    }

    /** 文件夹为空时生成默认种族 human.json（全零兜底 + 用户编辑模板） */
    private static void writeDefaultRace() {
        try {
            JsonObject root = new JsonObject();
            root.addProperty("_schema_version", SCHEMA_VERSION);
            root.addProperty("id", "human");
            root.addProperty("name", "人类");
            root.addProperty("description", "均衡的普通种族，无任何先天加成与弱点。");
            root.add("internal_attribute_levels", new JsonObject());
            root.add("resistances", new JsonObject());
            root.addProperty("base_toughness", 0f);
            root.add("unarmed_distribution", new JsonObject());
            Path file = RACES_DIR.resolve("human.json");
            Files.write(file, GSON.toJson(root).getBytes(StandardCharsets.UTF_8));
            LOGGER.info("[Race] 种族目录为空，已生成默认种族: {}", file);
        } catch (IOException e) {
            LOGGER.error("[Race] 默认种族生成失败: {}", e.toString());
        }
    }

    // ======================== 查询 ========================

    public static synchronized Race getRace(String id) {
        return (id == null || id.isEmpty()) ? null : RACES.get(id);
    }

    public static synchronized List<Race> getAllRaces() {
        return Collections.unmodifiableList(new ArrayList<>(RACES.values()));
    }

    public static synchronized List<String> getRaceIds() {
        return List.copyOf(RACES.keySet());
    }

    /** 玩家当前种族（服务端能力解析）；无种族/种族 id 已失效返回 null */
    public static Race getPlayerRace(Player player) {
        return player.getCapability(PlayerRaceCapability.INSTANCE).resolve()
                .map(cap -> getRace(cap.getRaceId()))
                .orElse(null);
    }

    /** 玩家种族各类型基础抗性（百分比）；无种族返回 null */
    public static Map<String, Float> getPlayerRaceResistances(Player player) {
        Race race = getPlayerRace(player);
        return race != null ? race.resistances : null;
    }

    /** 玩家种族基础韧性加值；无种族返回 null */
    public static Float getPlayerRaceToughness(Player player) {
        Race race = getPlayerRace(player);
        return race != null ? race.baseToughness : null;
    }

    /** 玩家种族空手伤害分布；无种族/未配置返回 null（走通用空手配置兜底） */
    public static Map<String, Float> getPlayerUnarmedDistribution(Player player) {
        Race race = getPlayerRace(player);
        return (race != null && race.unarmedDistribution != null) ? race.unarmedDistribution : null;
    }

    // ======================== 显示名（lang 键可覆盖，检测在客户端类中） ========================

    public static String nameLangKey(String raceId) {
        return "race." + DamageOverhaulMod.MOD_ID + "." + raceId + ".name";
    }

    public static String descLangKey(String raceId) {
        return "race." + DamageOverhaulMod.MOD_ID + "." + raceId + ".desc";
    }

    // ======================== /damageoverhaul race 命令子树（挂在主命令权限2之下） ========================

    public static com.mojang.brigadier.builder.LiteralArgumentBuilder<net.minecraft.commands.CommandSourceStack> buildRaceCommand() {
        return net.minecraft.commands.Commands.literal("race")
                .then(net.minecraft.commands.Commands.literal("list")
                        .executes(ctx -> {
                            List<Race> all = getAllRaces();
                            StringBuilder sb = new StringBuilder("[DamageOverhaul] 种族列表 (" + all.size() + "):\n");
                            for (Race race : all) {
                                sb.append("  - ").append(race.id)
                                        .append(" (").append(race.name).append(")")
                                        .append(": ").append(race.description).append("\n");
                            }
                            final String msg = sb.toString();
                            ctx.getSource().sendSuccess(
                                    () -> net.minecraft.network.chat.Component.literal(msg), false);
                            return 1;
                        }))
                .then(net.minecraft.commands.Commands.literal("get")
                        .executes(ctx -> executeGet(ctx, ctx.getSource().getPlayerOrException()))
                        .then(net.minecraft.commands.Commands.argument("player",
                                        net.minecraft.commands.arguments.EntityArgument.player())
                                .executes(ctx -> executeGet(ctx,
                                        net.minecraft.commands.arguments.EntityArgument.getPlayer(ctx, "player")))))
                .then(net.minecraft.commands.Commands.literal("set")
                        .then(net.minecraft.commands.Commands.argument("race",
                                        com.mojang.brigadier.arguments.StringArgumentType.word())
                                .suggests((c, b) -> net.minecraft.commands.SharedSuggestionProvider
                                        .suggest(getRaceIds(), b))
                                .executes(ctx -> executeSet(ctx,
                                        com.mojang.brigadier.arguments.StringArgumentType.getString(ctx, "race"),
                                        ctx.getSource().getPlayerOrException()))
                                .then(net.minecraft.commands.Commands.argument("player",
                                                net.minecraft.commands.arguments.EntityArgument.player())
                                        .executes(ctx -> executeSet(ctx,
                                                com.mojang.brigadier.arguments.StringArgumentType.getString(ctx, "race"),
                                                net.minecraft.commands.arguments.EntityArgument.getPlayer(ctx, "player"))))));
    }

    private static int executeGet(com.mojang.brigadier.context.CommandContext<net.minecraft.commands.CommandSourceStack> ctx,
                                  Player player) {
        Race race = getPlayerRace(player);
        String msg = (race != null)
                ? "[DamageOverhaul] " + player.getName().getString() + " 的种族: " + race.id
                        + " (" + race.name + ") — " + race.description
                : "[DamageOverhaul] " + player.getName().getString() + " 尚未选择种族";
        final String out = msg;
        ctx.getSource().sendSuccess(() -> net.minecraft.network.chat.Component.literal(out), false);
        return 1;
    }

    private static int executeSet(com.mojang.brigadier.context.CommandContext<net.minecraft.commands.CommandSourceStack> ctx,
                                  String raceId, Player player) {
        if (!(player instanceof net.minecraft.server.level.ServerPlayer sp)) {
            ctx.getSource().sendFailure(net.minecraft.network.chat.Component.literal(
                    "[DamageOverhaul] 目标不是服务端玩家"));
            return 0;
        }
        boolean ok = com.yourname.damageoverhaul.event.RaceEvents.assignRace(sp, raceId, true);
        return ok ? 1 : 0;
    }
}
