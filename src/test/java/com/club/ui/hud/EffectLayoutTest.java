package com.club.ui.hud;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class EffectLayoutTest {
    @Test void layoutSwitchReallyChangesDirection() {
        for (float scale : new float[]{.5f, .85f, 1, 2}) {
            var row = EffectsElement.grid(5, true, 864, 540, scale);
            var col = EffectsElement.grid(5, false, 864, 540, scale);
            for (int i=0;i<5;i++) {
                assertEquals(i, row.col(i)); assertEquals(0, row.line(i));
                assertEquals(0, col.col(i)); assertEquals(i, col.line(i));
            }
        }
    }

    @Test void overflowWrapsOnTheOtherAxis() {
        var col = EffectsElement.grid(18, false, 864, 540, 2);
        var row = EffectsElement.grid(18, true, 864, 540, 2);
        assertEquals(1, col.col(col.capacity()));
        assertEquals(0, col.line(col.capacity()));
        assertTrue(col.down() * col.cellH() * 2 <= 540);
        assertEquals(1, row.line(row.capacity()));
        assertEquals(0, row.col(row.capacity()));
        assertTrue(row.across() * row.cellW() * 2 <= 864);
    }
    @Test void menuExamplesStraddleTheLiveWarningThreshold() {
        assertEquals("0:08", EffectsElement.NORMAL_EXAMPLE);
        assertEquals("0:07", EffectsElement.WARNING_EXAMPLE);
        assertEquals(EffectsElement.NORMAL_EXAMPLE, EffectsElement.time(141));
        assertEquals(EffectsElement.WARNING_EXAMPLE, EffectsElement.time(140));
        assertFalse(EffectsElement.urgent(141));
        assertTrue(EffectsElement.urgent(140));
        assertTrue(EffectsElement.urgent(1));
        assertFalse(EffectsElement.urgent(0));
        assertFalse(EffectsElement.urgent(-1));
    }

    @Test void timersStayReadableUntilExpiration() {
        assertEquals("0:01", EffectsElement.time(1));
        assertEquals("0:01", EffectsElement.time(20));
        assertEquals("0:02", EffectsElement.time(21));
        assertEquals("0:10", EffectsElement.time(200));
        assertEquals("0:11", EffectsElement.time(201));
        assertEquals("1:00", EffectsElement.time(1199));
        assertEquals("1:00", EffectsElement.time(1200));
        assertEquals("1h", EffectsElement.time(72000));
        assertEquals("1h05", EffectsElement.time(78000));
        assertEquals("1h59", EffectsElement.time(142800));
        assertEquals("∞", EffectsElement.time(-1));
    }
}
