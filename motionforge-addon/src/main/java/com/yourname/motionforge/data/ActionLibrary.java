package com.yourname.motionforge.data;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;
import com.google.gson.reflect.TypeToken;
import com.yourname.motionforge.MotionForgeMod;
import net.minecraftforge.fml.loading.FMLPaths;

import java.io.IOException;
import java.lang.reflect.Type;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Loads action templates from config/motionforge/actions.json.
 * This first slice only loads and validates data; it does not apply damage or play animations yet.
 */
public final class ActionLibrary {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();
    private static final Type LIST_TYPE = new TypeToken<List<ActionTemplate>>() {}.getType();
    private static final Path FILE = FMLPaths.CONFIGDIR.get().resolve("motionforge").resolve("actions.json");
    private static Map<String, ActionTemplate> actions = Map.of();

    private ActionLibrary() {}

    public static synchronized void loadOrCreateDefault() {
        try {
            Files.createDirectories(FILE.getParent());
            if (Files.notExists(FILE)) {
                ActionTemplate template = createExample();
                Files.writeString(FILE, GSON.toJson(List.of(template)), StandardCharsets.UTF_8);
                MotionForgeMod.LOGGER.info("[MotionForge] Created example action config at {}", FILE);
            }

            List<ActionTemplate> parsed = GSON.fromJson(Files.readString(FILE, StandardCharsets.UTF_8), LIST_TYPE);
            if (parsed == null) throw new JsonParseException("Root JSON value must be an array.");

            Map<String, ActionTemplate> validated = new HashMap<>();
            List<String> rejected = new ArrayList<>();
            for (ActionTemplate action : parsed) {
                if (action == null || !action.isValid()) {
                    rejected.add(action == null ? "<null>" : String.valueOf(action.id));
                    continue;
                }
                if (validated.putIfAbsent(action.id, action) != null) {
                    rejected.add(action.id + " (duplicate id)");
                }
            }
            actions = Map.copyOf(validated);
            MotionForgeMod.LOGGER.info("[MotionForge] Loaded {} action template(s).", actions.size());
            if (!rejected.isEmpty()) {
                MotionForgeMod.LOGGER.warn("[MotionForge] Ignored invalid/duplicate action entries: {}", rejected);
            }
        } catch (IOException | JsonParseException exception) {
            MotionForgeMod.LOGGER.error("[MotionForge] Could not load {}. Keeping the current action library.", FILE, exception);
        }
    }

    public static synchronized ActionTemplate get(String id) {
        return actions.get(id);
    }

    public static synchronized Map<String, ActionTemplate> snapshot() {
        return actions;
    }

    private static ActionTemplate createExample() {
        ActionTemplate action = new ActionTemplate();
        action.id = "light_slash";
        action.category = "LIGHT_ATTACK";
        action.durationTicks = 12;
        action.damageMultiplier = 1.0f;
        action.poise = 2.0f;
        action.interruptible = true;

        ActionTemplate.HitboxKeyframe off = new ActionTemplate.HitboxKeyframe();
        off.tick = 0;
        off.active = false;

        ActionTemplate.HitboxKeyframe on = new ActionTemplate.HitboxKeyframe();
        on.tick = 4;
        on.active = true;
        on.x = 0.0f;
        on.y = 1.0f;
        on.z = 1.0f;
        on.sizeX = 0.8f;
        on.sizeY = 0.8f;
        on.sizeZ = 1.2f;

        ActionTemplate.HitboxKeyframe end = new ActionTemplate.HitboxKeyframe();
        end.tick = 8;
        end.active = false;

        action.hitboxKeyframes.add(off);
        action.hitboxKeyframes.add(on);
        action.hitboxKeyframes.add(end);
        return action;
    }
}
