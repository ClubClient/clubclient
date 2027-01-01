package com.club.config;

import com.google.gson.Gson;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class HudGlassTransferTest {
    private static final Gson GSON = new Gson();
    private static final List<String> IDS = List.of("info", "sprint", "armor", "effects", "hitDistance");

    @Test void sparseOverridesUseBothLegacyDefaultsAndSurviveDiskRoundTrip(@TempDir Path temp) throws IOException {
        var old = ClubConfig.decode("""
                {"version":17,"hud":{"cloverTint":1,"cloverOpacity":78,"infoX":143,
                "potionHorizontal":true,"armorPercent":false,"armorLayout":0,"potionScale":1.4,
                "origins":{"info":960,"infoW":60}}}
                """, false).settings();
        for (String id : IDS) {
            assertEquals(1, old.hud.tintFor(id));
            assertEquals(78, old.hud.opacityFor(id));
        }
        assertTrue(old.hud.cloverTints.isEmpty());
        assertTrue(old.hud.cloverOpacities.isEmpty());
        Path path = temp.resolve("club_settings.json");
        for (String changed : IDS) {
            var cfg = ClubConfig.decode(GSON.toJson(old), false).settings();
            cfg.hud.cloverOpacities.put(changed, 52);
            assertEquals(1, cfg.hud.tintFor(changed));
            cfg.hud.cloverTints.put(changed, 2);
            SettingsFiles.write(path, GSON.toJson(cfg));
            var loaded = ClubConfig.decode(SettingsFiles.read(path), false).settings().hud;
            for (String id : IDS) {
                assertEquals(changed.equals(id) ? 2 : 1, loaded.tintFor(id));
                assertEquals(changed.equals(id) ? 52 : 78, loaded.opacityFor(id));
            }
            assertEquals(old.hud.origins, loaded.origins);
            assertEquals(143, loaded.infoX);
            assertEquals(1.4f, loaded.potionScale);
            assertTrue(loaded.potionHorizontal);
            assertFalse(loaded.armorPercent);
            assertEquals(0, loaded.armorLayout);
        }
    }

    @Test void mergingOneValueKeepsOtherOverridesAndReviewIdentifiesTheWidget() {
        var local = new ClubConfig();
        local.hud.cloverOpacities.put("armor", 78);
        local.hud.cloverTints.put("effects", 2);
        var merged = ClubConfig.prepareTransfer("""
                {"hud":{"cloverOpacities":{"info":57},"cloverTints":{"sprint":1}}}
                """, local, false);
        assertEquals(Map.of("info", 57, "armor", 78), merged.settings().hud.cloverOpacities);
        assertEquals(Map.of("sprint", 1, "effects", 2), merged.settings().hud.cloverTints);
        assertEquals(List.of(
                new ProfileChange("HUD / FPS", "Opacity, %", "Default", "57%"),
                new ProfileChange("HUD / Sprint Indicator", "HUD tint", "Default", "Plum")),
                ClubConfig.transferChanges(local, merged));
        assertEquals(Map.of("armor", 78), local.hud.cloverOpacities);
    }

    @Test void olderCompleteProfilesLeaveNewFieldsIntactAndExplicitReplacementCanClearThem() {
        var local = new ClubConfig();
        local.hud.cloverOpacities.put("effects", 64);
        local.hud.cloverTints.put("armor", 1);
        var profile = GSON.toJsonTree(new ClubConfig()).getAsJsonObject();
        var replaced = ClubConfig.prepareTransfer(profile.toString(), local, true);
        assertTrue(replaced.settings().hud.cloverTints.isEmpty());
        assertTrue(replaced.settings().hud.cloverOpacities.isEmpty());
        profile.getAsJsonObject("hud").remove("cloverTints");
        profile.getAsJsonObject("hud").remove("cloverOpacities");
        for (boolean replace : new boolean[]{true, false}) {
            var merged = ClubConfig.prepareTransfer(profile.toString(), local, replace);
            assertTrue(merged.complete());
            assertEquals(local.hud.cloverTints, merged.settings().hud.cloverTints);
            assertEquals(local.hud.cloverOpacities, merged.settings().hud.cloverOpacities);
        }
    }

    @Test void invalidEntriesCannotReachTheRendererOrBreakUndoSnapshots() {
        var h = ClubConfig.decode("""
                {"hud":{"cloverTint":2,"cloverTints":{"hitDistance":null,"info":9,"target":2,"armor":1},
                "cloverOpacities":{"info":null,"foreign":66,"effects":-10,"sprint":122}}}
                """, false).settings().hud;
        assertEquals(Map.of("armor",1), Map.copyOf(h.cloverTints));
        assertEquals(2, h.tintFor("info"));
        assertEquals(Map.of("effects",50,"sprint",95), Map.copyOf(h.cloverOpacities));
        var empty = ClubConfig.decode("""
                {"hud":{"cloverTints":null,"cloverOpacities":null}}
                """, false).settings().hud;
        assertEquals(0, empty.tintFor("info"));
        assertEquals(69, empty.opacityFor("sprint"));
    }
}
