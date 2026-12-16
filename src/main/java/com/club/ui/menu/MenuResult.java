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
import static com.club.ui.text.Weight.*;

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
        var lines = Ui.text().wrap(com.club.ui.Words.text(module.desc()), REGULAR, 9.5f, width);
        float y = row.bottom() + 10;
        for (String line : lines) {
            if (y + 13 > area.bottom()) break;
            list.add(null, new Box(left, y, width, 13), (b,h,f) ->
                    text(line, b.x(), b.cy(), REGULAR, 9.5f, MUTED), null);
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
                r.roundedRect(b.x(), b.y(), b.w(), b.h(), 6, 0xFF322733);
                r.border(b.x(), b.y(), b.w(), b.h(), 6, .6f, 0xFF503B4A);
                text("HUD preview", b.x() + 10, b.y() + 12, MEDIUM, 8.6f, MUTED);
                preview.preview(ui, b.cx(), b.cy() + 8, b.w() - 18, b.h() - 32);
            }, null);
        }
        if (editing && module.name().equals("Status Effects") && area.bottom() - y > 68) {
            list.add(null, new Box(left, y + 15, width, 54), (b,h,f) -> {
                text("Timer colours", b.x(), b.y() + 6, MEDIUM, 9.5f, TEXT);
                text("0:08", b.x(), b.y() + 25, SEMIBOLD, 10, 0xFFFF868C);
                text("10 seconds or less", b.x() + 35, b.y() + 25, REGULAR, 9.5f, MUTED);
                text("1:24", b.x(), b.y() + 43, SEMIBOLD, 10, TEXT);
                text("More than 10 seconds", b.x() + 35, b.y() + 43, REGULAR, 9.5f, MUTED);
            }, null);
        }
        if (editing || area.h() < 90) return;

        float x = area.right() - row.w() + 6;
        float w = row.w() - 12;
        List<String> options = new ArrayList<>();
        for (var tab : module.tabs()) options.add(tab.label() + " hand");
        for (var setting : module.settings()) if (!options.contains(setting.label())) options.add(setting.label());
        int count = Math.min(Math.min(options.size(), 4), (int)((area.h() - 68) / 18));
        Box card = new Box(x, row.y() + 2, w, 62 + count * 18);
        list.add(null, card, (b,h,f) -> {
            var r = Ui.renderer();
            r.roundedRect(b.x(), b.y(), b.w(), b.h(), 6, 0xFF31242D);
            r.border(b.x(), b.y(), b.w(), b.h(), 6, .6f, 0xFF584252);
            text(MenuCatalog.label(module), b.x() + 12, b.y() + 15, SEMIBOLD, 11, TEXT);
            for (int i = 0; i < count; i++) {
                float cy = b.y() + 32 + 18 * i;
                r.circle(b.x() + 14, cy, 1.15f, ACCENT);
                text(fit(options.get(i), REGULAR, 9.5f, w - 34), b.x() + 22, cy, REGULAR, 9.5f, MUTED);
            }
        }, null);
        list.add("catalog/inspect", new Box(x + 9, card.bottom() - 29, w - 18, 21), (b,h,f) -> {
            float hot = list.motion.hover("catalog/inspect", h || f);
            Ui.renderer().roundedRect(b.x(), b.y(), b.w(), b.h(), 4, Color.lerp(0xFF623C50, 0xFF85556A, hot));
            center(MenuCatalog.direct(module) ? "Open" : "Open settings", b.cx(), b.cy(), MEDIUM, 9.6f, TEXT);
            chevron(b.right() - 11, b.cy(), MUTED);
        }, open);
    }
}
