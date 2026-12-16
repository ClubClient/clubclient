package com.club.ui.menu;

import com.club.ui.Color;
import com.club.ui.IconGlyph;
import com.club.ui.Ui;
import com.club.ui.component.SwitchPaint;
import com.club.ui.component.UiContextImpl;
import com.club.ui.menu.MenuContent.Module;

import static com.club.ui.menu.ClubMenuScreen.*;
import static com.club.ui.text.Weight.*;

/** Catalogue rows with independent settings and switch targets. */
final class MenuCards {
    private final UiContextImpl ui = new UiContextImpl();
    private final long opened = System.nanoTime();

    private float categoryAt = -1;

    void changedCategory() {
        categoryAt = (System.nanoTime() - opened) / 1_000_000_000f;
    }

    void beginPaint() {
        ui.setTime((System.nanoTime() - opened) / 1_000_000_000f);
    }

    void add(MenuList list, Module module, int rowIndex, Box row, String match, boolean editing, Runnable open) {
        String label = MenuCatalog.label(module);
        boolean builtIn = !module.hasToggle() && !MenuCatalog.direct(module) && !label.equals("Zoom");
        String toggle = toggleId(module.name());
        // Resolve dynamic values in the paint callback, which only runs for visible rows.
        // The switch, added last, owns its hit area. The rest of the row includes the far chevron.
        Box nameBox = new Box(row.x() + 1, row.y() + 1, row.w() - 3, row.h() - 3);
        String name = nameId(module.name());
        list.add(name, nameBox, (box, hover, focus) -> {
            float hot = list.motion.hover(name, hover || focus);
            var r = Ui.renderer();
            if (editing || hot > 0) {
                float emphasis = editing ? 1 : hot;
                r.roundedRect(box.x(), box.y(), box.w(), box.h(), 4,
                        editing ? 0xFF59243F : Color.scaleAlpha(Color.withAlpha(ACCENT, 38), hot));
                r.roundedRect(box.x(), box.cy() - 9 * emphasis, 1.7f, 18 * emphasis, .8f,
                        Color.scaleAlpha(ACCENT, emphasis));
            }
            if (box.bottom() + 3 < list.bounds().bottom())
                r.rect(box.x() + 4, box.bottom() + 1, box.w() - 7, .5f, 0x99504A5A);
            float active = list.motion.position("switch/" + toggle, module.enabled() || builtIn ? 1 : 0);
            float iconX = box.x() + 11.5f;
            int tint = Color.lerp(Color.lerp(0xFF9297AA, ACCENT, .45f + .55f * active), TEXT, hot * .38f);
            int title = Color.lerp(module.hasToggle() ? 0xFFC6C4CE : TEXT, TEXT, active);
            if (IconGlyph.available()) {
                float elapsed = ui.time() - categoryAt;
                float reveal = elapsed > .3f ? 1 :
                        com.club.ui.motion.Curves.DECELERATE.apply((elapsed - .016f * Math.min(rowIndex, 7)) / .18f);
                float size = 9 + 4 * reveal + 1.6f * hot;
                tint = Color.lerp(0xFF656779, tint, reveal);
                module.icon().draw(ui, iconX - size / 2, box.cy() - size / 2, size, Color.scaleAlpha(tint, r.currentOpacity()));
            }
            else center(label.substring(0, 1), iconX, box.cy(), MEDIUM, 10, tint);
            if (focus) r.border(box.x(), box.y(), box.w(), box.h(), 5, .85f, ACCENT);
            float cueWidth = editing ? 52 : module.hasToggle() ? 59 : builtIn ? 65 : label.equals("Zoom") ? 18 : 46;
            float textWidth = box.w() - 26 - cueWidth;
            text(fit(label, SEMIBOLD, 10, textWidth), box.x() + 24, box.cy() - 5, SEMIBOLD, 10,
                    Color.lerp(title, TEXT, hot));
            text(fit(match == null ? MenuCatalog.summary(module) : match, REGULAR, 8.3f, textWidth),
                    box.x() + 24, box.cy() + 6, REGULAR, 8.3f, match == null ? 0xFFA8A8BD : ACCENT);
            if (editing) {
                right("Editing", box.right() - 8, box.cy(), MEDIUM, 8.7f, ACCENT);
            } else if (open != null) {
                if (MenuCatalog.direct(module) || builtIn)
                    right(builtIn ? "Always on" : "Open", box.right() - 17, box.cy(), MEDIUM, 8.5f, builtIn ? SwitchPaint.ON : MUTED);
                chevron(box.right() - 7 + hot * 2, box.cy(), Color.lerp(MUTED, TEXT, hot));
            }
        }, open);
        if (!module.hasToggle() || editing) return;

        var target = MenuGeometry.toggle(nameBox);
        list.add(toggle, target, (box, hover, focus) -> {
            paintSwitch(list, toggle, box, module.enabled(), hover || focus);
        }, () -> module.setEnabled(!module.enabled()));
    }

    static void paintSwitch(MenuList list, String id, Box b, boolean on, boolean hover) {
        float amount = list.motion.position("switch/" + id, on ? 1 : 0);
        SwitchPaint.draw(Ui.renderer(), Ui.text(), b.right() - 2, b.cy(), on, amount,
                list.motion.hover(id, hover), false);
    }

    static void paintState(Box b, String value, float active, boolean hover) {
        var r = Ui.renderer();
        if (active > 0) r.roundedRect(b.cx() - 10, b.bottom() - 2, 20, 1.3f, .65f, Color.scaleAlpha(ACCENT, active));
        center(value, b.cx(), b.cy(), MEDIUM, 8.9f, hover ? TEXT : Color.lerp(MUTED, TEXT, active));
    }
}
