package com.club.ui.hud;

/** Packs whole cells into tracks before the widget is scaled. Storage is reused between frames. */
final class CellLayout {
    float[] width, height, x, y;
    private float[] track;
    int w, h;

    CellLayout(int capacity) { ensure(capacity); }
    void ensure(int n) {
        if (width != null && width.length >= n) return;
        width = new float[n]; height = new float[n];
        x = new float[n]; y = new float[n]; track = new float[n];
    }

    void pack(int count, boolean row, float availableW, float availableH, float pad,
              boolean right, boolean bottom) {
        w = h = 0;
        if (count == 0) return;
        float limit = row ? availableW : availableH - 2*pad;
        float cross = 0, longest = 0;
        for (int start = 0; start < count; ) {
            int end = start;
            float used = 0, breadth = 0;
            do {
                float extent = row ? width[end] : height[end];
                if (end > start && used + extent > limit) break;
                track[end] = used;
                used += extent;
                breadth = Math.max(breadth, row ? height[end] : width[end]);
                end++;
            } while (end < count);
            for (int i = start; i < end; i++) {
                if (row) {
                    x[i] = track[i]; y[i] = cross;
                } else {
                    x[i] = cross; y[i] = pad + track[i]; width[i] = breadth;
                }
            }
            longest = Math.max(longest, used);
            cross += breadth;
            start = end;
        }
        w = (int)Math.ceil(row ? longest : cross);
        h = (int)Math.ceil((row ? cross : longest) + 2*pad);
        // Keep the reading order of an ordinary row/column. Subsequent tracks grow inwards.
        if (row && bottom && cross > height[0])
            for (int i = 0; i < count; i++) y[i] = h - y[i] - height[i];
        if (!row && right && cross > width[0])
            for (int i = 0; i < count; i++) x[i] = w - x[i] - width[i];
    }
}
