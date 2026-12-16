package com.club.ui.hud;

import com.club.config.ClubConfig;
import com.club.hud.PixelIcons;
import com.club.hud.PotionHud;
import com.club.ui.ClubCanvas;
import com.club.ui.Color;
import com.club.ui.Ui;
import com.club.ui.UiContext;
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
    private record Effect(Identifier texture, String name, String level, int duration) {}
    private List<Effect> rows = List.of();
    private Grid grid;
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

    @Override protected int autoX(MinecraftClient mc, int widgetWidth) { return ClubCanvas.widthI(mc) - widgetWidth - 8; }
    @Override public int autoY(MinecraftClient mc) { return 8; }

    @Override public boolean hasContent(MinecraftClient mc) {
        if (!live(mc)) return true;
        for (var effect : mc.player.getStatusEffects())
            if (effect.shouldShowIcon() && (effect.isInfinite() || effect.getDuration() > 0)) return true;
        return false;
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
        int seconds = Math.max(1, Math.ceilDiv(duration, 20));
        if (seconds >= 3600) {
            int minutes = seconds / 60 % 60;
            return seconds / 3600 + "h" + (minutes == 0 ? "" : (minutes < 10 ? "0" : "") + minutes);
        }
        return seconds / 60 + ":" + (seconds % 60 < 10 ? "0" : "") + seconds % 60;
    }
    @Override public int[] contentSize(MinecraftClient mc, boolean live) {
        // Durations change on game ticks. Reuse sorted rows and their texture ids between ticks.
        int tick = live ? mc.inGameHud.getTicks() : -1;
        if (sampledLive != live || rows.isEmpty() || live && (sampledTick != tick || sampleAge != mc.player.age
                || !mc.player.getUuid().equals(sampledPlayer))) {
            rows = effects(mc, live);
            sampledTick = tick;
            sampledLive = live;
            sampleAge = live ? mc.player.age : 0;
            sampledPlayer = live ? mc.player.getUuid() : null;
        }
        if (rows.isEmpty()) return new int[]{0,0};
        grid = grid(rows.size(), h().potionHorizontal, ClubCanvas.widthI(mc), ClubCanvas.heightI(), cfgScale());
        return new int[]{grid.across() * grid.cellW(), grid.down() * grid.cellH()};
    }
    @Override public void paint(UiContext ctx, MinecraftClient mc, float ox, float oy, float s, boolean live) {
        if (rows.isEmpty()) return;
        var effect = HudPaint.readingEffect(s, alpha);
        for (int i = 0; i < rows.size(); i++) {
            var row = rows.get(i);
            int col = grid.col(i), line = grid.line(i);
            float left = ox + col * grid.cellW() * s;
            float top = oy + line * grid.cellH() * s;
            float levelWidth = row.level().isEmpty() ? 0 : Ui.text().width(row.level(), Weight.SEMIBOLD, 8);
            float levelScale = Math.min(1, 15 / Math.max(1, levelWidth));
            float groupWidth = ICON + (levelWidth > 0 ? 2 + levelWidth * levelScale : 0);
            float x = left + (grid.row() ? (grid.cellW() - groupWidth) * .5f : 4) * s;
            float y = top + 3 * s;
            if (col > 0) HudPaint.divider(ctx, left, top + 5*s, .55f*s, (grid.cellH()-10)*s, alpha);
            if (row.texture() == null || !PixelIcons.draw(row.texture(), x, y, ICON*s, 18, alpha))
                HudPaint.iconLetter(ctx, row.name().isEmpty() ? "?" : row.name().substring(0, 1),
                        x, y, ICON, s, 0xFFFFFFFF, alpha);
            int color = row.duration() >= 0 && row.duration() <= 200 ? 0xFFFF868C : 0xFFFFFAFE;
            float centerY = grid.row() ? 26.5f : grid.cellH() * .5f;
            if (row.duration() < 0) {
                // U+221E is absent from the bundled typeface. Draw both loops at the timer scale.
                float cx = left + (grid.row() ? grid.cellW() * .5f : grid.cellW() - 11.5f) * s;
                if (h().style == 1) infinity(ctx, cx + .3f*s, top + (centerY + .85f)*s, s,
                        Color.scaleAlpha(0xEF151118, alpha));
                infinity(ctx, cx, top + centerY*s, s, Color.scaleAlpha(color, alpha));
            } else {
                drawTimer(ctx, row.duration(), left, top + centerY*s, s, color, effect);
            }
            if (!row.level().isEmpty()) {
                ctx.text().draw(row.level(), x + (ICON + 2)*s, y + 4*s,
                        TextStyle.of(Weight.SEMIBOLD, 8*levelScale*s, Color.scaleAlpha(0xFFFFF3DB, alpha)).effect(HudPaint.shadow(s, alpha)));
            }
        }
    }

    private void drawTimer(UiContext ctx, int duration, float left, float cy, float s, int color,
                           com.club.ui.text.TextEffect effect) {
        String value = time(duration);
        float font = Math.min(TIMER, TIMER * 30 / Math.max(1, HudText.width(value, Weight.SEMIBOLD, TIMER)));
        float tw = HudText.width(value, Weight.SEMIBOLD, font);
        float textX = grid.row() ? (grid.cellW() - tw) * .5f : grid.cellW() - 5 - tw;
        float textY = cy - Ui.text().lineHeight(Weight.SEMIBOLD, font) * .5f * s;
        HudText.draw(ctx, value, left + textX*s, textY,
                TextStyle.of(Weight.SEMIBOLD, font*s, Color.scaleAlpha(color, alpha)).effect(effect), font, s);
    }

    private static void infinity(UiContext ctx, float cx, float cy, float s, int color) {
        for (int side = -1; side <= 1; side += 2) {
            ctx.renderer().border(cx + (side * 2.85f - 3.45f)*s, cy - 3.45f*s,
                    6.9f*s, 6.9f*s, 3.45f*s, 1.35f*s, color);
        }
    }
}
