package com.club.ui.menu;

import com.club.ui.menu.ClubMenuScreen.Box;

/** Shared coordinates for the drawn panel and every hit target inside it. */
final class MenuGeometry {
    static final float MIN_SIDE_WIDTH = 211;

    private MenuGeometry() {}

    static Box settings(Box bounds, Box anchor, float height, float preferredWidth) {
        float h = Math.min(height, bounds.h());
        float w = Math.min(preferredWidth, bounds.w());
        float gap = 9;
        float freeRight = bounds.right() - anchor.right() - gap;
        float freeLeft = anchor.x() - bounds.x() - gap;
        float room = Math.max(freeLeft, freeRight);
        if (room >= MIN_SIDE_WIDTH) {
            w = Math.min(w, room);
            float x = freeRight >= freeLeft ? anchor.right() + gap : anchor.x() - gap - w;
            return new Box(x, Math.clamp(anchor.y(), bounds.y(), Math.max(bounds.y(), bounds.bottom() - h)), w, h);
        }
        float x = Math.clamp(anchor.x(), bounds.x(), Math.max(bounds.x(), bounds.right() - w));
        float y = anchor.bottom() + 4;
        if (y + h > bounds.bottom()) y = anchor.y() - 4 - h;
        return new Box(x, Math.clamp(y, bounds.y(), Math.max(bounds.y(), bounds.bottom() - h)), w, h);
    }

    /** Centre a popover within whole visible rows, leaving equal clearance above and below. */
    static Box alignToRows(Box panel, Box rows, float pitch) {
        int slots = (int) Math.ceil(panel.h() / pitch);
        float margin = (pitch * slots - panel.h()) / 2;
        if (slots * pitch > rows.h()) return panel;
        int last = Math.round(rows.h() / pitch) - slots;
        int row = Math.clamp(Math.round((panel.y() - rows.y() - margin) / pitch), 0, last);
        return new Box(panel.x(), rows.y() + row * pitch + margin, panel.w(), panel.h());
    }

    static boolean overlaps(Box a, Box b) {
        return a.x() < b.right() && b.x() < a.right() && a.y() < b.bottom() && b.y() < a.bottom();
    }

    static Box toggle(Box name) {
        // Keep the thumb easy to hit without turning the whitespace by the title into a switch.
        return new Box(name.right() - 47, name.y(), 32, name.h());
    }

    static Box titleTarget(Box row, boolean toggle) {
        float right = toggle ? toggle(row).x() : arrow(row).x();
        return new Box(row.x(), row.y(), right - row.x(), row.h());
    }

    static Box arrow(Box name) {
        return new Box(name.right() - 15, name.y(), 15, name.h());
    }
}
