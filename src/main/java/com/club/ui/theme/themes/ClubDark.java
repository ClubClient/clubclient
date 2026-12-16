package com.club.ui.theme.themes;

import com.club.ui.Color;
import com.club.ui.motion.Curves;
import com.club.ui.text.Weight;
import com.club.ui.theme.*;

public final class ClubDark {
    private ClubDark() {}

    public static Theme create() {
        Palette p = new Palette(
            0xFF151015, 0xFF20171D, ClubSurfaces.PANEL, 0xFF372730, ClubSurfaces.FIELD, 0xFF382630, 0xFF49323C, ClubSurfaces.RULE, ClubSurfaces.EDGE,
            ClubSurfaces.ACCENT, 0xFFF4AFD2,
            ClubSurfaces.TEXT, ClubSurfaces.MUTED, 0xFFC9AEB7, 0xFF9F8791,
            0xFF8DC9A2, 0xFFF0CA82, 0xFFF0A39D,
            0xFFFFFFFF);

        Surface surface = new Surface(p.ink0(), p.ink2(), p.ink4(), p.ink5(), p.ink6(), p.ink2(), p.ink4());
        Accent accent   = new Accent(p.accent(), 0xFFE7ADC6, p.accent(), p.accent2(), p.ink0(), ClubSurfaces.SELECTED);
        Border border   = new Border(Color.withAlpha(p.white(), 0x16), p.ink7(), p.ink8(), 1f);
        Radius radius   = new Radius(2f, 4f, 6f, 9f, 12f);
        Spacing spacing = new Spacing(4f, 8f, 12f, 16f, 24f, 32f);

        Typography type = new Typography(
            new Typography.Role(Weight.SEMIBOLD, 20f, 26f),  // display
            new Typography.Role(Weight.SEMIBOLD, 16f, 22f),  // title
            new Typography.Role(Weight.SEMIBOLD, 15f, 20f),  // heading
            new Typography.Role(Weight.MEDIUM,   13f, 18f),  // body
            new Typography.Role(Weight.MEDIUM,   12f, 16f),  // label
            new Typography.Role(Weight.REGULAR,  11.5f, 15f)); // caption

        Shadow shadow = new Shadow(
            new Shadow.Preset(0f, 1f, 4f,  Color.withAlpha(0xFF000000, 0x40)),
            new Shadow.Preset(0f, 4f, 12f, Color.withAlpha(0xFF000000, 0x4D)),
            new Shadow.Preset(0f, 8f, 24f, Color.withAlpha(0xFF000000, 0x59)));

        Glow glow = new Glow(
            new Glow.Preset(6f,  Color.withAlpha(p.accent(), 0x1A)),  // subtle ~10%
            new Glow.Preset(10f, Color.withAlpha(p.accent(), 0x2E))); // active ~18%

        Elevation elevation = new Elevation(
            new Elevation.Level(surface.bg1(),     0, new Shadow.Preset(0f, 0f, 0f, 0), null),
            new Elevation.Level(surface.surface(), border.defaultColor(), shadow.sm(), null),
            new Elevation.Level(surface.bg2(),     border.defaultColor(), shadow.md(), null),
            new Elevation.Level(surface.bg2(),     border.strong(),       shadow.lg(), glow.subtle()));

        Motion motion = new Motion(
            new Motion.Durations(0f, 0.17f, 0.28f, 0.45f),   // ~1.4x softer than the original 0.12/0.20/0.32 (owner request)
            new Motion.Easings(Curves.STANDARD, Curves.DECELERATE, Curves.ACCELERATE, Curves.LINEAR));

        Interaction interaction = new Interaction(
            Color.withAlpha(p.white(), 0x17),   // hoverWash    — white ~9%
            Color.withAlpha(p.ink0(),  0x26),   // pressOverlay — ink0 ~15%
            0.38f,                              // disabledAlpha
            p.accent(),                         // focusRing (reference to accent)
            1.5f);                              // focusRingWidth

        CategoryAccents categories = new CategoryAccents(   // palette "A" (Stage 11) — identity only, see record doc
            0xFFC9808A,   // Combat  — muted crimson (attack/damage)
            0xFF9E8BD9,   // Visuals — muted violet (render; continuity with the enabled-edge violet)
            0xFF7FBFA6,   // Player  — cold teal-green (body/self)
            0xFF8C9BB5,   // Misc    — slate (neutral toolbox, the quietest)
            // Particles — muted gold (spark / glint / glow). It inherits the warm-neutral slot the retired
            // Performance category opened up: a fifth hue no existing one owns. The obvious candidates were all
            // taken by something that MEANS — any blue is the brand accent (INTERACTION, never identity — v2.5
            // rule), any STRONG amber is stateWarn, red is stateLow, green is stateGood (the Target HP bar).
            // This gold is muted and sits clear of stateWarn's brighter amber; lightness-matched to the other
            // four so no category shouts over its neighbours, and it reads as a spark, not as "speed".
            0xFFCBA96B); // Particles — muted gold

        return new Theme(p, radius, spacing, type, surface, accent, border, shadow, glow, elevation, motion, interaction, categories);
    }
}
