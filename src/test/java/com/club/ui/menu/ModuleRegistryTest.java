package com.club.ui.menu;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class ModuleRegistryTest {
    @Test void allModuleLabelsAreDocumentedAndKeysAreUnique() throws Exception {
        Set<String> documented = Files.readAllLines(Path.of("README.md")).stream()
                .filter(row -> row.startsWith("| **"))
                .map(row -> row.substring(4, row.indexOf("**", 4))).collect(Collectors.toSet());
        for (ModuleId id : ModuleId.values()) {
            assertSame(id, ModuleId.fromKey(id.key));
            assertTrue(documented.contains(id.label), id.label);
            assertTrue(id.available(true));
            assertEquals(id != ModuleId.BACKGROUND_FPS, id.available(false));
        }
        assertEquals("HUD Layout", ModuleId.fromKey("HUD Editor").label);
    }

    @Test void everyReleasedHudHasAccessToVanillaObstacles() throws Exception {
        for (String root : new String[]{"", "versions/1.21.6/", "versions/1.21.8/", "versions/1.21.11/"}) {
            var file = Path.of(root, "src/main/resources/club.mixins.json");
            var mixins = com.google.gson.JsonParser.parseString(Files.readString(file)).getAsJsonObject().getAsJsonArray("client");
            for (String key : Set.of("ChatHudAccess", "InGameHudAccess", "BossBarHudAccess"))
                assertTrue(mixins.contains(new com.google.gson.JsonPrimitive(key)), file + " lacks " + key);
        }
    }
}
