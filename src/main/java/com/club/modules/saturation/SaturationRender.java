package com.club.modules.saturation;

import com.club.mixin.MixinHungerManagerAccessor;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.entity.player.HungerManager;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemStack;

/** Overlays are aligned to the actual vanilla sprites, including low-food shake and multiple heart rows. */
public final class SaturationRender {
    private SaturationRender() {}
    private static final String[] HEART = {".........",".##...##.",".###.###.",".#######.",".#######.","..#####..","...###...","....#....","........."};
    private static final int[] foodX = new int[10], foodY = new int[10];
    private static int[] heartX = new int[32], heartY = new int[32];
    private static int foods, hearts;

    public static void beginFood() { foods = 0; }
    public static void beginHearts() { hearts = 0; }
    public static void foodIcon(int x, int y) {
        if (foods < 10) { foodX[foods] = x; foodY[foods++] = y; }
    }
    public static void heartIcon(int x, int y) {
        if (hearts >= heartX.length) {
            heartX = java.util.Arrays.copyOf(heartX, hearts * 2);
            heartY = java.util.Arrays.copyOf(heartY, hearts * 2);
        }
        heartX[hearts] = x;
        heartY[hearts++] = y;
    }

    private static void paint(DrawContext ctx, String[] shape, int x, int y, int min, int max, int color) {
        if (max <= min) return;
        for (int j = 0; j < 9; j++) {
            int p = min;
            while (p < max) {
                if (shape[j].charAt(p) != '#') { p++; continue; }
                int left = p++;
                while (p < max && shape[j].charAt(p) == '#') p++;
                ctx.fill(x + left, y + j, x + p, y + j + 1, color);
            }
        }
    }

    public static int reserveWidth(float total, int icon) {
        float value = Math.clamp(total - icon * 2, 0, 2);
        return value <= 0 ? 0 : Math.max(2, Math.round(9 * Math.round(value * 2) / 4f));
    }
    private static int pulse() {
        return com.club.ui.motion.Curves.reducedMotion() ? 170 : 158 + (int)(49 * Math.sin(System.nanoTime() / 175_000_000.0));
    }
    public static void onRenderFood(DrawContext ctx, PlayerEntity player, int y, int right) {
        HungerManager hunger = player.getHungerManager();
        int food = hunger.getFoodLevel();
        float sat = Math.clamp(hunger.getSaturationLevel(), 0, food);
        ItemStack held = heldFood(player);
        int next = held == null ? food : Math.min(20, food + FoodHelper.nutrition(held));
        float after = held == null ? sat : Math.min(next, sat + FoodHelper.saturationIncrement(held));
        int pulse = pulse();
        for (int i = 0; i < foods; i++) {
            int x = foodX[i], top = foodY[i];
            int a = Math.clamp(food - i*2, 0, 2), b = Math.clamp(next - i*2, 0, 2);
            int current = reserveWidth(sat, i), future = reserveWidth(after, i);
            if (a == 2 && future == 0) continue;
            FoodGlyph.paint((dx, dy, width, color) -> ctx.fill(x + dx, top + dy, x + dx + width, top + dy + 1, color),
                    false, a, b, current, future, pulse);
        }
    }

    public static void onRenderHealth(DrawContext ctx, PlayerEntity player, int x, int y,
                                      float maxHealth, int health, int rowSpacing) {
        ItemStack held = heldFood(player);
        if (held == null || health >= maxHealth || !shouldPreviewHealth(player)) return;
        HungerManager h = player.getHungerManager();
        int next = Math.min(20, h.getFoodLevel() + FoodHelper.nutrition(held));
        float after = Math.min(next, h.getSaturationLevel() + FoodHelper.saturationIncrement(held));
        float restored = FoodHelper.estimatedHealthIncrement(next, after, exhaustionOf(h), player.getHealth(), maxHealth);
        if (!(restored > 0)) return;
        int target = (int)Math.ceil(Math.min(maxHealth, player.getHealth() + restored));
        int ghost = (pulse() << 24) | 0xFF92A7;
        for (int i = health/2; i < hearts && i*2 < target; i++) {
            int index = hearts - 1 - i;
            paint(ctx, HEART, heartX[index], heartY[index], i*2 < health ? 5 : 0, target - i*2 == 1 ? 5 : 9, ghost);
        }
    }

    private static ItemStack heldFood(PlayerEntity player) {
        ItemStack main = player.getMainHandStack();
        if (FoodHelper.isFood(main)) return main;
        if (!main.isEmpty() && (main.getMaxUseTime(player) > 0 || main.getItem() instanceof net.minecraft.item.PotionItem
                || main.isOf(net.minecraft.item.Items.SNOWBALL) || main.isOf(net.minecraft.item.Items.EGG)
                || main.isOf(net.minecraft.item.Items.ENDER_PEARL) || main.isOf(net.minecraft.item.Items.ENDER_EYE)
                || main.isOf(net.minecraft.item.Items.EXPERIENCE_BOTTLE) || main.isOf(net.minecraft.item.Items.WIND_CHARGE)
                || main.isOf(net.minecraft.item.Items.FISHING_ROD))) return null;
        ItemStack off = player.getOffHandStack();
        return FoodHelper.isFood(off) ? off : null;
    }

    private static boolean shouldPreviewHealth(PlayerEntity player) {
        var client = net.minecraft.client.MinecraftClient.getInstance();
        var world = client.world;
        if (world == null || world.getDifficulty() == net.minecraft.world.Difficulty.PEACEFUL
                || !player.isAlive() || player.isSpectator() || player.isCreative()) return false;
        if (player.hasStatusEffect(net.minecraft.entity.effect.StatusEffects.POISON)) return false;
        if (player.hasStatusEffect(net.minecraft.entity.effect.StatusEffects.WITHER)) return false;
        if (player.hasStatusEffect(net.minecraft.entity.effect.StatusEffects.REGENERATION)) return false;
        // Server rules are unavailable on a remote connection. Food values remain visible there.
        var server = client.getServer();
        if (server == null) return false;
        //? if <1.21.11 {
        return server.getGameRules().getBoolean(net.minecraft.world.GameRules.NATURAL_REGENERATION);
        //?} else {
        /*var dimension = server.getWorld(world.getRegistryKey());
        return dimension != null && dimension.getGameRules().getValue(
                net.minecraft.world.rule.GameRules.NATURAL_HEALTH_REGENERATION);*/
        //?}
    }

    private static float exhaustionOf(HungerManager hunger) {
        return ((MixinHungerManagerAccessor) (Object) hunger).club$exhaustion();
    }


}
