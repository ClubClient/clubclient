package com.club.modules.binds;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;
import net.minecraft.text.Text;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;

/** Find a plain binding that competes for the same key. Resolve the name in the menu's language. */
public final class KeyConflicts {
    private KeyConflicts() {}

    /** Club's own bindings — excluded from the scan; the bind namespaces already keep those unique. */
    private static final String CLUB_PREFIX = "key.club.";

    /**
     * The path vanilla's own {@code Language.create()} reads to build the default language. Measured, not
     * assumed: {@code javap -c net/minecraft/util/Language} in 1.21.1, 1.21.6, 1.21.8 and 1.21.11 all show
     * {@code ldc "/assets/minecraft/lang/en_us.json"} followed by {@code Class.getResourceAsStream}. The file
     * ships INSIDE the client jar in all four (434 / 468 / 468 / 493 KB, re-measured 2026-07-22), and it is the fallback every
     * untranslated string in the game resolves through — so if this resource were ever missing or moved, the
     * game would not reach our code to care.
     */
    private static final String VANILLA_EN_US = "/assets/minecraft/lang/en_us.json";

    /**
     * Vanilla's binding names, exactly as its own en_us.json spells them — <b>read from the game, not copied
     * from it</b>.
     *
     * <p>This used to be 34 hand-transcribed entries, and the transcription was a fair copy of 1.21.1. The
     * multiversion work is what proved a copy cannot hold: 1.21.11 renamed "Walk Forwards" to "Walk Forward"
     * and "Walk Backwards" to "Walk Backward", dropped the "(Spectators)" qualifier, and added 34 bindings
     * that did not exist when the table was written — every one of which would have fallen through to
     * {@code Text.translatable()} and printed <i>Russian in an English menu</i>, which is the single failure
     * this class exists to prevent. The table was not wrong when written; it was wrong by the time it shipped,
     * and nothing in Java could have said so.
     *
     * <p>Reading Mojang's file instead removes the drift rather than detecting it: there is no second copy to
     * disagree with the first, on any version, including the ones that do not exist yet. The names are also
     * exactly right by construction — the strings on the player's own Controls screen when that screen is in
     * English.
     *
     * <p>Loaded lazily (holder idiom) because it costs a ~0.5 MB JSON parse and a keybinding conflict is a
     * thing the player hits rarely, at menu time, never in the frame loop. Failure to read is not fatal: an
     * empty map means every name falls back exactly as an unknown mod's binding already does.</p>
     */
    private static final class Vanilla {
        static final Map<String, String> EN = load();

        private static Map<String, String> load() {
            try (InputStream in = KeyConflicts.class.getResourceAsStream(VANILLA_EN_US)) {
                if (in == null) return Map.of();
                JsonObject json = new Gson().fromJson(
                        new InputStreamReader(in, StandardCharsets.UTF_8), JsonObject.class);
                Map<String, String> out = new HashMap<>();
                for (String k : json.keySet()) {
                    if (isBindingKey(k)) out.put(k, json.get(k).getAsString());
                }
                return Map.copyOf(out);
            } catch (Exception e) {
                return Map.of();
            }
        }
    }

    /**
     * A binding ACTION's translation key — not a key NAME ({@code key.keyboard.*}, {@code key.mouse.*}) and
     * not a category header. The header prefix is itself version-dependent: 1.21.1 spells it
     * {@code key.categories.*} and 1.21.11 spells it {@code key.category.minecraft.*}, so both are excluded
     * by name. Getting this wrong costs nothing at runtime — a header is never a binding id, so a stray entry
     * would simply never be looked up — but the map is smaller and honest this way.
     */
    static boolean isBindingKey(String k) {
        return k.startsWith("key.")
                && !k.startsWith("key.keyboard")
                && !k.startsWith("key.mouse")
                && !k.startsWith("key.categories")
                && !k.startsWith("key.category.");
    }

    // 1.21.11 exposes F3+C etc. in allKeys. The C alone does not trigger a debug chord.
    static boolean standalone(String id) {
        return !id.startsWith(CLUB_PREFIX) && (!id.startsWith("key.debug.")
                || id.equals("key.debug.modifier") || id.equals("key.debug.overlay"));
    }

    public static String other(String boundTranslationKey) {
        if (boundTranslationKey == null || InputUtil.UNKNOWN_KEY.getTranslationKey().equals(boundTranslationKey)) return null;
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc == null || mc.options == null || mc.options.allKeys == null) return null;
        for (KeyBinding kb : mc.options.allKeys) {
            if (kb == null || kb.isUnbound() || !boundTranslationKey.equals(kb.getBoundKeyTranslationKey())) continue;
            String binding = id(kb);
            if (!standalone(binding)) continue;
            if (com.club.ui.Words.ru()) return Text.translatable(binding).getString();
            String english = Vanilla.EN.get(binding);
            return english != null ? english : Text.translatable(binding).getString();
        }
        return null;
    }

    public static boolean saveToolbar(String name) {
        return "Save Hotbar Activator".equals(name)
                || Text.translatable("key.saveToolbarActivator").getString().equals(name);
    }

    /**
     * A binding's identifying translation key ("key.jump", "key.club.zoom").
     *
     * <p>1.21.9 renamed {@code KeyBinding.getTranslationKey()} to {@code getId()} — the same method
     * ({@code method_1431} in both), renamed rather than replaced, measured across all eleven mappings
     * 1.21.1..1.21.11. The STRING is unchanged, which is what matters here: the names map is keyed on these
     * values and {@link #CLUB_PREFIX} is matched against them, so both keep working untouched.
     *
     * <p>Note this is {@code KeyBinding}'s method, not {@code InputUtil.Key}'s — {@code Key.getTranslationKey}
     * ("key.keyboard.k") was not touched by that rename and is still called by its own name above.
     */
    private static String id(KeyBinding kb) {
        //? if <1.21.9 {
        return kb.getTranslationKey();
        //?} else {
        /*return kb.getId();*/
        //?}
    }

    /** Test seam: the names actually parsed out of the running version's en_us.json. Already immutable. */
    public static Map<String, String> vanillaNames() {
        return Vanilla.EN;
    }
}
