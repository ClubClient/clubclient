package com.club.ui.text;

import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.*;

class HealthDigitsTest {
    private static final String BASE = "/assets/club/ui/font/msdf/health";

    private static MsdfMetrics load() throws Exception {
        try (var in = HealthDigitsTest.class.getResourceAsStream(BASE + ".json")) {
            assertNotNull(in);
            return MsdfMetrics.parse(new String(in.readAllBytes(), StandardCharsets.UTF_8));
        }
    }

    @Test void tenDigitsHaveEqualAdvanceAndScaleOnBothRenderers() throws Exception {
        var font = load();
        for (int d = '0'; d <= '9'; d++) {
            var glyph = font.get(d);
            assertNotNull(glyph);
            assertTrue(glyph.hasBounds);
            assertEquals(font.advanceOf('0'), glyph.advance);
            assertEquals((glyph.pr - glyph.pl) / ((glyph.u1 - glyph.u0) * font.atlasW),
                    (glyph.pt - glyph.pb) / ((glyph.v1 - glyph.v0) * font.atlasH), .00001f);
        }
        assertEquals(font.width("11", 7.64f), font.width("88", 7.64f));
        assertEquals(font.width("100", 11.75f), font.width("999", 11.75f));
    }

    @Test void cellsHaveInkAndClearMarginsForLinearFiltering() throws Exception {
        var font = load();
        try (var in = getClass().getResourceAsStream(BASE + ".png")) {
            assertNotNull(in);
            var atlas = ImageIO.read(in);
            assertEquals(font.atlasW, atlas.getWidth());
            assertEquals(font.atlasH, atlas.getHeight());
            for (int d = '0'; d <= '9'; d++) {
                var g = font.get(d);
                int l = Math.round(g.u0 * font.atlasW), t = Math.round(g.v0 * font.atlasH);
                int r = Math.round(g.u1 * font.atlasW), b = Math.round(g.v1 * font.atlasH);
                int inside = 0;
                for (int y = t; y < b; y++) for (int x = l; x < r; x++) {
                    int value = atlas.getRGB(x, y) & 255;
                    if (x == l || x == r-1 || y == t || y == b-1) assertEquals(0, value);
                    if (value >= 128) inside++;
                }
                assertTrue(inside > (b - t) * (r - l) * .1);
            }
        }
    }
}
