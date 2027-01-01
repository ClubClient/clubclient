package com.club.config;

import com.google.gson.JsonParseException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class SettingsTransferTest {
    @TempDir Path temporary;

    @Test void incomingAndLocalActionsCanShareAKeyAcrossProfiles() {
        var local = new ClubConfig();
        local.moduleBinds.put("Fullbright", "key.keyboard.v");
        var other = new ClubConfig();
        other.moduleBinds.put("Toggle Sprint", "key.keyboard.v");
        other.fullbright = true;
        other.hud.style = 2;
        String raw = new com.google.gson.Gson().toJson(other);
        var merge = ClubConfig.prepareTransfer(raw, local, false);
        assertTrue(merge.note().contains("Toggle Sprint"), merge.note());
        var partial = ClubConfig.prepareTransfer("{\"moduleBinds\":{\"Toggle Sprint\":\"key.keyboard.v\"}}", local, false, 1, true);
        assertEquals(local.moduleBinds, partial.settings().moduleBinds);
        assertEquals(local.moduleBinds, merge.settings().moduleBinds);
        assertEquals(other.moduleBinds, ClubConfig.prepareTransfer(raw, local, true).settings().moduleBinds);
        var filtered = ClubConfig.selectSections(merge, local, java.util.Set.of(ClubConfig.Section.MODULES));
        assertEquals(2, filtered.settings().hud.style);
        assertFalse(filtered.settings().fullbright);
        assertTrue(merge.settings().fullbright);
        assertFalse(local.fullbright);
        other.moduleBinds.put("Fullbright", "key.keyboard.v");
        assertThrows(JsonParseException.class, () -> ClubConfig.prepareTransfer(new com.google.gson.Gson().toJson(other), local, false));
    }

    @Test void optInsAndAdjustedFieldsAreExplicit() {
        assertFalse(new ClubConfig().hitOutline);
        assertFalse(new ClubConfig().wearAlert);
        var imported = ClubConfig.prepareTransfer("{\"hitOutline\":true,\"wearAlert\":true,\"hud\":{\"style\":80}}");
        assertTrue(imported.settings().hitOutline && imported.settings().wearAlert);
        assertTrue(imported.note().contains("hud.style"));
    }

    @Test void canReviewLatestPreImportBackup() throws IOException {
        Path target = temporary.resolve("settings.json");
        assertNull(SettingsFiles.latestBackup(temporary));
        SettingsFiles.write(target, "one");
        Path first = SettingsFiles.replaceWithBackup(target, "two");
        Files.setLastModifiedTime(first, java.nio.file.attribute.FileTime.fromMillis(1));
        SettingsFiles.replaceWithBackup(target, "three");
        SettingsFiles.backup(target, "unrelated", "broken");
        assertEquals("two", SettingsFiles.read(SettingsFiles.latestBackup(temporary)));
        assertEquals("three", SettingsFiles.read(target));
    }

    @Test void retiredMotionSettingIsIgnoredAndLegacyProfilesKeepHitOutline() {
        var current = new ClubConfig();
        assertFalse(new com.google.gson.Gson().toJsonTree(current).getAsJsonObject().has("uiMotion"));
        var previous = new com.google.gson.Gson().toJsonTree(current).getAsJsonObject();
        previous.addProperty("uiMotion", false);
        previous.remove("hitOutline");
        previous.add("itemScroll", new com.google.gson.JsonObject());
        current.hitOutline = false;
        for (boolean replace : new boolean[]{true, false}) {
            var legacy = ClubConfig.prepareTransfer(previous.toString(), current, replace);
            assertTrue(legacy.complete());
            assertFalse(new com.google.gson.Gson().toJsonTree(legacy.settings()).getAsJsonObject().has("uiMotion"));
            assertFalse(legacy.settings().hitOutline);
        }
    }

    @Test void hudAppearanceIsOptionalAndInvalidValuesFallBackToFocus() {
        assertEquals(0, ClubConfig.decode("{\"version\":17,\"hud\":{\"info\":true}}", false).settings().hud.style);
        for (int value : new int[]{-7, 0, 1, 2, 45}) {
            var cfg = ClubConfig.decode("{\"version\":17,\"hud\":{\"style\":" + value + "}}", false).settings();
            assertEquals(value == 1 || value == 2 ? value : 0, cfg.hud.style);
        }
    }

    @Test void cloverControlsSurviveOlderFullAndPartialImports() {
        var current = new ClubConfig();
        assertEquals(0, current.hud.cloverTint);
        assertEquals(69, current.hud.cloverOpacity);
        var older = new com.google.gson.Gson().toJsonTree(current).getAsJsonObject();
        older.getAsJsonObject("hud").remove("cloverTint");
        older.getAsJsonObject("hud").remove("cloverOpacity");
        current.hud.cloverTint = 2;
        current.hud.cloverOpacity = 72;
        for (boolean replace : new boolean[]{true, false}) {
            var imported = ClubConfig.prepareTransfer(older.toString(), current, replace);
            assertTrue(imported.complete());
            assertEquals(2, imported.settings().hud.cloverTint);
            assertEquals(72, imported.settings().hud.cloverOpacity);
        }
        var partial = ClubConfig.prepareTransfer("""
                {"hud":{"cloverTint":1,"cloverOpacity":104}}
                """, current, false);
        assertEquals(1, partial.settings().hud.cloverTint);
        assertEquals(95, partial.settings().hud.cloverOpacity);
        var invalid = ClubConfig.prepareTransfer("""
                {"hud":{"cloverTint":8,"cloverOpacity":-1}}
                """, current, false);
        assertEquals(0, invalid.settings().hud.cloverTint);
        assertEquals(50, invalid.settings().hud.cloverOpacity);
    }

    @Test void profileReviewNamesHudStyles() {
        var old = ClubConfig.prepareTransfer("{\"version\":17,\"hud\":{\"style\":1}}").settings();
        var next = ClubConfig.prepareTransfer("{\"version\":17,\"hud\":{\"style\":2}}");
        assertEquals(java.util.List.of(new ProfileChange("HUD", "Style", "Air", "Contrast")),
                ClubConfig.transferChanges(old, next));
    }

    @Test void partialMergePreservesAbsentFieldsAndRejectsGhostSettings() {
        var before = new ClubConfig();
        before.fullbright = true;
        before.hud.armorX = 314;
        before.moduleBinds.put("Fullbright", "key.keyboard.v");
        var transfer = ClubConfig.prepareTransfer("{\"hud\":{\"style\":1}}", before, false);
        assertEquals(1, ClubConfig.transferChanges(before, transfer).size());
        assertTrue(transfer.settings().fullbright);
        assertEquals(314, transfer.settings().hud.armorX);
        assertEquals(before.moduleBinds, transfer.settings().moduleBinds);
        for (String invalid : new String[]{
                "{\"hud\":{\"colourTypo\":123}}", "{\"zoom\":{\"enabled\":false}}",
                "{\"hud\":{\"targetDistance\":30}}",
                "{\"moduleBinds\":{\"Toggle Sprint\":\"key.keyboard.v\"}}",
                "{\"itemScroll\":{\"gestures\":{\"MOVE_STACK\":\"SCROLL\"}}}"})
            assertThrows(JsonParseException.class, () -> ClubConfig.prepareTransfer(invalid, before, false));
    }

    @Test void delayedProfileReplacementSurvivesAWindowsReader() throws Exception {
        Path file = temporary.resolve("profile.json");
        SettingsFiles.write(file, "old");
        if (java.io.File.separatorChar == '\\') {
            try (var reader = java.nio.channels.FileChannel.open(file, java.nio.file.StandardOpenOption.READ,
                    com.sun.nio.file.ExtendedOpenOption.NOSHARE_DELETE)) {
                var unblock = new Thread(() -> {
                    try { Thread.sleep(60); reader.close(); }
                    catch (Exception e) { throw new RuntimeException(e); }
                });
                unblock.start();
                try { SettingsFiles.write(file, "new"); }
                finally { unblock.join(); }
            }
        } else SettingsFiles.write(file, "new");
        assertEquals("new", SettingsFiles.read(file));
        try (var files = Files.list(temporary)) { assertEquals(1, files.count()); }
    }

    @Test void permanentLockFailsWithoutDestroyingTheSavedProfile() throws Exception {
        Path file = temporary.resolve("profile.json");
        SettingsFiles.write(file, "safe");
        if (java.io.File.separatorChar == '\\') {
            try (var reader = java.nio.channels.FileChannel.open(file, java.nio.file.StandardOpenOption.READ,
                    com.sun.nio.file.ExtendedOpenOption.NOSHARE_DELETE)) {
                assertThrows(IOException.class, () -> SettingsFiles.write(file, "unsaved"));
            }
        } else assertThrows(IOException.class, () -> SettingsFiles.write(file, "x".repeat(SettingsFiles.MAX_BYTES + 1)));
        assertEquals("safe", SettingsFiles.read(file));
        try (var files = Files.list(temporary)) { assertEquals(1, files.count()); }
    }

    @Test void invalidModuleSettingsAreUsableBeforeSavingOrPreviewing() {
        String source = """
                {"version":17, "screenStretch":{"preset":null},
                 "hitboxes":{"colorA":-99,"colorB":9999,"lineWidth":"NaN"},
                 "zoom":{"factor":"NaN","smoothness":"NaN"},"perf":{"backgroundFps":900}}
                """;
        assertThrows(JsonParseException.class, () -> ClubConfig.prepareTransfer(source));
        ClubConfig cfg = ClubConfig.decode(source, false).settings();
        assertEquals("AUTO", cfg.screenStretch.preset);
        assertEquals(1f, cfg.hitboxes.lineWidth);
        assertEquals(com.club.combat.HitboxColors.ACCENT, cfg.hitboxes.colorA);
        assertEquals(com.club.combat.HitboxColors.WHITE, cfg.hitboxes.colorB);
        assertEquals(4f, cfg.zoom.factor);
        assertEquals(.5f, cfg.zoom.smoothness);
        assertEquals(60, cfg.perf.backgroundFps);
    }

    @Test void oldHandProfileLoadsAndTransfersWithOnlySupportedSettings() {
        var gson = new com.google.gson.Gson();
        var profile = gson.toJsonTree(new ClubConfig()).getAsJsonObject();
        profile.add("animations", com.google.gson.JsonParser.parseString("{\"enabled\":true,\"type\":\"VAULT\"}"));
        var keys = profile.getAsJsonObject("moduleBinds");
        keys.addProperty("Animations", "key.keyboard.r");
        keys.addProperty("Hands", "key.keyboard.h");
        keys.addProperty("Fullbright", "key.keyboard.f");
        var hud = profile.getAsJsonObject("hud");
        hud.remove("cloverTints");
        hud.remove("cloverOpacities");
        hud.addProperty("armorX", 37);
        hud.addProperty("cloverOpacity", 78);
        var hands = new com.google.gson.JsonObject();
        profile.add("hands", hands);
        hands.addProperty("enabled", true);
        for (String id : new String[]{"rightHand", "leftHand"}) {
            var side = new com.google.gson.JsonObject();
            hands.add(id, side);
            side.addProperty("scale", .5f);
            side.addProperty("offsetX", .37f);
            side.addProperty("offsetY", -.55f);
            side.addProperty("offsetZ", -.53f);
        }
        String json = profile.toString();
        for (var transfer : java.util.List.of(ClubConfig.decode(json, false),
                ClubConfig.prepareTransfer(json, new ClubConfig(), false),
                ClubConfig.prepareTransfer(json, new ClubConfig(), true))) {
            var cfg = transfer.settings();
            assertFalse(gson.toJsonTree(cfg).getAsJsonObject().has("animations"));
            assertEquals(java.util.Map.of("Fullbright", "key.keyboard.f"), cfg.moduleBinds);
            assertEquals(37, cfg.hud.armorX);
            assertEquals(78, cfg.hud.opacityFor("effects"));
            assertFalse(gson.toJsonTree(cfg).getAsJsonObject().has("hands"));
        }
    }

    @Test void retainedSettingsSurviveTheFreelookRemoval() {
        var transfer = ClubConfig.prepareTransfer("""
                {"version":15,"freelook":{"enabled":true},
                 "moduleBinds":{"Freelook":"key.keyboard.left.alt","Fullbright":"key.keyboard.f"},
                 "hud":{"armorX":34,"armorScale":1.4,"space":1,"potions":false},
                 "itemScroll":{"gestures":{"MOVE_ONE":""}}}
                """);
        var cfg = transfer.settings();
        assertEquals(15, transfer.sourceVersion());
        assertEquals(ClubConfig.CURRENT_VERSION, cfg.version);
        assertEquals(34, cfg.hud.armorX);
        assertEquals(1.4f, cfg.hud.armorScale);
        assertEquals(1, cfg.hud.space);
        assertFalse(cfg.hud.potions);
        assertTrue(cfg.hud.armorPercent);
        assertEquals(ArmorLayout.LINE.index(), cfg.hud.armorLayout);
        assertFalse(new com.google.gson.Gson().toJsonTree(cfg).getAsJsonObject().has("itemScroll"));
        assertEquals("key.keyboard.f", cfg.moduleBinds.get("Fullbright"));
        assertFalse(cfg.moduleBinds.containsKey("Freelook"));
    }

    @Test void legacyRepresentationMergesWithExplicitValues() {
        var cfg = ClubConfig.prepareTransfer("""
                {"version":2,
                 "hands":{"enabled":false,"scale":1.25,"offsetY":0.1,"rightHand":{"scale":1.6}},
                 "hud":{"armorX":24,"scale":1.3,"info":false,"targetScale":1.7}}
                """).settings();
        assertFalse(new com.google.gson.Gson().toJsonTree(cfg).getAsJsonObject().has("hands"));
        assertEquals(24, cfg.hud.armorX);
        assertEquals(1.3f, cfg.hud.armorScale);
        assertEquals(1.7f, cfg.hud.targetScale);
        assertFalse(cfg.hud.info);
        assertNull(cfg.hud.space); // partial imports do not change the live coordinate system
    }

    @Test void partialVersionlessProfilesRetainExplicitValues() {
        var cfg = ClubConfig.prepareTransfer("""
                {"screenStretch":{"preset":"R16_9"},"hud":{"armorX":77,"info":false}}
                """).settings();
        assertEquals("R16_9", cfg.screenStretch.preset);
        assertEquals(77, cfg.hud.armorX);
        assertNull(cfg.hud.space);
        assertFalse(cfg.hud.info);
    }

    @Test void brokenOrFutureProfilesCannotBeImported() {
        for (String invalid : new String[] {"[]", "{}", "{", "{\"hud\":4}",
                "{\"hud\":{\"info\":\"false\"}}", "{\"version\":2.5,\"fullbright\":true}",
                "{\"version\":17,\"hud\":true}"}) {
            assertThrows(JsonParseException.class, () -> ClubConfig.prepareTransfer(invalid), invalid);
        }
        int future = ClubConfig.CURRENT_VERSION + 1;
        String futureProfile = "{\"version\":" + future + ",\"hud\":{\"info\":false}}";
        assertThrows(JsonParseException.class, () -> ClubConfig.prepareTransfer(futureProfile));
        var opened = ClubConfig.decode(futureProfile, false);
        assertEquals(future, opened.sourceVersion());
        assertEquals(future, opened.settings().version);
    }

    @Test void retiredArmorFiltersAreIgnoredWhenUpdatingAnExistingProfile() {
        var current = new ClubConfig();
        current.hud.armorX = 77;
        var merged = ClubConfig.prepareTransfer("""
                {"hud":{"armorWornOnly":true,"armorWarning":85,"armorPercent":false}}
                """, current, false);
        assertEquals(77, merged.settings().hud.armorX);
        assertFalse(merged.settings().hud.armorPercent);
        assertEquals(java.util.List.of(new ProfileChange("HUD / Armor", "Value", "Percent", "Count")),
                ClubConfig.transferChanges(current, merged));
    }

    @Test void transferReviewListsChangedSectionsAndIgnoresSchema() {
        ClubConfig current = new ClubConfig();
        ClubConfig next = new ClubConfig();
        next.hud.armorPercent = false;
        next.noFireOverlay = !current.noFireOverlay;
        assertEquals(java.util.List.of(
                new ProfileChange("HUD / Armor", "Value", "Percent", "Count"),
                new ProfileChange("No Fire Overlay", "Enabled", "On", "Off")),
                ClubConfig.transferChanges(current, new ClubConfig.Transfer(next, 16)));
        assertTrue(ClubConfig.transferChanges(current, new ClubConfig.Transfer(current, 16)).isEmpty());
    }

    @Test void reviewShowsParticlesAndHotkeysIndividually() {
        var current = new ClubConfig();
        current.particles.hidden.add("minecraft:crit");
        var next = new ClubConfig();
        next.moduleBinds.put("Fullbright", "key.keyboard.v");
        next.particles.hidden.add("minecraft:smoke");
        var diff = ClubConfig.transferChanges(current, new ClubConfig.Transfer(next, 17));
        assertEquals(java.util.List.of(
                new ProfileChange("Hotkeys", "Fullbright", "Unbound", "v"),
                new ProfileChange("Particles", "crit", "Hidden", "Visible"),
                new ProfileChange("Particles", "smoke", "Visible", "Hidden")), diff);
    }

    @Test void reservedKeysKeepTheLocalAssignmentAndOtherChanges() {
        ClubConfig current = new ClubConfig();
        current.moduleBinds.put("Fullbright", "key.keyboard.v");
        var merged = ClubConfig.prepareTransfer("""
                {"moduleBinds":{"Fullbright":"key.keyboard.c"},"hud":{"armorPercent":false}}
                """, current, false);
        var transfer = ProfileMerge.preserveReserved(merged, current, "key.keyboard.c"::equals);
        assertEquals("key.keyboard.v", transfer.settings().moduleBinds.get("Fullbright"));
        assertTrue(transfer.note().contains("Zoom"));
        assertFalse(transfer.settings().hud.armorPercent);
        assertTrue(current.hud.armorPercent);
    }

    @Test void positionImportsNeverChangeUnrelatedAnchorsOrConvertTheWholeHud() {
        ClubConfig current = new ClubConfig();
        current.hud.space = 1;
        current.hud.origins.put("armor", 900);
        current.hud.origins.put("effects", -960);
        var transfer = ClubConfig.prepareTransfer("""
                {"hud":{"armorX":12,"space":0,"origins":{"effects":320,"bad":123}}}
                """, current, false);
        assertEquals(1, transfer.settings().hud.space);
        assertEquals(java.util.Map.of("effects", -960), transfer.settings().hud.origins);
        assertEquals(2, current.hud.origins.size());
        var old = ClubConfig.prepareTransfer("""
                {"version":2,"hud":{"armorX":12,"armorY":-1}}
                """, current, false, 1.5f);
        assertEquals(18, old.settings().hud.armorX);
        assertEquals(-1, old.settings().hud.armorY);
        assertEquals(current.hud.infoY, old.settings().hud.infoY);
        assertEquals(1, old.settings().hud.space);
        assertThrows(JsonParseException.class, () -> ClubConfig.prepareTransfer("""
                {"hud":{"origins":{"unknown":800}}}
                """));
    }

    @Test void thePreviousFileIsBackedUpBeforeReplacingIt() throws IOException {
        Path settings = temporary.resolve("club_settings.json");
        String old = "{\"version\":15}";
        String replacement = "{\"version\":16}";
        Files.writeString(settings, old);
        Path backup = SettingsFiles.replaceWithBackup(settings, replacement);
        assertEquals(old, Files.readString(backup));
        assertEquals(replacement, Files.readString(settings));
    }

    @Test void backupFailureLeavesTheCurrentFileIntact() throws IOException {
        Path settings = temporary.resolve("club_settings.json");
        String original = "{\"version\":15}";
        Files.writeString(settings, original);
        Files.writeString(temporary.resolve("club-backups"), "Block creation of the backup directory");
        assertThrows(IOException.class, () -> SettingsFiles.replaceWithBackup(settings, "{}"));
        assertEquals(original, Files.readString(settings));
    }

    @Test void importingOneAxisKeepsTheOtherReferenceAndItsSize() {
        var current = new ClubConfig();
        current.hud.space = 1;
        current.hud.armorX = 656;
        current.hud.armorY = 500;
        current.hud.origins.putAll(java.util.Map.of(
                "armor",960,"armorW",256,"armorY",540,"armorH",25,"effects",-960));
        var transfer = ClubConfig.prepareTransfer("""
                {"version":17,"hud":{"armorX":365,"space":1,"origins":{
                "armor":-800,"armorW":70,"armorY":-450,"armorH":92,"effects":720}}}
                """,current,false);
        var next = transfer.settings().hud;
        assertEquals(365, next.armorX);
        assertEquals(500, next.armorY);
        assertEquals(java.util.Map.of("armor",-800,"armorW",70,
                "armorY",540,"armorH",25,"effects",-960), next.origins);
        assertEquals(960, current.hud.origins.get("armor"));
        var old = ClubConfig.prepareTransfer("""
                {"version":17,"hud":{"armorY":-1,"space":1}}
                """,current,false).settings().hud;
        assertFalse(old.origins.containsKey("armorY"));
        assertFalse(old.origins.containsKey("armorH"));
        assertEquals(256,old.origins.get("armorW"));
    }
}
