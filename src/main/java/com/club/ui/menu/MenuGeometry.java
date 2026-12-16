package com.club.ui.menu;

import com.club.ui.menu.ClubMenuScreen.Box;

/** Shared coordinates for the drawn panel and every hit target inside it. */
final class MenuGeometry {
    private MenuGeometry() {}

    static Box settings(Box bounds, Box anchor, float height, float preferredWidth) {
        float h = Math.min(height, bounds.h());
        float w = Math.min(preferredWidth, bounds.w());
        float gap = 9;
        float freeRight = bounds.right() - anchor.right() - gap;
        float freeLeft = anchor.x() - bounds.x() - gap;
        float room = Math.max(freeLeft, freeRight);
        if (room >= 211) {
            w = Math.min(w, room);
            float x = freeRight >= freeLeft ? anchor.right() + gap : anchor.x() - gap - w;
            return new Box(x, Math.clamp(anchor.y(), bounds.y(), Math.max(bounds.y(), bounds.bottom() - h)), w, h);
        }
        float x = Math.clamp(anchor.x(), bounds.x(), Math.max(bounds.x(), bounds.right() - w));
        float y = anchor.bottom() + 4;
        if (y + h > bounds.bottom()) y = anchor.y() - 4 - h;
        return new Box(x, Math.clamp(y, bounds.y(), Math.max(bounds.y(), bounds.bottom() - h)), w, h);
    }

    static Box toggle(Box name) {
        return new Box(name.right() - 59, name.y() + 1, 46, name.h() - 2);
    }
}
