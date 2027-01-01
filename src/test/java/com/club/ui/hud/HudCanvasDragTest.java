package com.club.ui.hud;

import com.club.ui.UiContext;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class HudCanvasDragTest {
    /** A headless element backed by plain ints (no ClubConfig / MC). */
    static class FakeElement extends HudElement {
        int x, y; float scale; final int cw, ch;
        FakeElement(String id, int x, int y, float scale, int cw, int ch) { super(id); this.x=x; this.y=y; this.scale=scale; this.cw=cw; this.ch=ch; }
        @Override public int cfgX() { return x; }
        @Override public int cfgY() { return y; }
        @Override public void cfgX(int v) { x = v; }
        @Override public void cfgY(int v) { y = v; }
        @Override public float cfgScale() { return scale; }
        @Override public boolean cfgEnabled() { return true; }
        @Override public String displayName() { return id; }
        @Override public int[] contentSize(net.minecraft.client.MinecraftClient mc, boolean live) { return new int[]{cw, ch}; }
        @Override public void paint(UiContext c, net.minecraft.client.MinecraftClient mc, float ox, float oy, float s, boolean live) {}
        @Override protected boolean live(net.minecraft.client.MinecraftClient mc) { return false; } // sample sizing, no MC
        @Override public int[] box(net.minecraft.client.MinecraftClient mc) { return scaledBox(x, y, cw, ch, scale); }
    }

    @Test void cloverStatusKeepsSeparateDragTargetsAndDoesNotSaveAutomaticPlacement() {
        FakeElement fps = new FakeElement("info", 8, 8, 1, 46, 15);
        FakeElement sprint = new FakeElement("sprint", -1, -1, 1, 38, 15);
        fps.layout(8, 8, 46, 15);
        sprint.layout(8, 26, 38, 15);
        HudCanvas canvas = new HudCanvas(true, true).add(sprint).add(fps);
        canvas.setScreen(960, 540);
        assertTrue(CloverLayout.joinStatus(fps, sprint, 960, java.util.List.of(fps, sprint), new int[0][], 0));
        assertSame(fps, canvas.elementAt(35, 16));
        assertSame(sprint, canvas.elementAt(75, 16));
        assertSame(fps, canvas.elementAt(53.999, 16));
        assertSame(sprint, canvas.elementAt(54, 16));
        assertNull(canvas.elementAt(92, 16));
        assertEquals(54, sprint.xLeft());
        assertEquals(8, sprint.yTop());
        assertEquals(-1, sprint.cfgX());
        assertEquals(-1, sprint.cfgY());
    }

    @Test void cloverStatusRespectsObstaclesAndCustomLayout() {
        FakeElement fps = new FakeElement("info", 8, 8, 1, 46, 15);
        FakeElement sprint = new FakeElement("sprint", -1, -1, 1, 38, 15);
        FakeElement other = new FakeElement("effects", 89, 8, 1, 40, 35);
        fps.layout(8, 8, 46, 15);
        sprint.layout(8, 26, 38, 15);
        other.layout(89, 8, 40, 35);
        int[][] obstacles = {{76, 8, 32, 16}};
        assertFalse(CloverLayout.joinStatus(fps, sprint, 95, java.util.List.of(), obstacles, 0));
        assertFalse(CloverLayout.joinStatus(fps, sprint, 400, java.util.List.of(), obstacles, 1));
        assertFalse(CloverLayout.joinStatus(fps, sprint, 400, java.util.List.of(other), obstacles, 0));
        sprint.scale = 1.25f;
        assertFalse(CloverLayout.joinStatus(fps, sprint, 400, java.util.List.of(), obstacles, 0));
        sprint.scale = 1;
        fps.cfgX(12);
        assertFalse(CloverLayout.joinStatus(fps, sprint, 400, java.util.List.of(), obstacles, 0));
        fps.cfgX(8);
        sprint.cfgX(16);
        assertFalse(CloverLayout.joinStatus(fps, sprint, 400, java.util.List.of(), obstacles, 0));
        assertEquals(8, sprint.xLeft());
        assertEquals(26, sprint.yTop());
    }

    @Test void armorColorsMatchDisplayedValuesAtBothBoundaries() {
        for (int p = 0; p <= 100; p++) {
            int color = p < 25 ? ArmorReadout.LOW : p < 60 ? ArmorReadout.WARN : com.club.ui.theme.ClubSurfaces.TEXT;
            assertEquals(color, ArmorReadout.color(ArmorReadout.percent(p, 100)));
        }
        assertEquals(59, ArmorReadout.percent(599, 1000));
        assertEquals(24, ArmorReadout.percent(249, 1000));
        assertEquals(1, ArmorReadout.percent(1, 429));
        assertEquals(com.club.ui.theme.ClubSurfaces.TEXT, ArmorReadout.color(ArmorReadout.percent(0, 0)));
    }

    @Test void invalidGeometryOnlyDisablesTheFailingWidget() {
        var broken = new FakeElement("invalid-geometry", 8, 8, 1, 25, 16) {
            @Override public int[] box(net.minecraft.client.MinecraftClient mc) { throw new IllegalStateException("test"); }
        };
        var normal = new FakeElement("valid-geometry", 8, 8, 1, 25, 16);
        var canvas = new HudCanvas(false).add(broken).add(normal);
        canvas.setScreen(400, 300);
        canvas.layoutFromConfig(null, false);
        assertTrue(HudCanvas.failed(broken.id));
        assertSame(normal, canvas.visibleElement(normal.id));
        assertEquals(8, normal.xLeft());
    }

    @Test void dragMovesElementByGrabOffsetAndPersistsOnRelease() {
        FakeElement e = new FakeElement("t", 100, 100, 1f, 50, 20);
        boolean[] saved = {false};
        HudCanvas c = new HudCanvas(true); c.saver(() -> saved[0] = true); c.add(e); c.setScreen(400, 300);
        e.layout(100, 100, 50, 20);
        assertTrue(c.mouseClicked(110, 105, 0));     // press inside (grab offset 10,5)
        c.mouseDragged(210, 155, 0, 0, 0);           // cursor → (210,155) ⇒ top-left (200,150)
        assertEquals(200, e.x); assertEquals(150, e.y);
        assertFalse(saved[0]);                        // not yet
        c.mouseReleased(210, 155, 0);
        assertTrue(saved[0]);                         // drag commits
    }

    @Test void dragSnapsToCenter() {
        FakeElement e = new FakeElement("t", 0, 0, 1f, 50, 20);
        HudCanvas c = new HudCanvas(true); c.saver(() -> {}); c.add(e); c.setScreen(400, 300);
        e.layout(0, 0, 50, 20);
        c.mouseClicked(0, 0, 0);                      // grab offset (0,0)
        c.mouseDragged(176, 5, 0, 0, 0);             // x near centered target 175
        assertEquals(175, e.x);                       // snapped
        assertEquals(200, c.guideX());                // center guide shown
    }

    @Test void gridSnapQuantizesWhenEnabled() {
        FakeElement e = new FakeElement("t", 0, 0, 1f, 50, 20);
        HudCanvas c = new HudCanvas(true); c.saver(() -> {}); c.add(e); c.setScreen(400, 300);
        c.setGridSnap(true);
        e.layout(0, 0, 50, 20);
        c.mouseClicked(0, 0, 0);
        c.mouseDragged(101, 51, 0, 0, 0);            // 101→104? grid 8: round(101/8)*8=104; 51→48
        assertEquals(104, e.x); assertEquals(48, e.y);
    }

    @Test void rightClickSelectsAndTogglesElement() {
        FakeElement e = new FakeElement("t", 10, 10, 1f, 50, 20);
        HudCanvas c = new HudCanvas(true); c.saver(() -> {}); c.add(e); c.setScreen(400, 300);
        e.layout(10, 10, 50, 20);
        c.mouseClicked(20, 15, 1);                    // RMB → open settings (select)
        assertSame(e, c.selected());
        c.mouseClicked(20, 15, 1);                    // RMB again → toggle off
        assertNull(c.selected());
    }

    @Test void leftTapDoesNotSelect() {
        FakeElement e = new FakeElement("t", 10, 10, 1f, 50, 20);
        HudCanvas c = new HudCanvas(true); c.saver(() -> {}); c.add(e); c.setScreen(400, 300);
        e.layout(10, 10, 50, 20);
        c.mouseClicked(20, 15, 0);                    // LMB tap = move-gesture start; never selects
        c.mouseReleased(20, 15, 0);
        assertNull(c.selected());
    }
}
