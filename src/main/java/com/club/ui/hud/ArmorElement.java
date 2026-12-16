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
        int offset = Math.round(124 / ClubCanvas.scale(mc));
        return Math.min(ClubCanvas.widthI(mc) - widgetWidth - 8, ClubCanvas.widthI(mc) / 2 + offset);
    }
    @Override protected int autoY(MinecraftClient mc, int widgetHeight) {
        if (mc == null) return 8;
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
        for (int slot = 0; slot < stacks.length; slot++) {
            ItemStack stack = live ? Equip.armor(mc.player, 3 - slot) : Sample.STACKS[slot];
            int max = stack.getMaxDamage(), left = remaining(stack);
            stacks[slot] = ItemStack.EMPTY;
            if (stack.isEmpty()) continue;
            stacks[slot] = stack;
            count++;
            String reading = max <= 0 ? "-" : settings.armorPercent ? ArmorReadout.percent(left, max) + "%" : String.valueOf(left);
            readings[slot] = reading;
            valueWidth = Math.max(valueWidth, (int) Math.ceil(HudText.width(reading, Weight.SEMIBOLD, VALUE_SIZE)));
        }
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
        return horizontal() ? new int[]{2 * PAD + count * cell() + (count - 1) * BETWEEN, 2 * PAD + ROW}
                : new int[]{2 * PAD + cell(), 2 * PAD + count * ROW};
    }

    @Override public void paint(UiContext ctx, MinecraftClient mc, float ox, float oy, float s, boolean live) {
        if (count == 0) return;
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
            float textWidth = HudText.width(readings[slot], Weight.SEMIBOLD, VALUE_SIZE);
            HudText.draw(ctx, readings[slot], x + (cell() - 8 - textWidth) * s, y + (ROW - lh) / 2f * s,
                    TextStyle.of(Weight.SEMIBOLD, VALUE_SIZE * s, Color.scaleAlpha(state, alpha))
                            .effect(HudPaint.readingEffect(s, alpha)), VALUE_SIZE, s);
            float iconY = y + (ROW - ICON) / 2f * s;
            if (itemKeys[slot] != stack.getItem()) {
                itemKeys[slot] = stack.getItem();
                textures[slot] = itemTexture(stack);
            }
            if (!com.club.hud.PixelIcons.draw(textures[slot], x, iconY, ICON * s, 16, alpha))
                HudPaint.iconLetter(ctx, initial(slot, stack), x, iconY, ICON, s, p.textHi(), alpha);
            i++;
        }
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
