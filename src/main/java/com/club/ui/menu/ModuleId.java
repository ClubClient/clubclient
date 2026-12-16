package com.club.ui.menu;

import java.util.Arrays;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/** Persistent names predate translations. Labels can change without renaming stored hotkeys. */
public enum ModuleId {
    ANIMATIONS("Animations"), ARMOR("Armor"), BACKGROUND_FPS("Background FPS"), FPS("FPS"),
    FULLBRIGHT("Fullbright"), HANDS("Hands"), HIT_DISTANCE("Hit Distance"), HITBOXES("Hitboxes"),
    HUD_LAYOUT("HUD Editor", "HUD Layout"), HIT_OUTLINE("Hit Outline"), LOW_SHIELD("Low Shield"),
    NO_BOBBING("No Bobbing"), NO_FIRE("No Fire Overlay"), NO_HURT_CAM("No Hurt Cam"),
    PARTICLES("Particles"), SATURATION("Saturation"), SCREEN_STRETCH("Screen Stretch"),
    SETTINGS_TRANSFER("Settings Transfer"), SHULKER_TOOLTIP("Shulker Tooltip"), SMALL_TOTEM("Small Totem"),
    SPRINT_INDICATOR("Sprint Indicator"), EFFECTS("Status Effects"), TARGET("Target Info"),
    TOGGLE_SPRINT("Toggle Sprint"), WEAR_ALERT("Wear Alert"), ZOOM("Zoom");

    public final String key, label;
    ModuleId(String key) { this(key, key); }
    ModuleId(String key, String label) { this.key = key; this.label = label; }

    private static final Map<String, ModuleId> BY_KEY = Arrays.stream(values())
            .collect(Collectors.toUnmodifiableMap(id -> id.key, Function.identity()));

    public static ModuleId fromKey(String key) { return BY_KEY.get(key); }
    public boolean available(boolean backgroundFps) { return this != BACKGROUND_FPS || backgroundFps; }
}
