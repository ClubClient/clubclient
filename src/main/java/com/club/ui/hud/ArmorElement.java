package com.club.ui.hud;

import com.club.compat.Equip;
import com.club.config.ArmorLayout;
import com.club.config.ClubConfig;
import com.club.ui.ClubCanvas;
import com.club.ui.Color;
import com.club.ui.Ui;
import com.club.ui.UiContext;
import com.club.ui.text.TextStyle;
import com.club.ui.text.Weight;
import com.club.ui.theme.Tokens;
import net.minecraft.client.MinecraftClient;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;

/** Show every occupied armor slot in equipment order. */
public final class ArmorElement extends HudElement {
    private static final int ICON = 15, GAP = 3, PAD = 1, ROW = 21, BETWEEN = 0;
    private static final float VALUE_SIZE = 10.7f;
    private static final class Sample { static final ItemStack[] STACKS = samples(); }
    private final ItemStack[] stacks = new ItemStack[4];
    private final String[] readings = new String[4];
    private final net.minecraft.item.Item[] itemKeys = new net.minecraft.item.Item[4];
    private final net.minecraft.util.Identifier[] textures = new net.minecraft.util.Identifier[4];
    private int count, valueWidth;
    private final CellLayout cells = new CellLayout(4);
    private final int[] maximum = new int[4], lastValue = new int[4];
    private final boolean[] percent = new boolean[4];
    private static final float NUMBER = CloverLayout.NUMBER, UNIT = CloverLayout.UNIT;
    private static final float CELL_PAD = 2.25f;
    static final float CELL_CONTENT = CELL_PAD * 2 + CloverLayout.ICON + CloverLayout.ICON_GAP;


    public ArmorElement() { super("armor"); }
    @Override public String displayName() { return "Armor"; }

    private ClubConfig.Hud h() { return ClubConfig.get().hud; }
    @Override public int cfgX() { return h().armorX; }
    @Override public int cfgY() { return h().armorY; }
    @Override public void cfgX(int v) { h().armorX = v; }
    @Override public void cfgY(int v) { h().armorY = v; }
    @Override public float cfgScale() { return h().armorScale; }
    @Override public boolean cfgEnabled() { return h().armor; }

    @Override protected int autoX(MinecraftClient mc, int widgetWidth) {
        if (mc == null) return 8;
        if (clover()) return CloverLayout.farEdge(ClubCanvas.widthI(mc), widgetWidth);
        int offset = Math.round(124 / ClubCanvas.scale(mc));
        return Math.min(ClubCanvas.widthI(mc) - widgetWidth - 8, ClubCanvas.widthI(mc) / 2 + offset);
    }
    @Override protected int autoY(MinecraftClient mc, int widgetHeight) {
        if (mc == null) return 8;
        if (clover()) return CloverLayout.farEdge(ClubCanvas.heightI(), widgetHeight);
        return ClubCanvas.heightI() - Math.round(32 / ClubCanvas.scale(mc)) - widgetHeight / 2;
    }

    private static int remaining(ItemStack stack) {
        return Math.max(0, stack.getMaxDamage() - stack.getDamage());
    }

    private static ItemStack[] samples() {
        ItemStack[] result = {new ItemStack(Items.NETHERITE_HELMET), new ItemStack(Items.NETHERITE_CHESTPLATE),
                new ItemStack(Items.NETHERITE_LEGGINGS), new ItemStack(Items.NETHERITE_BOOTS)};
        int[] percent = {82, 42, 68, 8};
        for (int i = 0; i < result.length; i++) {
            int max = result[i].getMaxDamage();
            result[i].setDamage(max - (max * percent[i] + 99) / 100);
        }
        return result;
    }

    private void read(MinecraftClient mc, boolean live) {
        count = valueWidth = 0;
        var settings = h();
        boolean compact = clover();
        float digit = compact ? HudText.measure("0", Weight.CLOVER, NUMBER) : 0;
        float suffix = compact && settings.armorPercent ? HudText.measure("%", Weight.CLOVER_MEDIUM, UNIT) : 0;
        for (int slot = 0; slot < stacks.length; slot++) {
            ItemStack stack = live ? Equip.armor(mc.player, 3 - slot) : Sample.STACKS[slot];
            int max = stack.getMaxDamage(), left = remaining(stack);
            stacks[slot] = ItemStack.EMPTY;
            if (stack.isEmpty()) continue;
            stacks[slot] = stack;
            boolean asPercent = settings.armorPercent && max > 0;
            int value = max <= 0 ? -1 : asPercent ? ArmorReadout.percent(left, max) : left;
            maximum[slot] = max;
            percent[slot] = asPercent;
            if (readings[slot] == null || lastValue[slot] != value) {
                lastValue[slot] = value;
                readings[slot] = value < 0 ? "-" : Integer.toString(value);
            }
            if (compact) {
                cells.width[count] = cloverWidth(HudText.measure(readings[slot], Weight.CLOVER, NUMBER),
                        digit, asPercent ? 100 : max, asPercent ? suffix : 0);
                cells.height[count] = horizontal() ? CloverLayout.HEIGHT : CloverLayout.STEP;
            } else {
                valueWidth = Math.max(valueWidth, (int) Math.ceil(HudText.width(readings[slot], Weight.SEMIBOLD, VALUE_SIZE)
                        + (asPercent ? HudText.measure("%", Weight.SEMIBOLD, VALUE_SIZE) : 0)));
            }
            count++;
        }
    }

    // Reserve only the digits this item can use. An unbreakable item only needs its dash.
    static int cloverWidth(float textWidth, float digitWidth, int limit, float percentWidth) {
        int digits = 0;
        for (int n = limit; n > 0; n /= 10) digits++;
        return (int) Math.ceil(CELL_CONTENT + Math.max(textWidth, digits * digitWidth) + percentWidth);
    }

    @Override public boolean hasContent(MinecraftClient mc) {
        if (!live(mc)) return true;
        for (int slot = 0; slot < stacks.length; slot++)
            if (!Equip.armor(mc.player, slot).isEmpty()) return true;
        return false;
    }

    private boolean horizontal() { return ArmorLayout.fromIndex(h().armorLayout) == ArmorLayout.LINE; }
    private int cell() { return ICON + GAP + valueWidth + 8; }

    @Override public int[] contentSize(MinecraftClient mc, boolean live) {
        read(mc, live);
        if (count == 0) return new int[]{0, 0};
        if (clover()) {
            cells.pack(count, horizontal(), (ClubCanvas.widthI(mc) - 2*HudSnap.MARGIN) / cfgScale(),
                    (ClubCanvas.heightI() - 2*HudSnap.MARGIN) / cfgScale(), horizontal() ? 0 : CloverLayout.LIST_PAD,
                    fromRight(), fromBottom());
            return new int[]{cells.w, cells.h};
        }
        return horizontal() ? new int[]{2 * PAD + count * cell() + (count - 1) * BETWEEN, 2 * PAD + ROW}
                : new int[]{2 * PAD + cell(), 2 * PAD + count * ROW};
    }

    @Override public void paint(UiContext ctx, MinecraftClient mc, float ox, float oy, float s, boolean live) {
        if (count == 0) return;
        if (clover()) { paintClover(ctx, ox, oy, s); return; }
        float inkAlpha = readingAlpha(ctx);
        boolean horizontal = horizontal();
        float lh = Ui.text().lineHeight(Weight.SEMIBOLD, VALUE_SIZE);
        var p = Tokens.palette();
        int i = 0;
        for (int slot = 0; slot < stacks.length; slot++) {
            ItemStack stack = stacks[slot];
            if (stack.isEmpty()) continue;
            float x = ox + (PAD + (horizontal ? i * (cell() + BETWEEN) : 0)) * s;
            float y = oy + (PAD + (horizontal ? 0 : i * ROW)) * s;
            if (i > 0) {
                if (horizontal) HudPaint.divider(ctx, x - .25f*s, y + 5*s, .6f*s, (ROW-10)*s, alpha);
                else HudPaint.divider(ctx, x + 5*s, y - .25f*s, (cell()-10)*s, .6f*s, alpha);
            }
            x += 4 * s;
            int left = remaining(stack), max = stack.getMaxDamage();
            int state = ArmorReadout.color(ArmorReadout.percent(left, max));
            String value = percent[slot] ? readings[slot] + "%" : readings[slot];
            float textWidth = HudText.width(value, Weight.SEMIBOLD, VALUE_SIZE);
            HudText.draw(ctx, value, x + (cell() - 8 - textWidth) * s, y + (ROW - lh) / 2f * s,
                    TextStyle.of(Weight.SEMIBOLD, VALUE_SIZE * s, Color.scaleAlpha(state, inkAlpha))
                            .effect(HudPaint.readingEffect(s, inkAlpha)), VALUE_SIZE, s);
            float iconY = y + (ROW - ICON) / 2f * s;
            if (itemKeys[slot] != stack.getItem()) {
                itemKeys[slot] = stack.getItem();
                textures[slot] = itemTexture(stack);
            }
            if (!com.club.hud.PixelIcons.draw(textures[slot], x, iconY, ICON * s, 16, inkAlpha))
                HudPaint.iconLetter(ctx, initial(slot, stack), x, iconY, ICON, s, p.textHi(), inkAlpha);
            i++;
        }
    }

    private void paintClover(UiContext ctx, float ox, float oy, float s) {
        float inkAlpha = readingAlpha(ctx);
        int i = 0;
        boolean row = horizontal();
        float percentWidth = HudText.measure("%", Weight.CLOVER_MEDIUM, UNIT);
        for (int slot = 0; slot < 4; slot++) {
            var stack = stacks[slot];
            if (stack.isEmpty()) continue;
            float left = ox + cells.x[i]*s, center = oy + (cells.y[i] + cells.height[i]*.5f)*s;
            if (row && cells.x[i] > 0) HudPaint.separator(ctx, left, center, s, alpha);
            if (itemKeys[slot] != stack.getItem()) {
                itemKeys[slot] = stack.getItem();
                textures[slot] = itemTexture(stack);
            }
            // Draw the sprite, never the vanilla item overlay (which adds a durability bar).
            float iconX = left + CELL_PAD * s;
            float iconY = center - CloverLayout.ICON * .5f * s;
            if (!com.club.hud.PixelIcons.draw(textures[slot], iconX, iconY, CloverLayout.ICON*s, 16, inkAlpha))
                HudPaint.iconLetter(ctx, initial(slot, stack), iconX, iconY, CloverLayout.ICON, s, Tokens.palette().textHi(), inkAlpha);
            int durability = ArmorReadout.percent(remaining(stack), maximum[slot]);
            int color = Color.scaleAlpha(ArmorReadout.cloverColor(durability), inkAlpha);
            String number = readings[slot];
            float ink = HudText.measure(number, Weight.CLOVER, NUMBER);
            // Centre the reading as a unit, so "8%" never opens up a gap before its suffix.
            float end = left + numberEnd(cells.width[i], ink, percent[slot] ? percentWidth : 0, row) * s;
            if (percent[slot]) {
                ctx.text().draw("%", end, HudText.cloverTop(ctx, center, UNIT, s, Weight.CLOVER_MEDIUM),
                        TextStyle.of(Weight.CLOVER_MEDIUM, UNIT*s, Color.scaleAlpha(color, .9f)));
            }
            ctx.text().draw(number, end - ink * s, HudText.cloverTop(ctx, center, NUMBER, s),
                    TextStyle.of(Weight.CLOVER, NUMBER*s, color));
            i++;
        }
    }

    static float numberEnd(float cell, float ink, float suffix, boolean row) {
        float spare = Math.max(0, cell - CELL_CONTENT - suffix - ink);
        return cell - CELL_PAD - suffix - (row ? .5f * spare : 0);
    }

    /** The item's own flat texture — resource packs and modded armor come for free. */
    private static net.minecraft.util.Identifier itemTexture(ItemStack st) {
        var id = net.minecraft.registry.Registries.ITEM.getId(st.getItem());
        return net.minecraft.util.Identifier.of(id.getNamespace(), "textures/item/" + id.getPath() + ".png");
    }

    /** Slot initial for textures missing from the resource pack. */
    private static String initial(int slot, ItemStack st) {
        if (Equip.isGlider(st)) return "E";
        return switch (slot) {
            case 0 -> "H"; case 1 -> "C"; case 2 -> "L";
            default -> "B";
        };
    }

}
