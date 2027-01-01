package com.club.ui.hud;

import com.club.config.ClubConfig;
import com.club.ui.UiRenderer;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class HudGlassTest {
    private record Slice(float left, float right, int top, int bottom) {}
    private static final class Trace {
        int samples, outlines;
        final List<Slice> slices = new ArrayList<>();

        final UiRenderer renderer = (UiRenderer) Proxy.newProxyInstance(UiRenderer.class.getClassLoader(),
                new Class<?>[]{UiRenderer.class}, (proxy, method, args) -> {
                    switch (method.getName()) {
                        case "isResolutionIndependent" -> { return true; }
                        case "border" -> outlines++;
                        case "backdrop" -> {
                            assertEquals(1f, (float) args[6]);
                            samples++;
                        }
                        case "gradient" -> slices.add(new Slice((float) args[0], (float) args[0] + (float) args[2],
                                (int) args[5], (int) args[6]));
                        case "verticalSlice" -> slices.add(new Slice((float) args[5], (float) args[6],
                                (int) args[7], (int) args[8]));
                    }
                    return null;
                });
    }

    private static List<Slice> paint(ClubConfig.Hud h, String id, String adjacent) {
        var trace = new Trace();
        HudPaint.glass(trace.renderer, h, id, adjacent, 8, 8, 89, 15, 59, 1, 1, true);
        assertEquals(1, trace.samples);
        assertEquals(1, trace.outlines);
        return trace.slices;
    }

    @Test void undoRestoresOverridesAndRestoresAbsenceForUntouchedWidgets() {
        var h = new ClubConfig.Hud();
        h.cloverOpacities.put("armor", 81);
        h.cloverTints.put("effects", 2);
        var before = HudEditorScreen.GlassSettings.capture(h);
        h.cloverOpacities.put("info", 50);
        var first = HudEditorScreen.GlassSettings.capture(h);
        h.cloverTints.put("sprint", 1);
        first.restore(h);
        assertEquals(50, h.opacityFor("info"));
        assertFalse(h.cloverTints.containsKey("sprint"));
        before.restore(h);
        assertFalse(h.cloverOpacities.containsKey("info"));
        assertEquals(81, h.opacityFor("armor"));
        assertEquals(2, h.tintFor("effects"));
        assertEquals(before, HudEditorScreen.GlassSettings.capture(h));
    }

    @Test void matchingStylesUseOneContinuousSurface() {
        var h = new ClubConfig.Hud();
        h.cloverOpacity = 72;
        h.cloverTint = 2;
        h.cloverOpacities.put("info", 72);
        h.cloverTints.put("sprint", 2);
        var joined = paint(h, "info", "sprint");
        assertEquals(1, joined.size());
        for (String id : List.of("info", "sprint", "effects", "armor", "hitDistance"))
            assertEquals(joined, paint(h, id, null));
    }

    @Test void changingEitherHalfUsesTheStandaloneColorsWithoutDoubleDrawingTheSeam() {
        var h = new ClubConfig.Hud();
        var original = paint(h, "armor", null);
        h.cloverOpacities.put("info", 53);
        var a = paint(h, "info", "sprint");
        assertEquals(2, a.size());
        assertEquals(8, a.getFirst().left);
        assertEquals(59, a.getFirst().right);
        assertEquals(a.getFirst().right, a.getLast().left);
        assertEquals(97, a.getLast().right);
        assertEquals(paint(h, "info", null).getFirst().top, a.getFirst().top);
        assertEquals(original.getFirst().bottom, a.getLast().bottom);
        h.cloverTints.put("sprint", 1);
        var b = paint(h, "info", "sprint");
        assertEquals(a.getFirst(), b.getFirst());
        assertNotEquals(a.getLast(), b.getLast());
        assertEquals(paint(h, "sprint", null).getFirst().bottom, b.getLast().bottom);
        assertEquals(original, paint(h, "armor", null));
        assertEquals(original, paint(h, "effects", null));
        assertEquals(original, paint(h, "hitDistance", null));
    }
}
