package com.club.modules.animations;

import com.club.config.ClubConfig;
import com.club.util.Mth;

/**
 * Stateless helper: maps the current vanilla hand-swing progress to a custom
 * {@link Pose} using the configured animation type and amplitude. Animation
 * speed is handled separately by scaling the hand-swing duration.
 */
public final class AnimationModule {
    private AnimationModule() {}

    private static AnimationType type() {
        return AnimationType.fromName(ClubConfig.get().animations.type);
    }

    public static boolean enabled() { return ClubConfig.get().animations.enabled; }

    /** Whether a preset replaces the stock swing path with its own pose. */
    public static boolean overridesVanillaSwing() {
        return enabled() && type() != AnimationType.VANILLA;
    }

    /**
     * Pose for the given swing progress (0..1), or null when at rest / vanilla / disabled.
     * {@code arm} is +1 for a right hand, -1 for a left hand.
     */
    public static Pose pose(Pose out, float swing, int arm) {
        if (swing <= 0.001f || !enabled()) return null;
        AnimationType t = type();
        if (t == AnimationType.VANILLA) return null;
        return t.sample(out, Mth.clamp(swing, 0f, 1f), amplitude(), arm);
    }

    /** The enabled Vanilla preset keeps the stock arc and lets the player tune it. */
    public static float vanillaAmplitude() {
        return enabled() && type() == AnimationType.VANILLA ? amplitude() : 1f;
    }

    public static float amplitude() {
        return enabled() ? Mth.clamp(ClubConfig.get().animations.amplitude, .5f, 1.5f) : 1f;
    }

    public static float speed() {
        return enabled() ? Mth.clamp(ClubConfig.get().animations.speed, .5f, 2f) : 1f;
    }

    public static int swingTicks(int original, float speed) {
        // A one-tick custom swing resets before it can have a nonzero sample.
        return Math.abs(speed - 1f) <= .001f ? original : Math.max(2, Math.round(original / speed));
    }
}
