package com.club.config;

import com.club.combat.HitboxColors;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.TreeSet;

/** Compare normalized profiles without touching the running client's settings. */
record ProfileChange(String group, String label, String before, String after) {
    static List<ProfileChange> between(JsonObject before, JsonObject after) {
        var result = new ArrayList<ProfileChange>();
        walk("", before, after, result);
        result.sort(Comparator.comparing(ProfileChange::group).thenComparing(ProfileChange::label));
        return List.copyOf(result);
    }

    private static void walk(String prefix, JsonObject a, JsonObject b, List<ProfileChange> out) {
        var keys = new TreeSet<>(a.keySet());
        keys.addAll(b.keySet());
        for (String key : keys) {
            String path = prefix + key;
            var old = a.get(key);
            var next = b.get(key);
            if (ProfileMerge.obsolete(path) || "hud.space".equals(path) || "version".equals(path) || java.util.Objects.equals(old, next)) continue;
            if (old != null && next != null && old.isJsonObject() && next.isJsonObject()) {
                walk(path + ".", old.getAsJsonObject(), next.getAsJsonObject(), out);
            } else if (path.equals("particles.hidden")) {
                var oldSet = ids(old);
                var nextSet = ids(next);
                var all = new TreeSet<>(oldSet);
                all.addAll(nextSet);
                for (String id : all) if (oldSet.contains(id) != nextSet.contains(id))
                    out.add(new ProfileChange("Particles", id.replaceFirst("^minecraft:", ""),
                            oldSet.contains(id) ? "Hidden" : "Visible", nextSet.contains(id) ? "Hidden" : "Visible"));
            } else {
                out.add(new ProfileChange(groupFor(path), labelFor(path), value(path, old), value(path, next)));
            }
        }
    }

    private static TreeSet<String> ids(JsonElement values) {
        var ids = new TreeSet<String>();
        if (values != null && values.isJsonArray())
            for (var item : values.getAsJsonArray()) if (item.isJsonPrimitive()) ids.add(item.getAsString());
        return ids;
    }

    private static String groupFor(String path) {
        if (path.startsWith("hud.origins.")) return "HUD / Anchors";
        if (path.startsWith("hud.")) {
            String field = path.substring(4);
            if (field.startsWith("cloverTints.") || field.startsWith("cloverOpacities."))
                field = field.substring(field.lastIndexOf('.') + 1);
            if (field.startsWith("armor")) return "HUD / Armor";
            if (field.startsWith("potion") || field.equals("effects") || field.equals("hideVanillaEffects")) return "HUD / Status Effects";
            if (field.startsWith("info")) return "HUD / FPS";
            if (field.startsWith("target")) return "HUD / Target Info";
            if (field.startsWith("sprint")) return "HUD / Sprint Indicator";
            if (field.startsWith("hitDistance")) return "HUD / Hit Distance";
            return "HUD";
        }
        if (path.startsWith("moduleBinds.")) return "Hotkeys";
        if (path.startsWith("perf.")) return "Performance";
        return words(path.split("\\.", 2)[0]);
    }

    private static String labelFor(String path) {
        if (path.startsWith("hud.cloverTints.")) return "HUD tint";
        if (path.startsWith("hud.cloverOpacities.")) return "Opacity, %";
        if (path.startsWith("hud.origins.")) {
            String id = path.substring("hud.origins.".length());
            return switch (id) {
                case "info" -> "FPS";
                case "effects" -> "Status Effects";
                default -> words(id);
            };
        }
        if (!path.contains(".")) return "Enabled";
        return switch (path) {
            case "hud.armorPercent" -> "Value";
            case "hud.cloverTint" -> "HUD tint";
            case "hud.cloverOpacity" -> "Opacity, %";
            case "hud.potionHorizontal", "hud.armorLayout" -> "Layout";
            case "hitboxes.colorA" -> "On player";
            case "hitboxes.colorB" -> "Default";
            case "screenStretch.preset" -> "Preset";
            case "zoom.factor" -> "Strength";
            default -> {
                String field = path.substring(path.lastIndexOf('.') + 1);
                if (path.startsWith("hud.")) field = field.replaceFirst("^(armor|potions?|target|info|sprint|hitDistance)", "");
                yield field.isBlank() ? "Enabled" : words(field);
            }
        };
    }

    private static String words(String key) {
        String s = key.replace('_', ' ').replaceAll("([a-z])([A-Z])", "$1 $2");
        if (s.isBlank()) return "Unknown";
        return s.substring(0, 1).toUpperCase(Locale.ROOT) + s.substring(1);
    }

    private static String value(String path, JsonElement v) {
        if (path.startsWith("hud.origins.")) {
            if (path.endsWith("W") || path.endsWith("H"))
                return v == null || v.isJsonNull() ? "Default" : v.getAsString();
            if (path.endsWith("Y")) {
                if (v == null || v.isJsonNull() || v.getAsInt() == 0) return "Top";
                return (v.getAsInt() < 0 ? "Center · " : "Bottom · ") + Math.abs(v.getAsInt());
            }
            if (v == null || v.isJsonNull() || v.getAsInt() == 0) return "Left";
            return (v.getAsInt() < 0 ? "Center · " : "Right · ") + Math.abs(v.getAsInt());
        }
        if (v == null || v.isJsonNull()) return path.startsWith("moduleBinds.") ? "Unbound" : "Default";
        if (!v.isJsonPrimitive()) return v.toString();
        String raw = v.getAsString();
        if (path.startsWith("hud.cloverTints.")) path = "hud.cloverTint";
        if (path.startsWith("hud.cloverOpacities.")) path = "hud.cloverOpacity";
        return switch (path) {
            case "hud.style" -> switch (v.getAsInt()) { case 1 -> "Air"; case 2 -> "Contrast"; default -> "Clover"; };
            case "hud.cloverTint" -> switch (v.getAsInt()) { case 1 -> "Plum"; case 2 -> "Cherry"; default -> "Graphite"; };
            case "hud.cloverOpacity" -> raw + "%";
            case "hud.armorPercent" -> v.getAsBoolean() ? "Percent" : "Count";
            case "hud.potionHorizontal" -> v.getAsBoolean() ? "Row" : "Column";
            case "hud.armorLayout" -> ArmorLayout.fromIndex(v.getAsInt()) == ArmorLayout.LINE ? "Row" : "Column";
            case "hitboxes.colorA", "hitboxes.colorB" -> HitboxColors.NAMES[Math.clamp(v.getAsInt(), 0, HitboxColors.NAMES.length - 1)];
            case "screenStretch.preset" -> raw.equals("AUTO") ? "Auto" : raw.replaceFirst("^R", "").replace('_', ':');
            case "zoom.factor", "hitboxes.lineWidth" -> raw + "×";
            case "perf.backgroundFps" -> raw + " FPS";
            default -> v.getAsJsonPrimitive().isBoolean() ? v.getAsBoolean() ? "On" : "Off"
                    : raw.isEmpty() ? "Unbound" : raw.replaceFirst("^key\\.keyboard\\.", "");
        };
    }
}
