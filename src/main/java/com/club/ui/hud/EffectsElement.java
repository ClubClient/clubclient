package com.club.ui.hud;

import com.club.config.ClubConfig;
import com.club.hud.PixelIcons;
import com.club.hud.PotionHud;
import com.club.ui.ClubCanvas;
import com.club.ui.Color;
import com.club.ui.Ui;
import com.club.ui.UiContext;
import com.club.ui.UiRenderer;
import com.club.ui.text.TextStyle;
import com.club.ui.text.Weight;
import net.minecraft.client.MinecraftClient;
import net.minecraft.util.Identifier;

import java.util.ArrayList;
import java.util.List;

/** A single ordered list in both modes. Wrap only when the screen cannot fit the entire line. */
public final class EffectsElement extends HudElement {
    private static final int ICON = 17;
    private static final float TIMER = 10f;
    static final float LEVEL_SIZE = 6.75f;
    private static final float LEVEL_GAP = 1f, TIMER_GAP = 3f;
    private static final int WARNING_SECONDS = 7;
    public static final int WARNING_INK = 0xFFFFA1AE;
    public static final String WARNING_EXAMPLE = time(WARNING_SECONDS * 20);
    public static final String NORMAL_EXAMPLE = time(WARNING_SECONDS * 20 + 1);
    private record Effect(Identifier texture, String name, String level, int duration, String timer) {
        Effect(Identifier texture, String name, String level, int duration) {
            this(texture, name, level, duration, time(duration));
        }
    }
    private List<Effect> rows = List.of();
    private Grid grid;
    private final CellLayout cells = new CellLayout(8);
    private final java.util.Map<Identifier, Long> exits = new java.util.HashMap<>();
    private float background;
    private float columnLevelWidth;
    private long now;
    private java.lang.ref.WeakReference<Object> world = new java.lang.ref.WeakReference<>(null);
    private static final long EXIT = 150_000_000L;

    static int seconds(int ticks) { return ticks <= 0 ? 0 : Math.ceilDiv(ticks, 20); }
    static boolean urgent(int ticks) { int value = seconds(ticks); return value > 0 && value <= WARNING_SECONDS; }
    static float opacity(long elapsed) {
        float t = Math.clamp(elapsed / (float)EXIT, 0, 1);
        return (1-t)*(1-t)*(1+2*t);
    }

    private float visible(Effect e) {
        Long since = exits.get(e.texture);
        return since == null ? 1 : opacity(now - since);
    }
    @Override protected float backgroundAlpha() { return background * alpha; }

    record Grid(boolean row, int capacity, int across, int down, int cellW, int cellH) {
        int col(int i) { return row ? i % capacity : i / capacity; }
        int line(int i) { return row ? i / capacity : i % capacity; }
    }

    static Grid grid(int count, boolean row, int width, int height, float scale) {
        int cw = row ? 40 : 76, ch = row ? 35 : 23;
        int available = row ? width : height;
        int limit = Math.max(1, (int)((available - 16) / (scale * (row ? cw : ch))));
        int capacity = Math.max(1, Math.min(count, limit));
        int tracks = (count + capacity - 1) / capacity;
        return new Grid(row, capacity, row ? capacity : tracks, row ? tracks : capacity, cw, ch);
    }

    private int sampledTick = Integer.MIN_VALUE;
    private java.util.UUID sampledPlayer;
    private int sampleAge;
    private boolean sampledLive;

    public EffectsElement() { super("effects"); }
    @Override public String displayName() { return "Effects"; }

    private ClubConfig.Hud h() { return ClubConfig.get().hud; }
    @Override public int cfgX() { return h().potionX; }
    @Override public int cfgY() { return h().potionY; }
    @Override public void cfgX(int v) { h().potionX = v; }
    @Override public void cfgY(int v) { h().potionY = v; }
    @Override public float cfgScale() { return h().potionScale; }
    @Override public boolean cfgEnabled() { return h().potions; }

    @Override protected int autoX(MinecraftClient mc, int widgetWidth) { return CloverLayout.farEdge(ClubCanvas.widthI(mc), widgetWidth); }
    @Override public int autoY(MinecraftClient mc) { return CloverLayout.CORNER; }

    @Override public boolean hasContent(MinecraftClient mc) {
        if (!live(mc)) return true;
        refresh(mc, true);
        return !rows.isEmpty();
    }

    private static Effect sample(String id, String name, String level, int ticks) {
        return new Effect(texture(Identifier.of("minecraft", id)), name, level, ticks);
    }

    private static final List<Effect> SAMPLE = List.of(
            sample("strength", "Strength", "", 160),
            sample("speed", "Speed", "II", 1680));

    private long previewSecond = -1;

    /** Only the menu's private preview advances its sample timers. */
    public boolean previewTimers(UiContext ctx, float cx, float cy, float width, float height, long seconds) {
        if (seconds != previewSecond) {
            previewSecond = seconds;
            rows = SAMPLE.stream().filter(e -> e.duration() > seconds * 20)
                    .map(e -> new Effect(e.texture(), e.name(), e.level(), e.duration() - (int) seconds * 20))
                    .toList();
            sampledLive = false;
        }
        if (rows.isEmpty()) return false;
        preview(ctx, cx, cy, width, height);
        return true;
    }

    private static Identifier texture(Identifier id) {
        return id == null ? null : Identifier.of(id.getNamespace(), "textures/mob_effect/" + id.getPath() + ".png");
    }

    private static List<Effect> effects(MinecraftClient mc, boolean live) {
        if (!live) return SAMPLE;
        List<Effect> result = new ArrayList<>();
        for (var effect : PotionHud.effects(mc)) {
            var type = effect.getEffectType();
            var id = type.getKey().map(key -> key.getValue()).orElse(null);
            result.add(new Effect(texture(id), type.value().getName().getString(),
                    level(effect.getAmplifier()), effect.isInfinite() ? -1 : effect.getDuration()));
        }
        return result;
    }

    private static String level(int amplifier) {
        return switch (amplifier) {
            case 0 -> ""; case 1 -> "II"; case 2 -> "III"; case 3 -> "IV"; case 4 -> "V";
            default -> Integer.toString(amplifier + 1);
        };
    }

    static String time(int duration) {
        if (duration < 0) return "∞";
        int seconds = seconds(duration);
        if (seconds >= 3600) {
            int minutes = seconds / 60 % 60;
            return seconds / 3600 + "h" + (minutes == 0 ? "" : (minutes < 10 ? "0" : "") + minutes);
        }
        return seconds / 60 + ":" + (seconds % 60 < 10 ? "0" : "") + seconds % 60;
    }
    private void refresh(MinecraftClient mc, boolean live) {
        now = System.nanoTime();
        if (!live) {
            if (sampledLive || previewSecond < 0) rows = SAMPLE;
            sampledLive = false;
            exits.clear();
            return;
        }
        int tick = mc.inGameHud.getTicks();
        boolean restart = !sampledLive || world.get() != mc.world || !mc.player.getUuid().equals(sampledPlayer);
        if (restart) {
            world = new java.lang.ref.WeakReference<>(mc.world);
            rows = List.of();
            exits.clear();
        }
        if (restart || sampledTick != tick || sampleAge != mc.player.age) {
            List<Effect> next = effects(mc, true);
            for (var effect : next) exits.remove(effect.texture);
            for (int i = 0; i < rows.size(); i++) {
                var old = rows.get(i);
                boolean found = false;
                for (var effect : next) {
                    if (java.util.Objects.equals(old.texture, effect.texture)) { found = true; break; }
                }
                if (!found) {
                    exits.putIfAbsent(old.texture, now);
                    next.add(Math.min(i, next.size()), old);
                }
            }
            rows = next;
            sampledTick = tick;
            sampledLive = true;
            sampleAge = mc.player.age;
            sampledPlayer = mc.player.getUuid();
        }
        if (!exits.isEmpty()) {
            rows.removeIf(e -> visible(e) <= 0);
            exits.entrySet().removeIf(entry -> now - entry.getValue() >= EXIT);
        }
    }

    static String cloverLevel(String level, float columnWidth) {
        return columnWidth > 0 && level.isEmpty() ? "I" : level;
    }

    private static float levelWidth(String level) {
        return level.isEmpty() ? 0 : HudText.measure(level, Weight.CLOVER_MEDIUM, LEVEL_SIZE);
    }

    static int cloverWidth(float levelWidth, float timerWidth) {
        float level = levelWidth > 0 ? LEVEL_GAP + levelWidth : 0;
        return (int)Math.ceil(CloverLayout.LEFT + CloverLayout.ICON + level + TIMER_GAP
                + timerWidth + CloverLayout.RIGHT);
    }

    @Override public int[] contentSize(MinecraftClient mc, boolean live) {
        refresh(mc, live);
        if (rows.isEmpty()) return new int[]{0,0};
        boolean row = h().potionHorizontal;
        boolean rose = clover();
        // Mixed columns have one aligned rank slot. Omit it for an all-level-one list.
        columnLevelWidth = 0;
        if (rose && !row) {
            for (int i = 0; i < rows.size(); i++)
                columnLevelWidth = Math.max(columnLevelWidth, levelWidth(rows.get(i).level));
        }
        background = 0;
        cells.ensure(rows.size());
        for (int i = 0; i < rows.size(); i++) {
            var e = rows.get(i);
            float a = visible(e);
            background = Math.max(background, a);
            float width;
            if (rose) {
                float timer = HudText.measure(e.timer, Weight.CLOVER, CloverLayout.NUMBER);
                width = cloverWidth(row ? levelWidth(e.level) : columnLevelWidth, timer);
            } else width = row ? 40 : 76;
            cells.width[i] = width * (row ? a : 1);
            int height = rose ? (row ? CloverLayout.HEIGHT : CloverLayout.STEP) : (row ? 35 : 23);
            cells.height[i] = height * (row ? 1 : a);
        }
        cells.pack(rows.size(), row, (ClubCanvas.widthI(mc) - 2*HudSnap.MARGIN) / cfgScale(),
                (ClubCanvas.heightI() - 2*HudSnap.MARGIN) / cfgScale(), rose && !row ? CloverLayout.LIST_PAD : 0,
                fromRight(), fromBottom());
        if (!rose) grid = grid(rows.size(), row, ClubCanvas.widthI(mc), ClubCanvas.heightI(), cfgScale());
        return new int[]{cells.w, cells.h};
    }

    @Override public void paint(UiContext ctx, MinecraftClient mc, float ox, float oy, float s, boolean live) {
        if (rows.isEmpty()) return;
        float widgetAlpha = alpha;
        float unit = s;
        try {
        for (int i = 0; i < rows.size(); i++) {
            var row = rows.get(i);
            float a = visible(row);
            if (a < .015f) continue;
            alpha = widgetAlpha * a;
            float cw = cells.width[i], ch = cells.height[i];
            float width = h().potionHorizontal ? cw / a : cw;
            float height = h().potionHorizontal ? ch : ch / a;
            float left = ox + (cells.x[i] + (cw - width*a)*.5f)*unit;
            float top = oy + (cells.y[i] + (ch - height*a)*.5f)*unit;
            s = unit*a;
            if (clover()) {
                float center = top + height * .5f * s;
                if (h().potionHorizontal && cells.x[i] > 0)
                    HudPaint.separator(ctx, ox + cells.x[i] * unit, center, s, alpha);
                paintClover(ctx, row, left, center, width, s);
                continue;
            }
            float inkAlpha = readingAlpha(ctx);
            var effect = HudPaint.readingEffect(s, inkAlpha);
            int col = cells.x[i] > 0 ? 1 : 0;
            float levelWidth = row.level().isEmpty() ? 0 : Ui.text().width(row.level(), Weight.SEMIBOLD, 8);
            float levelScale = Math.min(1, 15 / Math.max(1, levelWidth));
            float groupWidth = ICON + (levelWidth > 0 ? 2 + levelWidth * levelScale : 0);
            float x = left + (grid.row() ? (grid.cellW() - groupWidth) * .5f : 4) * s;
            float y = top + 3 * s;
            if (col > 0) HudPaint.divider(ctx, left, top + 5*s, .55f*s, (grid.cellH()-10)*s, alpha);
            if (row.texture() == null || !PixelIcons.draw(row.texture(), x, y, ICON*s, 18, inkAlpha))
                HudPaint.iconLetter(ctx, row.name().isEmpty() ? "?" : row.name().substring(0, 1),
                        x, y, ICON, s, 0xFFFFFFFF, inkAlpha);
            int color = urgent(row.duration()) ? 0xFFFF868C : 0xFFFFFAFE;
            float centerY = grid.row() ? 26.5f : grid.cellH() * .5f;
            if (row.duration() < 0) {
                // U+221E is absent from the bundled typeface. Draw both loops at the timer scale.
                float cx = left + (grid.row() ? grid.cellW() * .5f : grid.cellW() - 11.5f) * s;
                if (h().style == 1) infinity(ctx, cx + .3f*s, top + (centerY + .85f)*s, s,
                        Color.scaleAlpha(0xEF151118, alpha));
                infinity(ctx, cx, top + centerY*s, s, Color.scaleAlpha(color, alpha));
            } else {
                drawTimer(ctx, row.timer, row.duration(), left, top + centerY*s, s, color, effect);
            }
            if (!row.level().isEmpty()) {
                ctx.text().draw(row.level(), x + (ICON + 2)*s, y + 4*s,
                        TextStyle.of(Weight.SEMIBOLD, 8*levelScale*s, Color.scaleAlpha(0xFFFFF3DB, inkAlpha)).effect(HudPaint.shadow(s, inkAlpha)));
            }
        }
        } finally { alpha = widgetAlpha; }
    }

    private void paintClover(UiContext ctx, Effect e, float x, float cy, float width, float s) {
        float inkAlpha = readingAlpha(ctx);
        float iconX = x + CloverLayout.LEFT * s, iconY = cy - CloverLayout.ICON * .5f * s;
        if (e.texture == null || !PixelIcons.draw(e.texture, iconX, iconY, CloverLayout.ICON*s, 18, inkAlpha))
            HudPaint.iconLetter(ctx, e.name.isEmpty() ? "?" : e.name.substring(0, 1),
                    iconX, iconY, CloverLayout.ICON, s, 0xFFFFFFFF, inkAlpha);
        String rank = cloverLevel(e.level, columnLevelWidth);
        if (!rank.isEmpty()) {
            float inset = Math.max(0, columnLevelWidth - levelWidth(rank)) * .5f;
            ctx.text().draw(rank, iconX + (CloverLayout.ICON + LEVEL_GAP + inset)*s,
                    HudText.cloverTop(ctx, cy, LEVEL_SIZE, s, Weight.CLOVER_MEDIUM),
                    TextStyle.of(Weight.CLOVER_MEDIUM, LEVEL_SIZE*s, Color.scaleAlpha(HudPaint.MUTED, inkAlpha)));
        }
        float right = x + (width - CloverLayout.RIGHT) * s;
        float size = CloverLayout.NUMBER;
        float tw = HudText.measure(e.timer, Weight.CLOVER, size);
        float left = right - tw*s;
        boolean warn = urgent(e.duration);
        int color = Color.scaleAlpha(warn ? WARNING_INK : 0xFFF8F7FB, inkAlpha);
        if (warn) warningFrame(ctx.renderer(), left, cy, tw * s, size * s, alpha);
        // The infinity glyph is centred on the mathematical axis, slightly below the capitals.
        float baseline = e.duration < 0 ? cy - .05f * size * s : cy;
        ctx.text().draw(e.timer, left, HudText.cloverTop(ctx, baseline, size, s),
                TextStyle.of(Weight.CLOVER, size*s, color));
    }

    /** Keep the timer and its legend on the same visual scale without moving the rank or icon. */
    public static void warningFrame(UiRenderer r, float left, float cy, float textWidth, float fontSize, float alpha) {
        float scale = fontSize / CloverLayout.NUMBER;
        float x = left - 2 * scale, y = cy - 5.25f * scale;
        float w = textWidth + 4 * scale, h = 10.5f * scale, radius = 2 * scale;
        r.roundedRect(x, y, w, h, radius, Color.scaleAlpha(0x21FF7388, alpha));
        float stroke = r.isResolutionIndependent() ? .5f * scale : 1f;
        r.border(x, y, w, h, radius, stroke, Color.scaleAlpha(0x80FFA1AE, alpha));
    }

    private void drawTimer(UiContext ctx, String value, int duration, float left, float cy, float s, int color,
                           com.club.ui.text.TextEffect effect) {
        float font = Math.min(TIMER, TIMER * 30 / Math.max(1, HudText.width(value, Weight.SEMIBOLD, TIMER)));
        float tw = HudText.width(value, Weight.SEMIBOLD, font);
        float textX = grid.row() ? (grid.cellW() - tw) * .5f : grid.cellW() - 5 - tw;
        float textY = cy - Ui.text().lineHeight(Weight.SEMIBOLD, font) * .5f * s;
        if (urgent(duration)) ctx.renderer().border(left + (textX-2)*s, cy-7*s,
                (tw+4)*s, 14*s, 2*s, .7f*s, Color.scaleAlpha(color, alpha));
        HudText.draw(ctx, value, left + textX*s, textY,
                TextStyle.of(Weight.SEMIBOLD, font*s, Color.scaleAlpha(color, readingAlpha(ctx))).effect(effect), font, s);
    }

    private static void infinity(UiContext ctx, float cx, float cy, float s, int color) {
        for (int side = -1; side <= 1; side += 2) {
            ctx.renderer().border(cx + (side * 2.85f - 3.45f)*s, cy - 3.45f*s,
                    6.9f*s, 6.9f*s, 3.45f*s, 1.35f*s, color);
        }
    }
}
