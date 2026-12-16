package com.club.modules.screenstretch;

import com.club.config.ClubConfig;
import net.minecraft.client.MinecraftClient;

/** Horizontal projection multiplier for all first-person rendering. */
public final class ScreenStretchModule {
    private ScreenStretchModule() {}

    public static StretchPreset preset() {
        return StretchPreset.fromName(ClubConfig.get().screenStretch.preset);
    }

    public static boolean enabled() {
        return ClubConfig.get().screenStretch.enabled;
    }

    public static boolean isActive() {
        return enabled() && !preset().isAuto();
    }

    /** Real window aspect ratio (width/height). */
    public static float windowAspect() {
        MinecraftClient mc = MinecraftClient.getInstance();
        int w = mc.getWindow().getFramebufferWidth();
        int h = Math.max(1, mc.getWindow().getFramebufferHeight());
        return (float) w / (float) h;
    }

    /**
     * Horizontal scale applied to the projection matrix' X axis. We render the
     * world as if the window had the target aspect ratio, i.e. m00 = f / target
     * instead of f / real, which is a factor of (real / target).
     *
     * Example: 4:3 on a 16:9 monitor -> real(1.78)/target(1.33) = 1.33, the view
     * is stretched horizontally like an old 4:3 image filling a wide screen.
     */
    public static float projectionScaleX() {
        StretchPreset p = preset();
        if (!enabled() || p.isAuto()) return 1f;
        float target = p.aspect();
        float real = windowAspect();
        return real / target;
    }
}
