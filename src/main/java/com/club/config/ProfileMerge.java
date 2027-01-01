package com.club.config;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import java.util.LinkedHashSet;
import java.util.Set;

/** The raw tree marks presence. Only the migrated tree supplies values. */
final class ProfileMerge {
    static final java.util.Map<String, String> POSITIONS = java.util.Map.of(
            "armor", "armorX", "effects", "potionX", "info", "infoX", "target", "targetX",
            "sprint", "sprintX", "hitDistance", "hitDistanceX");
    static String positionFor(String key) {
        if (POSITIONS.containsKey(key)) return POSITIONS.get(key);
        if (key == null || key.length() < 2) return null;
        String x = POSITIONS.get(key.substring(0, key.length() - 1));
        if (x == null) return null;
        return switch (key.charAt(key.length() - 1)) {
            case 'W' -> x;
            case 'Y', 'H' -> x.substring(0, x.length() - 1) + "Y";
            default -> null;
        };
    }
    private static final Set<String> OPTIONAL_SETTINGS = Set.of("hitOutline", "wearAlert", "lowShield", "smallTotem", "itemView", "strikes");
    private static final Set<String> OPTIONAL_HUD = Set.of("cloverTint", "cloverOpacity", "cloverTints", "cloverOpacities");
    private static final Set<String> ALLOW_EMPTY = Set.of(
            "moduleBinds", "hud.origins", "hud.cloverTints", "hud.cloverOpacities");
    private int applied;
    private final Set<String> adjusted = new LinkedHashSet<>();
    private final Set<String> skipped = new LinkedHashSet<>();

    static boolean obsolete(String path) {
        return switch (path) {
            case "uiMotion", "screenStretch.blackBars", "zoom.enabled", "hud.targetDistance", "hud.hideVanillaEffects" -> true;
            default -> false;
        };
    }

    static ClubConfig.Transfer apply(Gson gson, ClubConfig current, ClubConfig.Transfer migrated,
                                     JsonObject raw, boolean replace, float legacyScale, boolean review) {
        ProfileMerge merge = new ProfileMerge();
        JsonObject values = gson.toJsonTree(migrated.settings()).getAsJsonObject();
        boolean complete = migrated.sourceVersion() == ClubConfig.CURRENT_VERSION
                && complete(raw, gson.toJsonTree(new ClubConfig()).getAsJsonObject(), "");
        if (replace && !complete) throw new JsonParseException("Full replacement requires a complete current profile.");
        JsonObject dest = gson.toJsonTree(replace ? new ClubConfig() : current).getAsJsonObject();
        if (migrated.sourceVersion() < 3) {
            // Carry forward explicit pre-v3 fields, never synthetic position defaults.
            if (raw.has("hud") && raw.get("hud").isJsonObject()) {
                var h = raw.getAsJsonObject("hud");
                var scale = h.remove("scale");
                if (scale != null && !scale.isJsonNull()) {
                    for (String k : new String[]{"armorScale","potionScale","targetScale"})
                        if (!h.has(k)) h.add(k, scale);
                }
            }
        }
        if (raw.has("hud") && raw.get("hud").isJsonObject()) {
            JsonObject hud = raw.getAsJsonObject("hud");
            if (Integer.valueOf(0).equals(migrated.settings().hud.space)) {
                var normalized = values.getAsJsonObject("hud");
                for (String x : POSITIONS.values()) {
                    for (String k : new String[]{x, x.substring(0, x.length() - 1) + "Y"}) {
                        if (!hud.has(k) || hud.get(k).isJsonNull()) continue;
                        int coordinate = normalized.get(k).getAsInt();
                        if (coordinate >= 0) normalized.addProperty(k, Math.round(coordinate * legacyScale));
                    }
                }
            }
            var origins = dest.getAsJsonObject("hud").getAsJsonObject("origins");
            POSITIONS.forEach((widget, position) -> {
                for (String suffix : new String[]{"", "W", "Y", "H"}) {
                    String axis = positionFor(widget + suffix);
                    if (hud.has(axis) && !hud.get(axis).isJsonNull()) origins.remove(widget + suffix);
                }
            });
            if (hud.has("origins") && hud.get("origins").isJsonObject()) {
                hud.getAsJsonObject("origins").keySet().removeIf(id -> {
                    String axis = positionFor(id);
                    if (axis != null && hud.has(axis) && !hud.get(axis).isJsonNull()) return false;
                    merge.skipped.add("hud.origins." + id);
                    return true;
                });
            }
        }
        merge.copy(raw, values, dest, "");
        if (merge.applied == 0) throw new JsonParseException("No supported settings. Check the field names.");
        // Preserve local choices missing from older v17 exports.
        if (replace) {
            var local = gson.toJsonTree(current).getAsJsonObject();
            for (String name : OPTIONAL_SETTINGS)
                if (!raw.has(name)) dest.add(name, local.get(name));
            for (String name : OPTIONAL_HUD)
                if (!raw.getAsJsonObject("hud").has(name))
                    dest.getAsJsonObject("hud").add(name, local.getAsJsonObject("hud").get(name));
        }
        var cfg = gson.fromJson(dest, ClubConfig.class);
        validateBindings(migrated.settings());
        var conflicts = new java.util.ArrayList<String>();
        if (!replace && (complete || review)) reconcileKeys(cfg, current, conflicts);
        validateBindings(cfg);
        String note = merge.skipped.isEmpty() ? "" : "Skipped " + merge.skipped.size() + " · "
                + merge.skipped.iterator().next();
        if (!conflicts.isEmpty()) note = "Local key kept · " + String.join(", ", conflicts)
                + (note.isEmpty() ? "" : " · " + note);
        if (!merge.adjusted.isEmpty()) note += (note.isEmpty() ? "" : " · ") + "Adjusted "
                + merge.adjusted.size() + " · " + merge.adjusted.iterator().next();
        return new ClubConfig.Transfer(cfg, migrated.sourceVersion(), note, complete);
    }

    // A valid incoming binding can collide with a local action omitted from the source.
    private static void reconcileKeys(ClubConfig cfg, ClubConfig local, java.util.Collection<String> skipped) {
        boolean retry;
        do {
            retry = false;
            for (var entry : java.util.Map.copyOf(cfg.moduleBinds).entrySet()) {
                String name = entry.getKey(), key = entry.getValue();
                if (key.equals(local.moduleBinds.get(name))) continue;
                if (cfg.moduleBinds.entrySet().stream().noneMatch(other ->
                        !other.getKey().equals(name) && key.equals(other.getValue()))) continue;
                skipped.add(name + " (" + key.substring(key.lastIndexOf('.') + 1).toUpperCase(java.util.Locale.ROOT) + ")");
                if (local.moduleBinds.containsKey(name)) cfg.moduleBinds.put(name, local.moduleBinds.get(name));
                else cfg.moduleBinds.remove(name);
                retry = true;
            }
        } while (retry);
    }

    static ClubConfig.Transfer preserveReserved(ClubConfig.Transfer transfer, ClubConfig current,
                                                 java.util.function.Predicate<String> reserved) {
        var binds = transfer.settings().moduleBinds;
        var skipped = new java.util.ArrayList<String>();
        for (String name : java.util.List.copyOf(binds.keySet())) {
            String incoming = binds.get(name);
            if (!reserved.test(incoming) || incoming.equals(current.moduleBinds.get(name))) continue;
            skipped.add(name);
            if (current.moduleBinds.containsKey(name)) binds.put(name, current.moduleBinds.get(name));
            else binds.remove(name);
        }
        if (skipped.isEmpty()) return transfer;
        reconcileKeys(transfer.settings(), current, skipped);
        validateBindings(transfer.settings());
        String note = "Menu/Zoom key skipped · " + String.join(", ", skipped);
        if (!transfer.note().isEmpty()) note += " · " + transfer.note();
        return new ClubConfig.Transfer(transfer.settings(), transfer.sourceVersion(), note, transfer.complete());
    }

    private static boolean complete(JsonObject input, JsonObject expected, String prefix) {
        for (String k : expected.keySet()) {
            if (prefix.isEmpty() && OPTIONAL_SETTINGS.contains(k) && !input.has(k)) continue;
            if (prefix.equals("hud.") && OPTIONAL_HUD.contains(k) && !input.has(k)) continue;
            if (obsolete(prefix + k)) continue;
            if (!input.has(k) || input.get(k).isJsonNull()) return false;
            if (expected.get(k).isJsonObject() && (!input.get(k).isJsonObject()
                    || !complete(input.getAsJsonObject(k), expected.getAsJsonObject(k), prefix + k + "."))) return false;
        }
        return true;
    }

    private void copy(JsonObject raw, JsonObject values, JsonObject dest, String prefix) {
        for (String key : raw.keySet()) {
            String name = prefix + key;
            if (name.equals("version")) continue;
            if (obsolete(name)) { skipped.add(name); continue; }
            if (raw.get(key).isJsonNull() || !values.has(key)) { skipped.add(name); continue; }
            if (values.get(key).isJsonObject()) {
                if (!raw.get(key).isJsonObject()) throw new JsonParseException("Expected section " + name);
                if (raw.getAsJsonObject(key).size() == 0 && !ALLOW_EMPTY.contains(name))
                    skipped.add(name);
                copy(raw.getAsJsonObject(key), values.getAsJsonObject(key), dest.getAsJsonObject(key), name + ".");
            } else {
                if (prefix.equals("hud.") && key.equals("space")) {
                    if (values.get(key).getAsInt() != 1 || raw.keySet().stream().noneMatch(k -> k.endsWith("X") || k.endsWith("Y"))) continue;
                } else applied++;
                if (raw.get(key).isJsonPrimitive() && !raw.get(key).toString().equals(values.get(key).toString())
                        && !raw.get(key).equals(values.get(key)))
                    adjusted.add(name);
                dest.add(key, values.get(key));
            }
        }
    }

    private static void validateBindings(ClubConfig cfg) {
        var used = new java.util.HashMap<String,String>();
        for (var entry : cfg.moduleBinds.entrySet()) {
            String key = entry.getValue();
            if (key == null || !key.startsWith("key.keyboard.") || key.endsWith(".unknown"))
                throw new JsonParseException("Invalid key for " + entry.getKey());
            String prior = used.put(key, entry.getKey());
            if (prior != null) throw new JsonParseException(prior + " and " + entry.getKey() + " use the same key.");
        }
    }
}
