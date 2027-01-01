package com.club.ui.hud;

import com.club.ui.text.MsdfMetrics;
import com.club.ui.text.Charset;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class CompactLayoutTest {
    @Test void visibleTimeAndWarningUseSameBoundary() {
        for (int ticks=-1; ticks<=1200; ticks++) {
            int value = ticks<=0 ? 0 : (ticks+19)/20;
            assertEquals(value, EffectsElement.seconds(ticks));
            assertEquals(value>=1 && value<=7, EffectsElement.urgent(ticks));
        }
        assertEquals("0:08", EffectsElement.time(141));
        assertEquals("0:07", EffectsElement.time(140));
        assertEquals("0:01", EffectsElement.time(1));
        assertEquals("0:59", EffectsElement.time(1180));
        assertEquals("1:00", EffectsElement.time(1181));
        assertEquals("∞", EffectsElement.time(-1));
        assertEquals(1, EffectsElement.opacity(0));
        assertEquals(.5f, EffectsElement.opacity(75_000_000));
        assertTrue(EffectsElement.opacity(149_000_000)>0);
        assertEquals(0, EffectsElement.opacity(150_000_000));
        assertEquals(0, EffectsElement.opacity(Long.MAX_VALUE));
    }

    private static MsdfMetrics clover() throws Exception {
        return atlas("clover");
    }

    private static MsdfMetrics atlas(String name) throws Exception {
        String path = "/assets/club/ui/font/msdf/" + name + ".json";
        try (var stream = CompactLayoutTest.class.getResourceAsStream(path)) {
            assertNotNull(stream);
            return MsdfMetrics.parse(new String(stream.readAllBytes(), StandardCharsets.UTF_8));
        }
    }

    @Test void bothCloverWeightsCoverBothLanguagesAndUseTabularDigits() throws Exception {
        verifyAtlas("clover", clover());
        verifyAtlas("clover-medium", atlas("clover-medium"));
    }

    private void verifyAtlas(String name, MsdfMetrics face) throws Exception {
        int bounded = 0;
        try (var in = getClass().getResourceAsStream("/assets/club/ui/font/msdf/" + name + ".png")) {
            assertNotNull(in);
            var image = javax.imageio.ImageIO.read(in);
            assertEquals(face.atlasW, image.getWidth());
            assertEquals(face.atlasH, image.getHeight());
        }
        for (int cp = 0; cp <= 0x221E; cp++) {
            if (!Charset.contains(cp) && cp != 0x221E) continue;
            var g = face.get(cp);
            assertNotNull(g, "Missing code point " + cp);
            assertTrue(g.advance > 0);
            if (cp == ' ' || cp == 0xA0) continue;
            assertTrue(g.hasBounds);
            assertTrue(0 <= g.u0 && g.u0 < g.u1 && g.u1 <= 1);
            assertTrue(0 <= g.v0 && g.v0 < g.v1 && g.v1 <= 1);
            assertEquals((g.pr - g.pl) * 64, (g.u1 - g.u0) * face.atlasW, .001f);
            assertEquals((g.pt - g.pb) * 64, (g.v1 - g.v0) * face.atlasH, .001f);
            bounded++;
        }
        assertEquals(Charset.GLYPH_COUNT - 2 + 1, bounded);
        for (int digit = '0'; digit <= '9'; digit++) assertEquals(.6f, face.advanceOf(digit));
        assertEquals(face.width("1:11", 9), face.width("8:08", 9));
    }

    @Test void fpsAndSprintKeepTheSameJoinedBoundsAcrossStateChanges() throws Exception {
        var face = clover();
        float unit = atlas("clover-medium").width("FPS", CloverLayout.UNIT);
        float ready = face.width("Авто", SprintElement.CLOVER_TEXT);
        float running = face.width("Бег", SprintElement.CLOVER_TEXT);
        int sprint = CloverLayout.sprintWidth(ready, running);
        assertEquals(38, sprint);
        assertEquals(sprint, CloverLayout.sprintWidth(running, ready));
        float field = face.width(InfoElement.CLOVER_FIELD, CloverLayout.NUMBER);
        int[] widths = {51, 51, 51, 51, 51, 57, 57};
        String[] readings = {"0", "48", "99", "100", "144", "1000", "11"};
        for (int i = 0; i < readings.length; i++) {
            field = Math.max(field, face.width(readings[i], CloverLayout.NUMBER));
            int fps = CloverLayout.meterWidth(true, field, unit);
            assertEquals(widths[i], fps);
            assertEquals(widths[i] - 11, CloverLayout.meterWidth(false, field, unit));
            assertEquals(i < 5 ? 89 : 95, fps + sprint);
        }
        assertEquals(15, CloverLayout.HEIGHT);
    }

    @Test void hitDistanceFitsTwoIntegerDigitsWithoutAddingAnExtraDecimal() throws Exception {
        var face = clover();
        float field = face.width(HitDistanceElement.CLOVER_FIELD, CloverLayout.NUMBER);
        assertEquals(face.width("99.99", CloverLayout.NUMBER), field);
        for (double d : new double[]{0, 3.14, 9.99, 10, 99.99}) {
            String reading = HitDistanceElement.numberText(d);
            assertEquals(2, reading.length() - reading.indexOf('.') - 1);
            assertTrue(face.width(reading, CloverLayout.NUMBER) <= field);
        }
    }

    @Test void effectColumnFitsLevelsAndLetsShorterTimersReclaimSpace() throws Exception {
        var face = clover();
        float timer = face.width("2:19", CloverLayout.NUMBER);
        float level = atlas("clover-medium").width("III", EffectsElement.LEVEL_SIZE);
        assertEquals("", EffectsElement.cloverLevel("", 0));
        assertEquals("I", EffectsElement.cloverLevel("", level));
        assertEquals("II", EffectsElement.cloverLevel("II", level));
        assertEquals("13", EffectsElement.cloverLevel("13", level));
        assertEquals(28, EffectsElement.cloverWidth(0, face.width("∞", CloverLayout.NUMBER)));
        assertEquals(41, EffectsElement.cloverWidth(0, timer));
        assertEquals(55, EffectsElement.cloverWidth(level, face.width("10:08", CloverLayout.NUMBER)));
        assertEquals(50, EffectsElement.cloverWidth(level, timer));
        assertEquals(41, 3 * CloverLayout.STEP + 2 * CloverLayout.LIST_PAD);
        assertEquals(CloverLayout.HEIGHT, CloverLayout.STEP + 2 * CloverLayout.LIST_PAD);
    }

    @Test void percentStaysBesideDigitsWhileTheWholeReadingIsCentred() throws Exception {
        var face = clover();
        float suffix = atlas("clover-medium").width("%", CloverLayout.UNIT);
        float edge = ArmorElement.numberEnd(40, 0, suffix, false) + suffix;
        for (String value : new String[]{"8", "44", "100"}) {
            float ink = face.width(value, CloverLayout.NUMBER);
            float end = ArmorElement.numberEnd(40, ink, suffix, true);
            assertEquals(end - ink - (ArmorElement.CELL_CONTENT - (40 - edge)), edge - (end + suffix), .001f);
            assertEquals(edge, ArmorElement.numberEnd(40, ink, suffix, false) + suffix, .001f);
        }
    }

    @Test void cornerAnchorsAndListPaddingStaySymmetric() {
        var cells = new CellLayout(3);
        for (int i = 0; i < 3; i++) {
            cells.width[i] = 49;
            cells.height[i] = CloverLayout.STEP;
        }
        cells.pack(3, false, 960, 540, CloverLayout.LIST_PAD, true, false);
        assertEquals(1f, cells.y[0]);
        assertEquals(cells.y[0], cells.h - cells.y[2] - cells.height[2]);
        assertEquals(41, cells.h);
        for (int width : new int[]{640, 960, 1260}) {
            for (int w : new int[]{32, cells.w, 152, 220})
                assertEquals(width - 8, CloverLayout.farEdge(width, w) + w);
        }
        assertEquals(517, CloverLayout.farEdge(540, CloverLayout.HEIGHT));
    }

    @Test void cloverTintAndOpacityAreIndependent() {
        assertEquals(0xA81B1E2A, HudPaint.cloverFill(0, 69, false));
        assertEquals(0xB810121B, HudPaint.cloverFill(0, 69, true));
        assertEquals(0xC41B1E2A, HudPaint.cloverFill(0, 80, false));
        assertEquals(0xD410121B, HudPaint.cloverFill(0, 80, true));
        for (int tint = 0; tint < 3; tint++) {
            assertEquals(120, HudPaint.cloverFill(tint, 50, false) >>> 24);
            assertEquals(250, HudPaint.cloverFill(tint, 95, true) >>> 24);
        }
        assertNotEquals(HudPaint.cloverFill(1, 80, false), HudPaint.cloverFill(2, 80, false));
    }

    @Test void armorColorBoundaries() {
        assertEquals(-1, ArmorReadout.percent(0,0));
        assertEquals(11, ArmorReadout.percent(101,1000));
        assertEquals(10, ArmorReadout.percent(100,1000));
        assertEquals(1, ArmorReadout.percent(1,1000));
        assertEquals(ArmorReadout.LOW, ArmorReadout.color(24));
        assertEquals(ArmorReadout.WARN, ArmorReadout.color(25));
        assertEquals(ArmorReadout.WARN, ArmorReadout.color(59));
        assertNotEquals(ArmorReadout.WARN, ArmorReadout.color(60));
        assertEquals(0xFFFF929C, ArmorReadout.cloverColor(24));
        assertEquals(0xFFFFD189, ArmorReadout.cloverColor(25));
        assertEquals(HudPaint.READING, ArmorReadout.cloverColor(60));
        assertEquals(HudPaint.READING, ArmorReadout.cloverColor(-1));
    }

    @Test void armorKeepsPairsTogetherAcrossAllEquipmentCombinations() throws Exception {
        var face = clover();
        float suffix = atlas("clover-medium").width("%", CloverLayout.UNIT);
        String[] values = {"100", "72", "44", "8"};
        float digit = face.width("0", CloverLayout.NUMBER);
        assertEquals(face.width("11", CloverLayout.NUMBER), face.width("99", CloverLayout.NUMBER));
        for (int value : new int[]{0, 1, 9, 10, 99, 100}) {
            float ink = face.width(Integer.toString(value), CloverLayout.NUMBER);
            assertEquals(40, ArmorElement.cloverWidth(ink, digit, 100, suffix));
            assertEquals(33, ArmorElement.cloverWidth(ink, digit, 407, 0));
        }
        assertEquals(28, ArmorElement.cloverWidth(digit, digit, 99, 0));
        float longest = face.width("2147483647", CloverLayout.NUMBER);
        int fitted = ArmorElement.cloverWidth(longest, digit, Integer.MAX_VALUE, 0);
        float gap = fitted - ArmorElement.CELL_CONTENT - longest;
        assertTrue(gap >= 0 && gap < 1);
        for (int mask=0; mask<16; mask++) for (boolean row : new boolean[]{true,false}) {
            CellLayout cells = new CellLayout(4);
            int n=0, expectedWidth=0;
            for (int i=0; i<4; i++) if ((mask & (1<<i))!=0) {
                cells.width[n] = ArmorElement.cloverWidth(face.width(values[i], CloverLayout.NUMBER), digit, 100, suffix);
                assertEquals(40, cells.width[n]);
                expectedWidth = row ? expectedWidth + 40 : 40;
                cells.height[n++] = row ? CloverLayout.HEIGHT : CloverLayout.STEP;
            }
            cells.pack(n,row,800,540,row ? 0 : CloverLayout.LIST_PAD,true,true);
            assertEquals(expectedWidth, cells.w);
            assertEquals(n==0 ? 0 : row ? 15 : 2+13*n, cells.h);
            for (int i=1; i<n; i++) {
                if (row) assertEquals(cells.x[i-1]+cells.width[i-1], cells.x[i]);
                else assertEquals(cells.y[i-1]+cells.height[i-1], cells.y[i]);
            }
        }
    }

    @Test void wrapWholeCellsInwardAndFitOnlyImpossibleLayouts() {
        var cells = new CellLayout(1);
        cells.ensure(15);
        for (int i=0; i<15; i++) {
            cells.width[i]=i==1?112:80;
            cells.height[i]=22;
        }
        cells.pack(15,false,500,72,3,true,false);
        assertEquals(432, cells.w);
        assertEquals(72, cells.h);
        assertEquals(320, cells.x[0]);
        assertEquals(240, cells.x[3]);
        assertEquals(3, cells.y[3]);
        assertEquals(112, cells.width[2]);
        assertEquals(0, cells.x[14]);
        assertEquals(1, HudElement.fit(1,cells.w,cells.h,500,80));
        assertEquals(.5f, HudElement.fit(1,cells.w,cells.h,224,80));
        assertEquals(.25f, HudElement.fit(1,cells.w,cells.h,224,26));
        for (int i=0; i<15; i++) {
            cells.width[i]=i==1?112:80;
            cells.height[i]=28;
        }
        cells.pack(15,true,192,500,0,false,true);
        assertEquals(192, cells.w);
        assertEquals(224, cells.h);
        assertEquals(196, cells.y[0]); assertEquals(196, cells.y[1]);
        assertEquals(168, cells.y[2]); assertEquals(0, cells.y[14]);
        cells.pack(0,true,500,500,0,false,false);
        assertEquals(0, cells.w); assertEquals(0, cells.h);
    }

    @Test void startCenterAndEndPreserveTheAnchorThroughResizes() {
        assertEquals(17, HudElement.anchored(17,0,320,80,112));
        for (int screen : new int[]{320,640,960,1280}) {
            for (int width : new int[]{64,68,80,112,256}) {
                int center = HudElement.anchored(440,-960,screen,80,width);
                int right = HudElement.anchored(872,960,screen,80,width);
                assertEquals(screen/2,center+width/2);
                assertEquals(screen-8,right+width);
            }
        }
        assertEquals(440, HudElement.anchored(440,-960,960,80,80));
    }
}
