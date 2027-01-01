package com.club.ui.hud;

/** Unscaled Club canvas units. A single reading and a one-entry list have the same height. */
final class CloverLayout {
    private CloverLayout() {}

    static final int HEIGHT = 15, STEP = 13;
    static final float LIST_PAD = (HEIGHT - STEP) * .5f;
    static final int ICON = 11, LEFT = 3, RIGHT = 4;
    static final int SPRINT_TEXT_X = LEFT + ICON;
    static final float NUMBER = 9f, UNIT = 7.5f;
    static final float ICON_GAP = 1f, UNIT_GAP = 2f;
    static final float RADIUS = 4f;
    static final int CORNER = 8;

    static float textX(boolean icon) {
        return icon ? LEFT + ICON + ICON_GAP : RIGHT;
    }

    static int lineWidth(boolean icon, float textWidth) {
        return (int) Math.ceil(textX(icon) + textWidth + RIGHT);
    }

    static int meterWidth(boolean icon, float numberWidth, float unitWidth) {
        return lineWidth(icon, numberWidth + UNIT_GAP + unitWidth);
    }

    static int sprintWidth(float readyWidth, float runningWidth) {
        return (int) Math.ceil(SPRINT_TEXT_X + Math.max(readyWidth, runningWidth) + RIGHT);
    }

    static int farEdge(int canvasSize, int size) {
        return canvasSize - CORNER - size;
    }

    /** Join only the two untouched corner widgets, without changing either saved position. */
    static boolean joinStatus(HudElement fps, HudElement sprint, int screenWidth,
                              java.util.List<HudElement> widgets, int[][] obstacles, int count) {
        if (!fps.cfgEnabled() || !sprint.cfgEnabled()
                || fps.cfgX() != CORNER || fps.cfgY() != CORNER
                || fps.xLeft() != CORNER || fps.yTop() != CORNER
                || sprint.cfgX() >= 0 || sprint.cfgY() >= 0
                || fps.cfgScale() != sprint.cfgScale() || fps.effectiveScale() != sprint.effectiveScale()
                || fps.height() != sprint.height()) return false;
        int x = CORNER + (int) fps.width(), y = CORNER;
        int w = (int) sprint.width(), h = (int) sprint.height();
        if (x + w > screenWidth - HudSnap.MARGIN) return false;
        for (int i = 0; i < count; i++)
            if (HudSnap.overlaps(x, y, w, h, obstacles[i])) return false;
        for (var widget : widgets) {
            if (widget == fps || widget == sprint || !widget.cfgEnabled()) continue;
            if (widget.xLeft() < x + w && widget.xLeft() + widget.width() > x
                    && widget.yTop() < y + h && widget.yTop() + widget.height() > y) return false;
        }
        sprint.layout(x, y, w, h);
        return true;
    }
}
