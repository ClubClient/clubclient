package com.club.ui.menu;

import com.club.ui.Words;

import com.club.config.ClubConfig;
import com.club.combat.HitboxColors;
import com.club.modules.screenstretch.ScreenStretchModule;
import com.club.modules.binds.HoldKeys;
import com.club.modules.binds.KeyConflicts;
import com.club.modules.binds.ModuleBinds;
import com.club.modules.particles.ParticleCatalog;
import com.club.modules.particles.ParticleGroup;
import com.club.modules.particles.ParticleVisibility;
import com.club.modules.screenstretch.StretchPreset;
import com.club.ui.Ui;
import com.club.ui.component.DuoPaint;
import com.club.ui.Color;
import com.club.ui.menu.MenuContent.ActionSetting;
import com.club.ui.menu.MenuContent.CheckSetting;
import com.club.ui.menu.MenuContent.DropdownSetting;
import com.club.ui.menu.MenuContent.Module;
import com.club.ui.menu.MenuContent.PaletteSetting;
import com.club.ui.menu.MenuContent.Setting;
import com.club.ui.menu.MenuContent.SliderSetting;
import com.club.ui.menu.MenuContent.ToggleSetting;
import com.club.ui.theme.ClubSurfaces;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.util.InputUtil;

import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.function.BooleanSupplier;

import static com.club.ui.menu.ClubMenuScreen.*;
import static com.club.ui.text.Weight.*;
import static org.lwjgl.glfw.GLFW.*;

/** Settings rows built from live module controls and resource-backed particle entries. */
final class MenuDetails {
    private final MenuExamples example = new MenuExamples();
    private final Runnable openSprintIndicator;
    private Module module;
    private int tab;
    private Runnable undoHandReset;
    private DropdownSetting choice;
    private boolean binding, reserved;
    private long confirmUntil;
    private String keyFeedback;
    private ParticleGroup particleGroup;
    private Runnable undoParticles;

    private void bulkParticles(java.util.List<net.minecraft.util.Identifier> ids, boolean visible) {
        var changed = ids.stream().filter(id -> ParticleVisibility.isHidden(id) == visible).toList();
        if (changed.isEmpty()) return;
        ParticleVisibility.setVisible(changed, visible);
        undoParticles = () -> ParticleVisibility.setVisible(changed, !visible);
    }

    MenuDetails(Runnable openSprintIndicator) { this.openSprintIndicator = openSprintIndicator; }

    void select(Module module) {
        this.module = module;
        tab = 0;
        undoHandReset = null;
        choice = null;
        confirmUntil = 0;
        keyFeedback = null;
        example.select(module);
        cancelBinding();
    }

    void resetParticleGroup() { particleGroup = null; undoParticles = null; }
    void prepareMatch(String id) {
        if ("tab/1".equals(id)) tab = 1;
        if ("Hitboxes".equals(module.name()) && id.equals("setting/Default")) selectPalette(1);
    }

    void buildHorizon(MenuList list) {
        Box a = list.bounds();
        var top = new Box(a.right() - 48, a.y() + 2, 48, ROW);
        list.add("details/enabled", top, (b, h, f) ->
                MenuCards.paintSwitch(list, "details/enabled", b, module.enabled(), h),
                () -> module.setEnabled(!module.enabled()));
        example.build(list, new Box(a.x(), a.y() + 32, a.w(), a.h() - 32), true, 0);
    }
    void releaseTest() { example.release(); }
    void closeExample() { example.close(); }
    void paintItemExample(DrawContext context, MenuList list, float scale) { example.paintItems(context, list, scale); }

    void buildInline(MenuList list, Box bounds) { example.buildInline(list, bounds, module); }

    int popoverHeight() {
        return switch (module.name()) {
            case "Fullbright" -> 194;
            case "Hit Outline", "FPS", "Hit Distance", "Sprint Indicator", "No Bobbing", "No Fire Overlay" -> 148;
            case "Target Info" -> 192;
            case "Toggle Sprint" -> 245;
            case "Armor" -> 154;
            case "Status Effects" -> 257;
            case "Saturation", "Shulker Tooltip" -> 188;
            default -> 193;
        };
    }

    boolean capturing() { return binding; }
    private String pendingKey;
    void cancelBinding() {
        if (pendingKey != null) keyFeedback = null;
        pendingKey = null;
        binding = false;
        reserved = false;
    }

    String dismissChoice() {
        if (choice == null) return null;
        String id = "setting/" + choice.label();
        choice = null;
        return id;
    }

    boolean tick() {
        if (confirmUntil == 0 || System.nanoTime() < confirmUntil) return false;
        confirmUntil = 0;
        return true;
    }

    void capture(int key, boolean menuKey, InputUtil.Key input) {
        if (key == GLFW_KEY_UNKNOWN) return;
        if (menuKey) {
            pendingKey = null;
            reserved = true;
            return;
        }
        if (key != GLFW_KEY_ESCAPE) {
            boolean clear = key == GLFW_KEY_DELETE || key == GLFW_KEY_BACKSPACE;
            String conflict = clear ? null : relocation(input.getTranslationKey(), true);
            if (!clear && conflict == null) {
                String other = KeyConflicts.other(input.getTranslationKey());
                if (other != null) conflict = Words.ru()
                        ? "Уже назначено на «" + other + "». Нажмите ещё раз для совместного использования."
                        : "Also used by " + other + ". Repeat to share.";
            }
            if (conflict != null && !input.getTranslationKey().equals(pendingKey)) {
                pendingKey = input.getTranslationKey();
                reserved = false;
                keyFeedback = conflict;
                return;
            }
            pendingKey = null;
            keyFeedback = clear ? "Key cleared." : relocation(input.getTranslationKey(), false);
            if (HoldKeys.isHold(module.name())) HoldKeys.set(module.name(), clear ? null : input);
            else ModuleBinds.set(module.name(), clear ? null : input.getTranslationKey());
        }
        cancelBinding();
    }

    private String relocation(String key, boolean pending) {
        for (String source : List.of("Zoom", "Fullbright", "Toggle Sprint")) {
            if (source.equals(module.name())) continue;
            String bound = HoldKeys.isHold(source) ? HoldKeys.boundKey(source) : ModuleBinds.boundKey(source);
            if (key.equals(bound)) {
                if (Words.ru()) return (pending ? "Нажмите ещё раз, чтобы забрать клавишу у «" : "Клавиша перенесена из «")
                        + Words.text(source) + "».";
                return (pending ? "Repeat to take from " : "Key moved from ") + source + ".";
            }
        }
        return null;
    }

    void build(MenuList list, boolean compact) {
        var area = list.bounds();
        boolean sideBySide = example.available() && !compact && area.w() >= 338;
        float controls = sideBySide ? Math.min(231, area.w() * .45f) : area.w();
        var rows = new Rows(list, new Box(area.x(), area.y(), controls, area.h()));
        boolean keyed = ModuleBinds.hasKeyRow(module.name());
        if (keyed) addBinding(rows);
        if ("Fullbright".equals(module.name())) {
            rows.toggle("details/enabled", "Enabled", module::enabled, () -> module.setEnabled(!module.enabled()));
            rows.paragraph("Maximum brightness. Game gamma is unchanged.", MUTED);
            return;
        }
        if (!compact && !module.hasTabs() && !"Hitboxes".equals(module.name())) rows.paragraph(module.desc(), MUTED);
        String notice = MenuContent.notice(module.name());
        if (notice != null && !"Screen Stretch".equals(module.name())) rows.paragraph(notice, WARN);
        if (module.hasToggle()) rows.toggle("details/enabled", "Enabled", module::enabled,
                () -> module.setEnabled(!module.enabled()));

        if (compact && "Wear Alert".equals(module.name())) rows.paragraph(module.desc(), MUTED);
        if (compact && "Hit Outline".equals(module.name())) {
            rows.paragraph(module.desc(), MUTED);
            return;
        }
        if (compact && switch (module.name()) {
            case "FPS", "Hit Distance", "Sprint Indicator", "No Bobbing", "No Fire Overlay" -> true;
            default -> false;
        }) {
            example.buildInline(list, new Box(rows.x, rows.y + 3, rows.width, 72), module);
            return;
        }
        List<Setting> settings = module.settings();
        if (module.hasTabs()) {
            float w = rows.width / module.tabs().size();
            for (int i = 0; i < module.tabs().size(); i++) {
                int index = i;
                String label = module.tabs().get(i).label();
                rows.add("tab/" + index, new Box(rows.x + i * w, rows.y, w, ROW), (b, h, f) -> {
                    if (index == 0) {
                        float slide = list.motion.position("handSide", tab);
                        Ui.renderer().roundedRect(b.cx() + slide * w - 16, b.bottom() - 2, 32, 1.4f, .7f, ACCENT);
                    }
                    float hot = list.motion.hover("tab/" + index, h);
                    center(label, b.cx(), b.cy(), MEDIUM, 10.1f, tab == index ? TEXT : Color.lerp(MUTED, TEXT, hot));
                }, () -> { tab = index; choice = null; confirmUntil = 0; });
            }
            rows.y += ROW + 4;
            settings = module.tabs().get(tab).settings();
        }
        boolean effects = "Status Effects".equals(module.name());
        for (Setting setting : settings) {
            if (effects && setting instanceof ActionSetting) continue;
            if (setting instanceof PaletteSetting p && "Hitboxes".equals(module.name())) {
                if (p == settings.getFirst()) sharedPalette(rows, settings);
                continue;
            }
            if (setting instanceof SliderSetting s && "Offset X".equals(s.label())) {
                rows.add(null, rows.next(17), (b,h,f) -> {
                    text("Offset", b.x() + 7, b.cy(), SEMIBOLD, 10, TEXT);
                    right("-1   ·   0   ·   +1", b.right() - 7, b.cy(), REGULAR, 8.7f, MUTED);
                }, null);
            }
            addSetting(rows, setting);
        }
        if ("Toggle Sprint".equals(module.name()))
            rows.button("details/sprint-indicator", rows.next(ROW), "Sprint Indicator · Position & size", openSprintIndicator);
        if ("Hands".equals(module.name())) {
            handActions(rows);
            rows.paragraph("Click a value to reset", MUTED);
        }
        else if (module.hasReset()) {
            rows.y += 5;
            String resetLabel = switch (module.name()) {
                case "Toggle Sprint" -> "Reset key";
                case "Background FPS" -> "Reset cap to 15 FPS";
                default -> "Reset settings";
            };
            boolean confirm = true;
            rows.button("details/reset", rows.next(ROW), confirmUntil == 0 ? resetLabel : "Confirm " + resetLabel.toLowerCase(Locale.ROOT),
                    confirm ? this::reset : this::restoreDefaults);
        }
        if (example.available()) {
            float x = sideBySide ? area.x() + controls + 12 : area.x();
            float y = sideBySide ? area.y() + 2 : rows.y + 6;
            example.build(list, new Box(x, y, area.right() - x, area.h()), compact, tab);
            if (effects) {
                rows.y = y + 21 + example.compactHeight() + 32;
                addSetting(rows, settings.getLast());
            }
        }
    }

    private void handActions(Rows rows) {
        var row = rows.next(ROW);
        float w = row.w() * .52f;
        String side = module.tabs().get(tab).label().toLowerCase(Locale.ROOT);
        handButton(rows, "hands/reset", new Box(row.x(), row.y(), w, ROW),
                "Reset " + side + " hand", () -> resetHands(false));
        handButton(rows, "details/reset", new Box(row.x() + w, row.y(), row.w() - w, ROW),
                confirmUntil == 0 ? "Reset both…" : "Confirm both", () -> {
                    if (confirmUntil > System.nanoTime()) resetHands(true);
                    else confirmUntil = System.nanoTime() + 3_000_000_000L;
                });
        var apply = rows.next(23);
        handButton(rows, "hands/apply", new Box(apply.x(), apply.y(), apply.w() * .62f, apply.h()),
                tab == 0 ? "Copy right → left" : "Copy left → right", () -> {
            var h = ClubConfig.get().hands;
            var from = tab == 0 ? h.rightHand : h.leftHand;
            var to = tab == 0 ? h.leftHand : h.rightHand;
            undoHandReset = com.club.modules.hands.HandsModule.copySide(from, to);
            confirmUntil = 0;
            ClubConfig.save();
        });
        if (undoHandReset != null) handButton(rows, "hands/undo", new Box(apply.x() + apply.w() * .62f, apply.y(), apply.w() * .38f, apply.h()), "Undo", () -> {
            if (undoHandReset == null) return;
            undoHandReset.run();
            undoHandReset = null;
            confirmUntil = 0;
            ClubConfig.save();
        });
    }

    private void handButton(Rows rows, String id, Box area, String label, Runnable action) {
        rows.add(id, area, (b, h, f) -> {
            float hot = rows.list.motion.hover(id, h || f);
            boolean copy = id.equals("hands/apply");
            boolean armed = id.equals("details/reset") && confirmUntil != 0;
            actionSurface(b, hot, copy, armed);
            center(fit(label, MEDIUM, 9.3f, b.w() - 8), b.cx(), b.cy(), MEDIUM, 9.3f,
                    armed ? WARN : copy ? TEXT : Color.lerp(MUTED, TEXT, hot));
        }, action);
    }

    private void resetHands(boolean both) {
        var restore = new java.util.ArrayList<Runnable>();
        for (int i = 0; i < module.tabs().size(); i++) {
            if (!both && i != tab) continue;
            for (Setting setting : module.tabs().get(i).settings()) {
                if (!(setting instanceof SliderSetting slider)) continue;
                float previous = slider.get().get();
                restore.add(() -> slider.set().accept(previous));
                slider.set().accept(slider.label().equals("Scale") ? 1 : 0);
            }
        }
        undoHandReset = () -> restore.forEach(Runnable::run);
        confirmUntil = 0;
        ClubConfig.save();
    }

    private void addSetting(Rows rows, Setting setting) {
        String id = "setting/" + setting.label();
        switch (setting) {
            case ToggleSetting t -> {
                rows.toggle(id, t.label(), t.get(), () -> t.set().accept(!t.get().getAsBoolean()));
            }
            case CheckSetting c -> rows.toggle(id, c.label(), c.get(), () -> c.set().accept(!c.get().getAsBoolean()));
            case ActionSetting a -> {
                if (a.label().equals("Position & size")) {
                    rows.y += 5;
                    rows.position(id, a);
                } else rows.button(id, rows.next(ROW), a.label(), a.action());
            }
            case SliderSetting s -> addSlider(rows, id, s);
            case DropdownSetting d -> addChoice(rows, id, d);
            case PaletteSetting p -> addPalette(rows, id, p);
        }
    }

    private void addSlider(Rows rows, String id, SliderSetting slider) {
        boolean axis = slider.label().startsWith("Offset ");
        var b = rows.next(axis ? 32 : 39);
        float trackW = b.w() - 14;
        rows.add(null, new Box(b.x(), b.y(), b.w() - 53, 17), (rect, hover, focus) ->
            text(fit(slider.label(), MEDIUM, 10.5f, rect.w() - 8), rect.x() + 7, rect.y() + 9, MEDIUM, 10.5f, MUTED), null);
        boolean hand = module.hasTabs();
        rows.add(hand ? "zero/" + slider.label() : null, new Box(b.right() - 53, b.y(), 53, 17), (rect, hover, focus) -> {
            float value = slider.get().get();
            right((axis && value > 0 ? "+" : "") + sliderText(slider, value), rect.right() - 7, rect.cy(),
                    MEDIUM, 10.1f, hand && !hover ? ACCENT : TEXT);
        }, hand ? () -> { adjust(slider, axis ? 0 : 1); ClubConfig.save(); } : null);
        rows.list.add(id, new Box(b.x(), b.y() + 17, b.w(), 14), (rect, hover, focus) -> {
            float fraction = Math.clamp((slider.get().get() - slider.min()) / (slider.max() - slider.min()), 0, 1);
            if (axis) ClubSurfaces.offsetSlider(Ui.renderer(), rect.x() + 7, rect.cy(), trackW, fraction);
            else ClubSurfaces.menuSlider(Ui.renderer(), rect.x() + 7, rect.cy(), trackW, fraction, 2.8f, 7, ACCENT, true);
        }, null, x -> adjust(slider, slider.min() + Math.clamp((x - 7) / trackW, 0, 1) * (slider.max() - slider.min())),
                n -> { adjust(slider, slider.get().get() + slider.step() * n); ClubConfig.save(); });
        if (axis) return;
        rows.add(null, new Box(b.x(), b.y() + 28, b.w(), 11), (rect, h, f) -> {
            text(sliderText(slider, slider.min()), rect.x() + 7, rect.cy(), REGULAR, 8.2f, MUTED);
            right(sliderText(slider, slider.max()), rect.right() - 7, rect.cy(), REGULAR, 8.2f, MUTED);
            float neutral = switch (slider.label()) {
                case "Scale" -> 1;
                case "Strength" -> 4;
                case "Smoothness" -> .5f;
                default -> slider.min();
            };
            if (neutral > slider.min() && neutral < slider.max())
                center(sliderText(slider, neutral), rect.x() + 7 + trackW * (neutral - slider.min()) / (slider.max() - slider.min()),
                        rect.cy(), REGULAR, 8.2f, MUTED);
        }, null);
    }

    private static String sliderText(SliderSetting slider, float value) {
        String display = String.format(Locale.ROOT, "%.2f", value).replaceFirst("\\.?0+$", "");
        return display + switch (slider.label()) {
            case "Scale", "Strength", "Player line width" -> "×";
            case "Cap" -> " FPS";
            default -> "";
        };
    }

    private void adjust(SliderSetting s, float value) {
        if (module.hasTabs()) { undoHandReset = null; confirmUntil = 0; }
        if ("Player line width".equals(s.label())) example.previewPlayer(true);
        sliderValue(s, value);
    }

    static void sliderValue(SliderSetting slider, float raw) {
        float value = slider.min() + Math.round((raw - slider.min()) / slider.step()) * slider.step();
        slider.set().accept(Math.clamp(value, slider.min(), slider.max()));
    }

    private void duo(Rows rows, String id, DropdownSetting d, int selected) {
        boolean layout = d.label().equals("Layout");
        int active = layout ? 1 - selected : selected;
        float width = Math.min(67, (rows.width - 56) / 2);
        var row = rows.next(29);
        float start = row.right() - 5 - 2*width;
        rows.add(null, row, (b,h,f) -> {
            text(d.label(), b.x()+6, b.cy(), MEDIUM, 10.1f, TEXT);
            DuoPaint.track(start, b.cy()-12, 2*width, 24, rows.list.motion.position("duo/" + id, active));
        }, null);
        for (int i = 0; i < 2; i++) {
            int option = layout ? 1-i : i;
            String key = id + "/" + option;
            String label = d.options()[option];
            rows.add(key, new Box(start + width*i, row.y()+2.5f, width, 24), (b,h,f) -> {
                float hot = rows.list.motion.hover(key, h || f);
                int ink = option == selected ? TEXT : Color.lerp(MUTED, TEXT, hot);
                DuoPaint.option(label, b.cx(), b.cy(), width, ink);
                if (f) Ui.renderer().border(b.x()+2, b.y()+2, b.w()-4, 20, 4, .75f, ACCENT);
            }, () -> d.set().accept(option));
        }
    }

    private void addChoice(Rows rows, String id, DropdownSetting dropdown) {
        int count = dropdown.options().length;
        if (count == 0) return;
        int selected = Math.clamp(dropdown.get().getAsInt(), 0, count - 1);
        boolean ratios = "Screen Stretch".equals(module.name());
        if (count == 2 && ("Status Effects".equals(module.name()) || "Armor".equals(module.name()))) {
            duo(rows, id, dropdown, selected);
            return;
        }
        if (ratios) {
            rows.label(dropdown.label(), MUTED);
            int columns = Math.min(3, count);
            float w = rows.width / columns;
            float height = 37;
            for (int i = 0; i < count; i++) {
                int option = (i + count - 1) % count;
                Box b = new Box(rows.x + i % columns * w, rows.y + i / columns * height, w - 3, height - 2);
                rows.add(id + "/" + option, b, (rect, hover, focus) -> {
                    var renderer = Ui.renderer();
                    float active = rows.list.motion.position(id + "/" + option, option == selected ? 1 : 0);
                    float hot = rows.list.motion.hover(id + "/" + option, hover || focus);
                    int ink = Color.lerp(MUTED, TEXT, hot);
                    float cx = rect.cx();
                    {
                        float aspect = StretchPreset.values()[option].aspect();
                        if (aspect <= 0) {
                            var window = net.minecraft.client.MinecraftClient.getInstance().getWindow();
                            aspect = window.getFramebufferWidth() / (float) Math.max(1, window.getFramebufferHeight());
                        }
                        float h = Math.min(12, (rect.w() - 15) / Math.max(1f, aspect)), wt = h * aspect;
                        float x = cx - wt / 2, y = rect.y() + 10 - h / 2 - hot;
                        if (active > 0) renderer.roundedRect(x, y, wt, h, 2, Color.scaleAlpha(0x664F3643, active));
                        renderer.border(x, y, wt, h, 2, .75f + .3f * active, Color.lerp(ink, ACCENT, active));
                    }
                    if (active > 0) {
                        float line = Math.min(rect.w() - 10, 15) * active;
                        renderer.roundedRect(cx - line / 2, rect.bottom() - 2, line, 1.4f, .7f, Color.scaleAlpha(ACCENT, active));
                    }
                    center(dropdown.options()[option], cx, rect.y() + 24,
                            option == selected ? SEMIBOLD : MEDIUM, 9.3f, Color.lerp(ink, ACCENT, active));
                }, () -> dropdown.set().accept(option));
            }
            rows.y += (count + columns - 1) / columns * height + 3;
            return;
        }
        rows.value(id, dropdown.label(), dropdown.options()[selected], true,
                () -> choice = choice == dropdown ? null : dropdown);
        if (choice != dropdown) return;
        for (int i = 0; i < count; i++) {
            int option = i;
            rows.value(id + "/" + i, "    " + dropdown.options()[i], option == selected ? "Selected" : "", false, () -> {
                dropdown.set().accept(option);
                choice = null;
            });
        }
    }

    private void selectPalette(int side) {
        example.previewPlayer(side == 0);
    }

    private void sharedPalette(Rows rows, List<Setting> settings) {
        int paletteSide = example.previewingPlayer() ? 0 : 1;
        var tabs = rows.next(26);
        for (int i = 0; i < 2; i++) {
            int side = i;
            var p = (PaletteSetting) settings.get(i);
            rows.add("setting/" + p.label(), new Box(tabs.x() + i * tabs.w() / 2, tabs.y(), tabs.w() / 2 - 2, 22),
                    (b,h,f) -> {
                        boolean active = paletteSide == side;
                        var r = Ui.renderer();
                        if (side == 0) {
                            float pos = rows.list.motion.position("colorSide", paletteSide);
                            r.roundedRect(b.cx() + pos * tabs.w() / 2 - 14, b.bottom() - 2, 28, 1.4f, .7f, ACCENT);
                        }
                        float width = Ui.text().width(p.label(), MEDIUM, 9.5f);
                        r.circle(b.cx() - width / 2 - 3, b.cy() - .5f, 3.5f, HitboxColors.argb(p.get().getAsInt()));
                        center(p.label(), b.cx() + 6, b.cy() - .5f, MEDIUM, 9.5f, active || h ? TEXT : MUTED);
                    }, () -> selectPalette(side));
        }
        var p = (PaletteSetting) settings.get(paletteSide);
        addPalette(rows, "palette", p);
        rows.add(null, rows.next(18), (b,h,f) -> {
            int index = Math.clamp(p.get().getAsInt(), 0, HitboxColors.NAMES.length - 1);
            text(HitboxColors.NAMES[index], b.x() + 5, b.cy(), MEDIUM, 9, MUTED);
            right(String.format(Locale.ROOT, "#%06X", HitboxColors.argb(index) & 0xFFFFFF), b.right() - 6, b.cy(), MEDIUM, 9, MUTED);
        }, null);
    }

    private void addPalette(Rows rows, String id, PaletteSetting palette) {
        float pitch = 22;
        int perLine = Math.clamp((int) (rows.width / pitch), 1, 8);
        float w = rows.width / Math.min(perLine, Math.max(1, palette.swatchesArgb().length));
        for (int i = 0; i < palette.swatchesArgb().length; i++) {
            int value = i, color = palette.swatchesArgb()[i];
            Box slot = new Box(rows.x + (i % perLine) * w, rows.y + (i / perLine) * pitch, w, pitch);
            rows.add(id + "/" + i, slot, (b, hover, focus) -> {
                var r = Ui.renderer();
                float grow = rows.list.motion.hover(id + "/" + value, hover) * .8f;
                r.circle(b.cx(), b.cy(), Math.min(7 + grow, w / 2 - 2), color);
                if (palette.get().getAsInt() == value) {
                    int light = (color >> 16 & 255) * 3 + (color >> 8 & 255) * 6 + (color & 255);
                    checkMark(b.cx(), b.cy(), light > 1420 ? 0xFF20151E : TEXT);
                }
            }, () -> palette.set().accept(value));
        }
        rows.y += (palette.swatchesArgb().length + perLine - 1) / perLine * pitch + 4;
    }

    private void addBinding(Rows rows) {
        String name = module.name();
        boolean hold = HoldKeys.isHold(name);
        String label = hold ? "Hold key" : "Toggle key";
        boolean assigned = MenuCatalog.keyName(module) != null;
        String value = binding ? "Press a key" : Objects.requireNonNullElse(MenuCatalog.keyName(module), "Set key");
        var row = rows.next(27);
        boolean canClear = !binding && assigned;
        rows.add("details/key", new Box(row.x(), row.y(), row.w() - (canClear ? 23 : 0), 25), (b,h,f) -> {
            float w = Math.min(b.w() * .56f, Math.max(34, Ui.text().width(Words.text(value), MEDIUM, 10) + 15));
            text(fit(label, MEDIUM, 10.3f, b.w() - w - 13), b.x() + 6, b.cy(), MEDIUM, 10.3f, TEXT);
            var r = Ui.renderer();
            r.roundedRect(b.right() - w - 2, b.y() + 2, w, 20, 4, binding ? ClubSurfaces.SELECTED : 0xFF493340);
            r.border(b.right() - w - 2, b.y() + 2, w, 20, 4, .7f, binding || h ? ACCENT : 0xFF906479);
            center(fit(value, MEDIUM, 10, w - 6), b.right() - w / 2 - 2, b.cy(), MEDIUM, 10, TEXT);
        }, () -> {
            if (binding) cancelBinding();
            else { binding = true; keyFeedback = null; }
        });
        if (binding) {
            if (pendingKey != null) rows.paragraph(keyFeedback, WARN);
            else if (reserved) rows.paragraph("This key opens ClubClient.", WARN);
            rows.paragraph("Delete clears the key. Esc cancels.", MUTED);
        } else {
            if (canClear)
                rows.add("details/clear-key", new Box(row.right() - 22, row.y(), 22, 24),
                        (b,h,f) -> center("×", b.cx(), b.cy(), MEDIUM, 13, h ? ACCENT : MUTED), () -> {
                    if (hold) HoldKeys.set(name, null);
                    else ModuleBinds.set(name, null);
                    keyFeedback = "Key cleared.";
                });
            if (!assigned && hold) rows.paragraph("Assign a key to enable zoom.", MUTED);
            else if (keyFeedback != null) rows.paragraph(keyFeedback, ACCENT);
            String shadow = hold ? null : ModuleBinds.shadowedBy(name);
            String other = KeyConflicts.other(hold ? HoldKeys.boundKey(name) : ModuleBinds.boundKey(name));
            if (shadow != null) rows.paragraph(Words.ru() ? "Клавиша занята модулем «" + Words.text(shadow) + "»." : shadow + " holds this key.", WARN);
            else if (other != null) rows.paragraph(KeyConflicts.saveToolbar(other)
                    ? Words.ru() ? "В творческом режиме эта клавиша сохраняет панель." : "Also saves hotbars in Creative mode."
                    : (Words.ru() ? "Также назначено на " : "Also used by ") + other + ".", WARN);
        }
    }

    private void reset() {
        long now = System.nanoTime();
        if (confirmUntil <= now) {
            confirmUntil = now + 3_000_000_000L;
            return;
        }
        restoreDefaults();
    }

    private void restoreDefaults() {
        confirmUntil = 0;
        module.reset().run();
        if ("Toggle Sprint".equals(module.name())) ModuleBinds.set(module.name(), null);
        // Module parameters and key assignments have separate lifetimes.
        choice = null;
    }

    void buildParticles(MenuList sidebar, MenuList list, String query, Runnable resetScroll, Runnable clearSearch) {
        var rows = new Rows(list);
        var groups = new Rows(sidebar);
        groups.label("Groups", TEXT);
        var registry = ParticleCatalog.all();
        String term = query.strip().toLowerCase(Locale.ROOT);
        var filtered = registry.stream()
                .filter(p -> term.isEmpty() || (p.label() + " " + p.id() + " " + p.group().label())
                        .toLowerCase(Locale.ROOT).contains(term)).toList();
        groups.group("particles/all", "All effects", filtered.size(), particleGroup == null, () -> {
            particleGroup = null; resetScroll.run();
        });
        for (ParticleGroup group : ParticleGroup.values()) {
            long total = filtered.stream().filter(entry -> entry.group() == group).count();
            if (total == 0 && particleGroup != group) continue;
            groups.group("particles/group/" + group.name(), group.label(), total, group == particleGroup,
                    () -> { particleGroup = group; resetScroll.run(); });
        }
        var entries = filtered.stream().filter(p -> particleGroup == null || p.group() == particleGroup).toList();
        long missing = ClubConfig.get().particles.hidden.size()
                - registry.stream().filter(entry -> ParticleVisibility.isHidden(entry.id())).count();
        if (missing > 0) groups.label((Words.ru() ? "Нет в игре " : "Unavailable ") + missing, MUTED);
        if (entries.isEmpty()) {
            rows.label("No matching particles", MUTED);
            rows.button("particles/clear", rows.next(ROW), "Clear particle search", clearSearch);
            return;
        }
        if (undoParticles != null) rows.button("particles/undo", rows.next(ROW), "Undo last group change", () -> {
            undoParticles.run();
            undoParticles = null;
        });
        var found = entries.stream().map(ParticleCatalog.Entry::id).toList();
        long shown = found.stream().filter(id -> !ParticleVisibility.isHidden(id)).count();
        if (found.size() == 1) {
            rows.label((Words.ru() ? "1 совпадение из " : "1 match out of ") + registry.size() + " · " + entries.getFirst().group().label(), MUTED);
        } else {
            rows.value("particles/results", (Words.ru() ? "Видно " : "Visible ") + shown + " / " + found.size(),
                    shown == found.size() ? (Words.ru() ? "Скрыть " : "Hide ") + shown : (Words.ru() ? "Показать " : "Show ") + (found.size() - shown), false,
                    () -> bulkParticles(found, shown != found.size()));
            if (shown > 0 && shown < found.size())
                rows.button("particles/hide", rows.next(ROW), Words.ru() ? "Скрыть совпадения (" + found.size() + ")" : "Hide all " + found.size() + " matches", () -> bulkParticles(found, false));
        }
        for (ParticleGroup group : ParticleGroup.values()) {
            var members = entries.stream().filter(e -> e.group() == group).toList();
            if (members.isEmpty()) continue;
            var ids = members.stream().map(ParticleCatalog.Entry::id).toList();
            long visible = ids.stream().filter(id -> !ParticleVisibility.isHidden(id)).count();
            boolean all = visible == ids.size();
            if (ids.size() < found.size()) {
                if (ids.size() == 1) rows.label(group.label(), MUTED);
                else rows.value("group/" + group.name(), group.label() + " · " + visible + "/" + ids.size(),
                        all ? "Hide " + visible : "Show " + (ids.size() - visible), false,
                        () -> bulkParticles(ids, !all));
            }
            for (var entry : members) {
                BooleanSupplier isVisible = () -> !ParticleVisibility.isHidden(entry.id());
                String label = entry.id().getNamespace().equals("minecraft") ? entry.label()
                        : entry.label() + " · " + entry.id().getNamespace();
                rows.toggle("particle/" + entry.id(), label, isVisible,
                        () -> ParticleVisibility.setVisible(entry.id(), !isVisible.getAsBoolean()));
            }
            rows.y += 9;
        }
    }

    private static void actionSurface(Box b, float hot, boolean primary, boolean armed) {
        var r = Ui.renderer();
        int fill = primary ? 0xFF60394D : 0x60271F28;
        int line = armed ? WARN : primary ? 0xFF985F7B : 0xA3806374;
        r.roundedRect(b.x() + 2, b.y() + 2, b.w() - 4, b.h() - 4, 4,
                Color.lerp(fill, primary ? 0xFF77485D : HOVER, hot));
        r.border(b.x() + 2, b.y() + 2, b.w() - 4, b.h() - 4, 4, .6f, Color.lerp(line, ACCENT, hot));
    }

    private static final class Rows {
        final MenuList list;
        final float x, width;
        float y;

        Rows(MenuList list) { this(list, list.bounds()); }

        Rows(MenuList list, Box bounds) {
            this.list = list;
            x = bounds.x();
            y = bounds.y() + 2;
            width = bounds.w();
        }

        Box next(float height) {
            var box = new Box(x, y, width, height);
            y += height;
            return box;
        }

        void add(String id, Box box, MenuList.Paint render, Runnable action) {
            list.add(id, box, render, action);
        }

        void paragraph(String message, int color) {
            List<String> lines = Ui.text().wrap(Words.text(message), REGULAR, 9.6f, width - 12);
            float lineHeight = 13;
            add(null, next(lines.size() * lineHeight + 5), (b, hover, focus) -> {
                for (int i = 0; i < lines.size(); i++)
                    text(lines.get(i), b.x() + 6, b.y() + 7 + i * lineHeight, REGULAR, 9.6f, color);
            }, null);
        }

        void label(String title, int color) {
            add(null, next(21), (b, h, f) -> text(fit(title, MEDIUM, 9.9f, b.w() - 12),
                    b.x() + 6, b.cy(), MEDIUM, 9.9f, color), null);
        }

        void position(String id, ActionSetting action) {
            add(id, next(26), (b,h,f) -> {
                var r = Ui.renderer();
                float hot = list.motion.hover(id, h || f);
                int ink = Color.lerp(ACCENT, TEXT, hot);
                r.roundedRect(b.x()+5, b.y()+1, b.w()-10, 24, 5, 0x423F2B38);
                r.border(b.x()+5, b.y()+1, b.w()-10, 24, 5, .65f, Color.lerp(0x885E4552, ACCENT, hot));
                float x = b.x()+18, y = b.cy();
                for (int k = -1; k <= 1; k += 2) {
                    r.line(x, y, x + k*4, y, .9f, ink);
                    r.line(x, y, x, y + k*4, .9f, ink);
                    for (int j = -1; j <= 1; j += 2) {
                        r.line(x+k*4, y, x+k*2.6f, y+j*1.35f, .85f, ink);
                        r.line(x, y+k*4, x+j*1.35f, y+k*2.6f, .85f, ink);
                    }
                    r.line(b.right()-20, y+3*k, b.right()-17, y, 1, ink);
                }
                text(action.label(), x + 10, y, MEDIUM, 9.6f, ink);
            }, action.action());
        }

        void button(String id, Box box, String label, Runnable action) {
            add(id, box, (b, hover, focus) -> {
                float hot = list.motion.hover(id, hover);
                boolean armed = label.startsWith("Confirm ");
                actionSurface(b, hot, false, armed);
                center(fit(label, MEDIUM, 9.5f, b.w() - 14), b.cx(), b.cy(), MEDIUM, 9.5f,
                        armed ? WARN : Color.lerp(MUTED, TEXT, hot));
            }, action);
        }

        void toggle(String id, String label, BooleanSupplier get, Runnable action) {
            add(id, next(ROW), (b, hover, focus) -> {
                text(fit(label, MEDIUM, 10.2f, b.w() - 55), b.x() + 6, b.cy(), MEDIUM, 10.2f, TEXT);
                boolean on = get.getAsBoolean();
                MenuCards.paintSwitch(list, id, new Box(b.right() - 47, b.y() + 1, 42, b.h() - 2), on, hover);
                rule(b);
            }, action);
        }

        void group(String id, String label, long total, boolean selected, Runnable action) {
            add(id, next(ROW), (b, hover, focus) -> {
                var r = Ui.renderer();
                if (selected) {
                    r.circle(b.x() + 2.5f, b.cy(), 1.35f, ACCENT);
                }
                text(fit(label, MEDIUM, 9.9f, b.w() - 35), b.x() + 7, b.cy(), MEDIUM, 9.9f, selected || hover ? TEXT : MUTED);
                right(String.valueOf(total), b.right() - 5, b.cy(), REGULAR, 9.7f, MUTED);
            }, action);
        }

        void value(String id, String label, String value, boolean arrow, Runnable action) {
            add(id, next(ROW), (b, hover, focus) -> {
                float rightEdge = b.right() - (arrow ? 22 : 8);
                String v = fit(value, MEDIUM, 9.9f, b.w() * .52f);
                float leftWidth = rightEdge - Ui.text().width(v, MEDIUM, 9.9f) - b.x() - 14;
                text(fit(label, MEDIUM, 10.2f, leftWidth), b.x() + 6, b.cy(), MEDIUM, 10.2f, TEXT);
                float hot = list.motion.hover(id, hover);
                right(v, rightEdge, b.cy(), MEDIUM, 9.9f, Color.lerp(ACCENT, TEXT, hot));
                if (arrow) chevron(b.right() - 10 + hot * 1.5f, b.cy(), MUTED);
                rule(b);
            }, action);
        }

        private static void rule(Box b) {
            Ui.renderer().rect(b.x() + 6, b.bottom() - .55f, b.w() - 12, .55f, 0xAA503B43);
        }
    }
}
