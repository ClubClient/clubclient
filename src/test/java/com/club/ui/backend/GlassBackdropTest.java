package com.club.ui.backend;

import org.joml.Matrix4f;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class GlassBackdropTest {
    @Test void topCornerRegionsIncludeTheFilterFootprint() {
        var pose = new Matrix4f();
        var fps = GlassBackdrop.region(1920, 1080, pose, 2, 2, 8, 8, 84, 15, 1.08f);
        assertEquals(new GlassBackdrop.Region(7, 1025, 193, 1073), fps);
        assertEquals(186, fps.width());
        assertEquals(48, fps.height());
        var effects = GlassBackdrop.region(1920, 1080, pose, 2, 2, 903, 8, 49, 41, 1.08f);
        assertEquals(new GlassBackdrop.Region(1797, 973, 1913, 1073), effects);
        assertEquals(116, effects.width());
        assertEquals(100, effects.height());
    }

    @Test void translationAndFractionalEdgesRoundOutwardsAndStayInsideTheTexture() {
        var pose = new Matrix4f().translation(.25f, -.25f, 0);
        assertEquals(new GlassBackdrop.Region(0, 0, 36, 20),
                GlassBackdrop.region(1920, 1080, pose, 2, 2, -2, 535, 15, 18, 1.08f));
        assertEquals(new GlassBackdrop.Region(1891, 1031, 1920, 1080),
                GlassBackdrop.region(1920, 1080, pose, 2, 2, 950, 0, 15, 20, 1.08f));
        assertNull(GlassBackdrop.region(1920, 1080, pose, 2, 2, -40, 0, 10, 15, 1.08f));
        assertNull(GlassBackdrop.region(1920, 1080, pose, 2, 2, 10, 10, 0, 15, 1.08f));
    }
}
