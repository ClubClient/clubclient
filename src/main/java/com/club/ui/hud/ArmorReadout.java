package com.club.ui.hud;

import com.club.ui.theme.ClubSurfaces;

/** Shared by the HUD and menu sample. Never round a reading up across a color boundary. */
public final class ArmorReadout {
    private ArmorReadout() {}
    static final int LOW = 0xFFFF777E, WARN = 0xFFFFD664;

    public static int percent(int left, int max) {
        if (max <= 0) return -1;
        if (left <= 0) return 0;
        // Keep color boundaries intact, but never show 10% before the chime threshold.
        long scaled = 100L * left;
        int percent = Math.clamp(scaled / max, 1, 100);
        return percent == 10 && scaled > 10L * max ? 11 : percent;
    }

    public static int color(int percent) {
        return color(percent, ClubSurfaces.TEXT, WARN, LOW);
    }

    static int cloverColor(int percent) {
        return color(percent, HudPaint.READING, 0xFFFFD189, 0xFFFF929C);
    }

    private static int color(int percent, int normal, int warning, int low) {
        if (percent < 0 || percent >= 60) return normal;
        return percent < 25 ? low : warning;
    }
}
