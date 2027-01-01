package com.club.ui.menu;

import com.club.ui.Words;

import com.club.config.ArmorLayout;
import com.club.config.ClubConfig;
import com.club.modules.binds.HoldKeys;
import com.club.modules.binds.ModuleBinds;
import com.club.ui.IconGlyph;
import com.club.ui.component.widget.BoolConsumer;
import com.club.ui.menu.MenuContent.ActionSetting;
import com.club.ui.menu.MenuContent.DropdownSetting;
import com.club.ui.menu.MenuContent.Module;
import com.club.ui.menu.MenuContent.Setting;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

/** Navigation and search for the live menu. ModuleId owns the display labels. */
final class MenuCatalog {
    static final String PARTICLES = "Particles";
    enum Layout { POPOVER, PREVIEW, DATA, DIRECT }
    enum Filter {
        ALL("All modules"), VISUALS("Visuals"), HUD("HUD"), GAMEPLAY("Gameplay"), TOOLS("Tools");

        final String label;
        Filter(String label) { this.label = label; }
    }

    private record Card(Filter category, Module module) {}

    private final List<Card> cards;
    private final java.util.EnumMap<Filter, List<Module>> modulesByFilter = new java.util.EnumMap<>(Filter.class);

    MenuCatalog(Runnable openParticles, Consumer<String> openHud) {
        ClubConfig.Hud h = ClubConfig.get().hud;
        var categories = MenuContent.build(() -> openHud.accept(null));
        var byName = new LinkedHashMap<String, List<Module>>();
        for (var category : categories) byName.put(category.name(), category.modules());
        var misc = byName.get("Misc");
        var visual = new ArrayList<>(byName.get("Visuals"));
        visual.add(new Module(PARTICLES, "Choose which particle effects show up in the world.", IconGlyph.PARTICLES,
                null, null, null, List.of(new ActionSetting("Open particle list", openParticles))));
        List<Module> overlays = new ArrayList<>(List.of(
                hud("Armor", "armor", "Show equipment and its durability.", IconGlyph.ARMOR_CHEST, () -> h.armor, v -> h.armor = v, openHud,
                        new DropdownSetting("Value", new String[]{"Percent", "Count"}, () -> h.armorPercent ? 0 : 1,
                                value -> { h.armorPercent = value == 0; ClubConfig.save(); }),
                        new DropdownSetting("Layout", new String[]{"Column", "Row"}, () -> ArmorLayout.fromIndex(h.armorLayout).index(),
                                value -> { h.armorLayout = value; ClubConfig.save(); })),
                hud("Status Effects", "effects", "Show effects and how long they last.", IconGlyph.FX_GENERIC,
                        () -> h.potions, v -> h.potions = v, openHud,
                        new DropdownSetting("Layout", new String[]{"Column", "Row"}, () -> h.potionHorizontal ? 1 : 0,
                                value -> { h.potionHorizontal = value == 1; ClubConfig.save(); })),
                hud("FPS", "info", "Show the current frame rate.", IconGlyph.PERFORMANCE, () -> h.info, v -> h.info = v, openHud),
                hud("Sprint Indicator", "sprint", "Show automatic sprint mode and actual sprinting.", IconGlyph.TOGGLE_SPRINT,
                        () -> h.sprint, v -> h.sprint = v, openHud),
                hud("Target Info", "target", "Target HP below the crosshair, rounded up. Absorption is excluded.", IconGlyph.HIT_DISTANCE,
                        () -> h.target, v -> h.target = v, openHud)));
        var result = new ArrayList<Card>();
        visual.forEach(module -> result.add(new Card(Filter.VISUALS, module)));
        overlays.forEach(module -> result.add(new Card(Filter.HUD, module)));
        for (var module : byName.get("Combat")) {
            switch (module.name()) {
                case "Hit Distance" -> result.add(new Card(Filter.HUD,
                        new Module(module.name(), "Eye to nearest edge on attack. Damage is not confirmed.", module.icon(),
                                module.enabledGet(), module.enabledSet(), null,
                                List.of(new ActionSetting("Position & size", () -> openHud.accept("hitDistance"))))));
                default -> result.add(new Card(Filter.GAMEPLAY, module));
            }
        }
        for (var module : byName.get("Player")) {
            result.add(new Card(Filter.GAMEPLAY, module));
        }
        for (var module : misc) {
            var category = switch (module.name()) {
                case "Saturation", "HUD Editor" -> Filter.HUD;
                case "Wear Alert", "Shulker Tooltip" -> Filter.GAMEPLAY;
                default -> Filter.TOOLS;
            };
            result.add(new Card(category, module));
        }
        result.sort(Comparator.comparing(card -> label(card.module), String.CASE_INSENSITIVE_ORDER));
        cards = List.copyOf(result);
        // Membership stays fixed for the lifetime of this screen. Only references are cached.
        for (Filter tab : Filter.values()) modulesByFilter.put(tab, cards.stream()
                .filter(c -> tab == Filter.ALL || c.category == tab).map(Card::module).toList());
    }

    private static Module hud(String name, String id, String description, IconGlyph icon, BooleanSupplier get,
                              BoolConsumer set, Consumer<String> openHud, Setting... options) {
        var settings = new ArrayList<Setting>(List.of(options));
        settings.add(new ActionSetting("Position & size", () -> openHud.accept(id)));
        return new Module(name, description, icon, get, enabled -> {
            set.accept(enabled);
            ClubConfig.save();
        }, null, List.copyOf(settings));
    }

    String otherCategory(Module m, Filter filter) {
        if (filter != Filter.ALL) for (Card card : cards)
            if (card.module == m && card.category != filter) return card.category.label;
        return null;
    }

    List<Module> matching(Filter filter, String query) {
        String term = query.strip().toLowerCase(Locale.ROOT);
        if (term.isEmpty()) return modulesByFilter.get(filter);
        // Score once per module. An alias lookup may traverse every setting in a module.
        record Scored(Module module, int score) {}
        var found = new ArrayList<Scored>();
        for (Card card : cards) {
            int rank = rank(card.module, term);
            if (rank < 3) found.add(new Scored(card.module, 2 * rank
                    + (filter == Filter.ALL || card.category == filter ? 0 : 1)));
        }
        found.sort(Comparator.comparingInt(Scored::score));
        return found.stream().map(Scored::module).toList();
    }

    private static int rank(Module module, String term) {
        if (term.isEmpty() || label(module).equalsIgnoreCase(term) || module.name().equalsIgnoreCase(term)
                || Words.text(label(module)).equalsIgnoreCase(term)) return 0;
        if (matches(label(module), term) || module.name().toLowerCase(Locale.ROOT).contains(term)) return 1;
        return matchedSetting(module, term) != null ? 2 : 3;
    }

    private static boolean matches(String label, String term) {
        return label.toLowerCase(Locale.ROOT).contains(term)
                || Words.text(label).toLowerCase(Locale.ROOT).contains(term);
    }

    /** A search result can point to one real control, including a preset. */
    record Match(String caption, String target) {}

    static Match matchedSetting(Module module, String query) {
        String term = query.strip().toLowerCase(Locale.ROOT);
        if (term.isEmpty() || matches(label(module), term)
                || module.name().toLowerCase(Locale.ROOT).contains(term)) return null;
        for (Setting s : module.settings()) {
            if (matches(s.label(), term)) {
                if (s instanceof DropdownSetting d) return option(d, d.get().getAsInt());
                return new Match(s.label(), "setting/" + s.label());
            }
            if (s instanceof DropdownSetting d) {
                for (int i = 0; i < d.options().length; i++)
                    if (matches(d.options()[i], term)) return option(d, i);
            }
        }
        if (ModuleBinds.hasKeyRow(module.name()) && ("hold key".contains(term) && HoldKeys.isHold(module.name())
                || "toggle key".contains(term) && !HoldKeys.isHold(module.name()) || term.equals("клавиша")))
            return new Match(HoldKeys.isHold(module.name()) ? "Hold key" : "Toggle key", "details/key");
        return switch (module.name()) {
            case "Hands" -> alias(term, "Scale", "2d", "предметы", "меч", "угол", "масштаб", "положение", "item", "weapon");
            case "Animations" -> {
                var match = alias(term, "Tempo", "взмах", "удар", "swing", "темп", "attack");
                for (var swing : com.club.modules.itemview.Strike.values())
                    if (swing.ru.toLowerCase(java.util.Locale.ROOT).contains(term) || swing.en.toLowerCase(java.util.Locale.ROOT).contains(term))
                        match = new Match(Words.ru() ? swing.ru : swing.en, "move/" + swing.name());
                yield match;
            }
            case "Wear Alert" -> alias(term, "Test sound", "прочность", "звук", "износ", "оповещение", "предупреждение", "durability", "low durability", "chime", "alarm");
            case "Armor" -> alias(term, "Value", "броня", "броню", "прочность", "durability");
            case "Zoom" -> alias(term, "Strength", "зум", "приближение");
            case "Hitboxes" -> alias(term, "Player line width", "контуры", "хитбоксы");
            case "Hit Distance" -> alias(term, "Position & size", "дистанция", "дальность", "расстояние", "удар");
            case "Screen Stretch" -> alias(term, "Preset", "растяжение", "растяжка", "разрешение", "экран", "полосы", "aspect ratio");
            case "Hit Outline" -> alias(term, "Enabled", "обводка", "подсветка", "подсветка игрока", "контур", "удар", "highlight");
            case "Fullbright" -> alias(term, "Maximum brightness", "фулбрайт", "яркость", "brightness");
            case "Particles" -> alias(term, "Effects", "частицы", "effects");
            case "Saturation" -> alias(term, "Food preview", "еда", "food");
            case "Settings Transfer" -> alias(term, "Import profile", "профиль", "import", "export", "profile");
            case "HUD Editor" -> alias(term, "Position & size", "расстановка", "размер", "раскладка", "худ", "виджеты");
            case "Status Effects" -> alias(term, "Layout", "эффекты", "таймеры", "зелья", "timers");
            case "FPS" -> alias(term, "Frame rate", "фпс", "frame rate");
            case "No Hurt Cam", "No Bobbing" -> alias(term, "Camera", "камера", "качание", "тряска", "camera");
            case "Shulker Tooltip" -> alias(term, "Contents", "шалкер", "contents");
            case "Toggle Sprint", "Sprint Indicator" -> alias(term, "Sprint", "спринт");
            case "Target Info" -> alias(term, "Health", "цель", "хп", "здоровье", "health");
            case "No Fire Overlay" -> alias(term, "Flames", "огонь", "flames");
            case "Low Shield" -> alias(term, "Shield", "щит");
            case "Small Totem" -> alias(term, "Totem", "тотем");
            default -> null;
        };
    }

    private static Match alias(String term, String caption, String... words) {
        for (String word : words) if (word.contains(term)) return new Match(caption, "setting/" + caption);
        return null;
    }

    private static Match option(DropdownSetting d, int i) {
        int index = Math.clamp(i, 0, d.options().length - 1);
        return new Match(Words.text(d.label()) + " · " + Words.text(d.options()[index]),
                "setting/" + d.label() + "/" + index);
    }

    static String label(Module module) {
        if ("Appearance".equals(module.name())) return com.club.ui.Words.ru()?"Оформление":"Appearance";
        var id = ModuleId.fromKey(module.name());
        return id == null ? module.name() : id.label;
    }

    static String keyName(Module module) {
        String key = HoldKeys.isHold(module.name()) ? HoldKeys.boundKey(module.name()) : ModuleBinds.boundKey(module.name());
        return com.club.util.KeyNames.english(key);
    }

    static Layout layout(Module module) {
        return switch (module.name()) {
            case "Hit Outline", "FPS", "Hit Distance", "Sprint Indicator", "No Bobbing", "No Fire Overlay" -> Layout.POPOVER;
            case "Armor", "Fullbright", "Status Effects", "Target Info", "Shulker Tooltip", "Toggle Sprint",
                    "Small Totem", "Low Shield", "Wear Alert", "Saturation" -> Layout.POPOVER;
            case "Background FPS" -> Layout.DATA;
            case PARTICLES, "Settings Transfer", "HUD Editor" -> Layout.DIRECT;
            default -> Layout.PREVIEW;
        };
    }

    static boolean direct(Module module) { return layout(module) == Layout.DIRECT; }

    /** Positive settings use hundredth steps. Format just the significant decimals for the list. */
    static String multiplier(float value, boolean russian) {
        int scaled = Math.round(value * 100);
        int part = scaled % 100;
        if (part == 0) return scaled / 100 + "×";
        String suffix = part % 10 == 0 ? Integer.toString(part / 10) : (part < 10 ? "0" : "") + part;
        return scaled / 100 + (russian ? "," : ".") + suffix + "×";
    }

    static String summary(Module module) {
        var config = ClubConfig.get();
        return switch (module.name()) {
            case "Armor" -> Words.text(config.hud.armorPercent ? "Percent" : "Count") + " · "
                    + Words.text(ArmorLayout.fromIndex(config.hud.armorLayout) == ArmorLayout.LINE ? "Row" : "Column");
            case "Hands" -> Words.ru() ? "2D · размер, положение и угол" : "2D · size, offset and angle";
            case "Animations" -> {
                var swing = com.club.modules.itemview.Strike.named(config.strikes.style);
                yield (Words.ru() ? swing.ru : swing.en) + " · " + multiplier(config.strikes.amplitude, Words.ru());
            }
            case "FPS" -> "Frame rate on your HUD";
            case "Fullbright" -> keyName(module) == null ? "Maximum brightness" : Words.text("Toggle key") + " · " + keyName(module);
            case "Hit Outline" -> "White outline · 10 s";
            case "Hit Distance" -> "Last attempt · up to 1.5 s";
            case "Hitboxes" -> "Debug outlines · F3+B";
            case "HUD Editor" -> "Position and resize widgets";
            case PARTICLES -> config.particles.hidden.isEmpty() ? "All effects visible" : Words.ru() ? "Скрыто " + config.particles.hidden.size() : config.particles.hidden.size() + " effects hidden";
            case "Saturation" -> "Food restore preview";
            case "Screen Stretch" -> config.screenStretch.enabled && !com.club.modules.screenstretch.ScreenStretchModule.isActive()
                    ? "Auto · unchanged" : (Words.ru() ? "Формат · " : "Aspect ratio · ") + com.club.modules.screenstretch.StretchPreset
                    .fromName(config.screenStretch.preset).label();
            case "Settings Transfer" -> "Copy or import your profile";
            case "Sprint Indicator" -> !config.toggleSprint.enabled ? "Requires Toggle Sprint"
                    : MenuContent.notice("Toggle Sprint") != null ? "Idle · vanilla sprint toggle" : "Automatic sprint status";
            case "Status Effects" -> (Words.ru() ? "Раскладка · " : "Layout · ")
                    + Words.text(config.hud.potionHorizontal ? "Row" : "Column");
            case "Target Info" -> "Target HP · rounded up";
            case "Zoom" -> keyName(module) == null ? "Hold key not set"
                    : multiplier(config.zoom.factor, Words.ru()) + (Words.ru() ? " · удерживать " : " · Hold ") + keyName(module);
            case "Wear Alert" -> "Armor and held items · 10%";
            case "Low Shield" -> "Lower while blocking";
            case "Small Totem" -> "Reduce the animation";
            case "No Bobbing" -> net.minecraft.client.MinecraftClient.getInstance() != null
                    && !net.minecraft.client.MinecraftClient.getInstance().options.getBobView().getValue()
                    ? "Minecraft has bobbing off" : "Steady walking view";
            case "No Fire Overlay" -> "Hides screen flames";
            case "No Hurt Cam" -> "Removes damage tilt";
            case "Shulker Tooltip" -> "Preview box contents";
            case "Toggle Sprint" -> MenuContent.notice("Toggle Sprint") != null
                    ? "Idle · vanilla sprint toggle" : "Automatic sprinting";
            case "Background FPS" -> config.perf.backgroundFps + (Words.ru() ? " FPS в фоне" : " FPS background limit");
            default -> module.desc();
        };
    }
}
