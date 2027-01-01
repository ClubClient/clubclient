package com.club.ui;

import com.club.ui.text.TextStyle;
import com.club.ui.text.Weight;

/**
 * Stage-11 SDF icon glyphs — one monochrome atlas icon per value, mapped to a PUA code point
 * (kept in sync with {@code tools/icons/src/<HHHH>_<name>.svg}; regenerate the atlas with
 * {@code ./gradlew genIconAtlas} after adding/editing an SVG).
 *
 * <p>An icon IS a glyph: it renders through the normal text pipeline (MSDF shader), so it is
 * resolution-independent and tinted by the draw color — one monochrome asset covers every
 * category color, and state colors ease smoothly via {@link Color#lerp}. The ghost underlay is
 * this same glyph drawn large at low alpha. Unlike the retired procedural Icon enum, diagonals
 * are fully supported (no R8 limitation on this path).</p>
 *
 * <p>There are TWO ways to draw one, and {@link #draw} picks between them. On MODERN the icon
 * rides the text pipeline as described above. From 1.21.5 MODERN does not compile, and the icon
 * is drawn instead as what it physically is — one cell of the same MSDF atlas, through Club's own
 * RenderPipeline ({@link com.club.ui.backend.SpriteIcons}, {@code com.club.compat.IconPipe}).
 * Both paths read the same atlas and land the content box in the same place; they differ in who
 * builds the quad, not in what is drawn.</p>
 *
 * <p>Where NEITHER path can draw — 1.21.1 with a failed shader load, or any version whose icon
 * atlas is missing — {@link #draw} no-ops (no vanilla '?' boxes: a PUA code point is never handed
 * to the vanilla TextRenderer). Surfaces that would lose identity check {@link #available()} and
 * fall back to a LETTER initial (Stage 26): menu card chips, Effects rows, Armor slots, the footer
 * chip; the header simply stops reserving the logo's width.</p>
 */
public enum IconGlyph {
    // categories (rail)
    COMBAT(0xE000),
    VISUALS(0xE001),
    PLAYER(0xE002),
    MISC(0xE003),
    // modules
    DISTANCE(0xE010),
    SCREEN_STRETCH(0xE011),
    HUD_EDITOR(0xE013),
    NO_HURT_CAM(0xE014),
    NO_FIRE_OVERLAY(0xE015),
    NO_BOBBING(0xE016),
    HIDE_EFFECTS(0xE017),
    ZOOM(0xE018),
    FULLBRIGHT(0xE019),
    TOGGLE_SPRINT(0xE01A),
    HIT_OUTLINE(0xE01C),
    /** The rail glyph of the Performance CATEGORY (v0.1.3) — a gauge. Its three cards carry their own. */
    PERFORMANCE(0xE01D),
    PARTICLES(0xE01E),
    BLOCK_ENTITIES(0xE01F),
    BACKGROUND_FPS(0xE022),
    SHULKER_TOOLTIP(0xE023),
    HIT_DISTANCE(0xE024),
    /** Saturation module (AppleSkin-style food info) — an apple, distinct from the hunger-EFFECT drumstick. */
    SATURATION(0xE025),
    /** Hitboxes module — reuses the box-outline glyph (0xE01F, the block-entities chest) rather than shipping
     *  a new SDF asset: a hitbox is literally a box outline, and that codepoint is drawn on no live card. */
    HITBOXES(0xE01F),
    // service
    SEARCH(0xE020),
    /** The CLUB mark — the club card suit (trefoil), solid. Header wordmark + editor watermark. */
    LOGO(0xE021),
    // HUD: armor pieces (Stage 14 — replaces vanilla item sprites; tinted by material)
    ARMOR_HELMET(0xE030),
    ARMOR_CHEST(0xE031),
    ARMOR_LEGS(0xE032),
    ARMOR_BOOTS(0xE033),
    ARMOR_ELYTRA(0xE034),
    // HUD: status effects (Stage 14 — icon-only Effects element; tinted by association)
    FX_SPEED(0xE040),
    FX_SLOWNESS(0xE041),
    FX_HASTE(0xE042),
    FX_MINING_FATIGUE(0xE043),
    FX_STRENGTH(0xE044),
    FX_JUMP_BOOST(0xE045),
    FX_NAUSEA(0xE046),
    FX_REGENERATION(0xE047),
    FX_RESISTANCE(0xE048),
    FX_FIRE_RESISTANCE(0xE049),
    FX_WATER_BREATHING(0xE04A),
    FX_INVISIBILITY(0xE04B),
    FX_BLINDNESS(0xE04C),
    FX_NIGHT_VISION(0xE04D),
    FX_HUNGER(0xE04E),
    FX_POISON(0xE04F),
    FX_WITHER(0xE050),
    FX_HEALTH_BOOST(0xE051),
    FX_ABSORPTION(0xE052),
    FX_WEAKNESS(0xE053),
    FX_LEVITATION(0xE054),
    FX_SLOW_FALLING(0xE055),
    FX_GLOWING(0xE056),
    FX_DARKNESS(0xE057),
    FX_LUCK(0xE058),
    /** Fallback for effects without a drawn icon (rare/modded) — generic test tube. */
    FX_GENERIC(0xE059),
    MODULE_0(0xE100),
    MODULE_0_MARK(0xE101),
    MODULE_1(0xE102),
    MODULE_1_MARK(0xE103),
    MODULE_2(0xE104),
    MODULE_2_MARK(0xE105),
    MODULE_3(0xE106),
    MODULE_3_MARK(0xE107),
    MODULE_4(0xE108),
    MODULE_4_MARK(0xE109),
    MODULE_5(0xE10A),
    MODULE_5_MARK(0xE10B),
    MODULE_6(0xE10C),
    MODULE_6_MARK(0xE10D),
    MODULE_7(0xE10E),
    MODULE_7_MARK(0xE10F),
    MODULE_8(0xE110),
    MODULE_8_MARK(0xE111),
    MODULE_9(0xE112),
    MODULE_9_MARK(0xE113),
    MODULE_10(0xE114),
    MODULE_10_MARK(0xE115),
    MODULE_11(0xE116),
    MODULE_11_MARK(0xE117),
    MODULE_12(0xE118),
    MODULE_12_MARK(0xE119),
    MODULE_13(0xE11A),
    MODULE_13_MARK(0xE11B),
    MODULE_14(0xE11C),
    MODULE_14_MARK(0xE11D),
    MODULE_15(0xE11E),
    MODULE_15_MARK(0xE11F),
    MODULE_16(0xE120),
    MODULE_16_MARK(0xE121),
    MODULE_17(0xE122),
    MODULE_17_MARK(0xE123),
    MODULE_18(0xE124),
    MODULE_18_MARK(0xE125),
    MODULE_19(0xE126),
    MODULE_19_MARK(0xE127),
    MODULE_20(0xE128),
    MODULE_20_MARK(0xE129),
    MODULE_21(0xE12A),
    MODULE_21_MARK(0xE12B),
    MODULE_22(0xE12C),
    MODULE_22_MARK(0xE12D),
    MODULE_23(0xE12E),
    MODULE_23_MARK(0xE12F),
    CC_TRANSFER(0xE130),
    CC_ADJUST(0xE131),
    CC_POSITION(0xE132),
    CC_KEYBOARD(0xE133),
    CC_SOUND(0xE134),
    CC_UNWIND(0xE135),
    CC_NEXT(0xE136),
    CC_WAVE_0(0xE137),
    CC_WAVE_1(0xE138),
    CC_WAVE_2(0xE139),
    CC_WAVE_3(0xE13A),
    CC_WAVE_4(0xE13B);

    public final int codePoint;
    private final String str;

    IconGlyph(int cp) { this.codePoint = cp; this.str = String.valueOf((char) cp); }

    /** The glyph as a 1-char string (PUA is BMP) — for direct text-pipeline composition. */
    public String str() { return str; }

    /** Whether an icon can actually be drawn — by EITHER path. Callers that would lose identity
     *  branch to a letter fallback when this is false. */
    public static boolean available() {
        return Ui.backend() == Ui.Backend.MODERN || com.club.ui.backend.SpriteIcons.available();
    }

    /** Draws the icon with its 24-grid content box at (x, y)..(x+size, y+size), tinted {@code color}. */
    public void draw(UiContext ctx, float x, float y, float size, int color) {
        if (Ui.backend() == Ui.Backend.MODERN) {
            // The text pipeline places glyphs from the baseline (yTop + ascent). The icon plane puts the
            // content top exactly 1em above the baseline, so shifting by (size - ascent) pins the content
            // box's top-left to (x, y) regardless of the font's ascender value.
            float yTop = y + size - ctx.text().ascent(Weight.MEDIUM, size);
            ctx.text().draw(str, x, yTop, TextStyle.of(Weight.MEDIUM, size, color));
            return;
        }
        // No MODERN: draw the same atlas cell directly. SpriteIcons re-derives the baseline above from the
        // glyph's own plane bounds, so it needs the caller's (x, y) untouched — not the shifted yTop.
        com.club.ui.backend.SpriteIcons.draw(
                com.club.ui.backend.Backends.current(), codePoint, x, y, size, color);
    }
}
