package com.club.ui.component;

import com.club.ui.Color;
import com.club.ui.Ui;
import com.club.ui.text.TextStyle;
import com.club.ui.text.Weight;

/** Shared two-option control for the HUD editor and module popovers. */
public final class DuoPaint {
    private DuoPaint() {}

    public static void track(float x, float y, float width, float height, float position) {
        var r = Ui.renderer();
        r.roundedRect(x, y, width, height, 5, 0xFF14151F);
        r.roundedRect(x + 2 + position * width / 2, y + 2, width / 2 - 4, height - 4, 4, 0xFF843653);
    }

    public static void option(String label, float cx, float cy, float width, int color) {
        var r = Ui.renderer();
        String translated = com.club.ui.Words.text(label);
        float size = Math.min(9.2f, (width - 18) * 9.2f / Ui.text().width(translated, Weight.SEMIBOLD, 9.2f));
        float left = cx - (Ui.text().width(translated, Weight.SEMIBOLD, size) + 13) / 2;
        float x = left + 4.5f;
        int ink = Color.scaleAlpha(color, r.currentOpacity());
        if (label.equals("Row") || label.equals("Column")) {
            for (int j = -1; j <= 1; j++) {
                if (label.equals("Row")) r.roundedRect(x + 3*j - .8f, cy-3.5f, 1.6f, 7, .6f, color);
                else r.roundedRect(x-3.5f, cy + 3*j - .8f, 7, 1.6f, .6f, color);
            }
        } else {
            String symbol = label.equals("Percent") ? "%" : "#";
            Ui.text().draw(symbol, x - Ui.text().width(symbol, Weight.MEDIUM, 10.5f)/2,
                    cy - Ui.text().lineHeight(Weight.MEDIUM, 10.5f)/2, TextStyle.of(Weight.MEDIUM, 10.5f, ink));
        }
        Ui.text().draw(translated, left+13, cy - Ui.text().lineHeight(Weight.SEMIBOLD, size)/2,
                TextStyle.of(Weight.SEMIBOLD, size, ink));
    }
}
