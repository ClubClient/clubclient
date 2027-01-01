package com.club.ui.menu;

import com.club.ui.Color;
import com.club.ui.Ui;
import com.club.ui.component.UiContextImpl;
import com.club.ui.hud.ArmorElement;
import com.club.ui.hud.EffectsElement;
import com.club.ui.hud.HudElement;
import com.club.ui.hud.InfoElement;
import com.club.ui.menu.MenuContent.Module;
import java.util.ArrayList;
import java.util.List;

import static com.club.ui.menu.ClubMenuScreen.*;
import static com.club.ui.menu.MenuType.*;

/** One match keeps the normal row and leaves the other column for its controls. */
final class MenuResult {
    private final UiContextImpl ui = new UiContextImpl();
    private final ArmorElement armor = new ArmorElement();
    private final EffectsElement effects = new EffectsElement();
    private final InfoElement fps = new InfoElement();

    void build(MenuList list, Module module, Box row, boolean editing, Runnable open) {
        Box area = list.bounds();
        float left = row.x() + 8;
        float width = row.w() - 16;
        var lines = Ui.text().wrap(com.club.ui.Words.text(module.desc()), BODY, 9.5f, width);
        float y = row.bottom() + 10;
        for (String line : lines) {
            if (y + 13 > area.bottom()) break;
            list.add(null, new Box(left, y, width, 13), (b,h,f) ->
                    text(line, b.x(), b.cy(), BODY, 9.5f, MUTED), null);
            y += 13;
        }
        HudElement preview = switch (module.name()) {
            case "Armor" -> armor;
            case "Status Effects" -> editing ? null : effects;
            case "FPS" -> fps;
            default -> null;
        };
        if (preview != null && area.bottom() - y > 85) {
            Box sample = new Box(left, y + 15, width, Math.min(115, area.bottom() - y - 22));
            list.add(null, sample, (b,h,f) -> {
                var r = Ui.renderer();
                r.roundedRect(b.x(), b.y(), b.w(), b.h(), 6, FIELD);
                r.border(b.x(), b.y(), b.w(), b.h(), 6, .6f, RULE);
                text("HUD preview", b.x() + 10, b.y() + 12, BODY, 8.6f, MUTED);
                preview.preview(ui, b.cx(), b.cy() + 8, b.w() - 18, b.h() - 32);
            }, null);
        }
        if (editing && module.name().equals("Status Effects") && area.bottom() - y > 68) {
            list.add(null, new Box(left, y + 15, width, 54), (b,h,f) -> {
                text("Timer colours", b.x(), b.y() + 6, BODY, 9.5f, TEXT);
                float x = b.x() + 3;
                EffectsElement.warningFrame(Ui.renderer(), x, b.y() + 25,
                        Ui.text().width(EffectsElement.WARNING_EXAMPLE, TITLE, 10), 10, 1);
                text(EffectsElement.WARNING_EXAMPLE, x, b.y() + 25, TITLE, 10, EffectsElement.WARNING_INK);
                text("1 to 7 seconds", b.x() + 35, b.y() + 25, BODY, 9.5f, MUTED);
                text(EffectsElement.NORMAL_EXAMPLE, x, b.y() + 43, TITLE, 10, TEXT);
                text("8 seconds or more", b.x() + 35, b.y() + 43, BODY, 9.5f, MUTED);
            }, null);
        }
        if (editing || area.h() < 90) return;

        float x = area.right() - row.w() + 6;
        float w = row.w() - 12;
        List<String> options = new ArrayList<>();
        for (var setting : module.settings()) if (!options.contains(setting.label())) options.add(setting.label());
        int count = Math.min(Math.min(options.size(), 4), (int)((area.h() - 68) / 18));
        Box card = new Box(x, row.y() + 2, w, 62 + count * 18);
        list.add(null, card, (b,h,f) -> {
            var r = Ui.renderer();
            r.roundedRect(b.x(), b.y(), b.w(), b.h(), 6, FIELD);
            r.border(b.x(), b.y(), b.w(), b.h(), 6, .6f, RULE);
            text(MenuCatalog.label(module), b.x() + 12, b.y() + 15, TITLE, 11, TEXT);
            for (int i = 0; i < count; i++) {
                float cy = b.y() + 32 + 18 * i;
                r.circle(b.x() + 14, cy, 1.15f, ClubMenuScreen.menuAccent());
                text(fit(options.get(i), BODY, 9.5f, w - 34), b.x() + 22, cy, BODY, 9.5f, MUTED);
            }
        }, null);
        list.add("catalog/inspect", new Box(x + 9, card.bottom() - 29, w - 18, 21), (b,h,f) -> {
            float hot = list.motion.hover("catalog/inspect", h || f);
            Ui.renderer().roundedRect(b.x(), b.y(), b.w(), b.h(), 4, Color.lerp(ClubMenuScreen.menuSelection(), 0x59FF99BA, hot));
            center(MenuCatalog.direct(module) ? "Open" : "Open settings", b.cx(), b.cy(), BODY, 9.6f, TEXT);
            chevron(b.right() - 11, b.cy(), MUTED);
        }, open);
    }
}
