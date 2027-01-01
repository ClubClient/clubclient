package com.club.hud;

import com.club.config.ClubConfig;
import net.minecraft.client.MinecraftClient;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.decoration.ArmorStandEntity;
import net.minecraft.util.hit.EntityHitResult;

/** Use Minecraft's crosshair target and keep it briefly if still visible. */
public final class TargetHud {
    private static LivingEntity current;
    private static long seen;
    private TargetHud() {}
    public static void frame(MinecraftClient mc, float tickDelta) {
        if (!ClubConfig.get().hud.target || mc.player == null || mc.world == null || mc.player.isSpectator()) {
            clear();
            return;
        }
        long now = System.nanoTime();
        if (mc.crosshairTarget instanceof EntityHitResult hit) {
            if (!(hit.getEntity() instanceof LivingEntity entity) || !valid(mc, entity)
                    || !Float.isFinite(entity.getHealth()) || !(entity.getMaxHealth() > 0)) {
                clear();
                return;
            }
            current = entity;
            seen = now;
        } else if (current != null && (now - seen > 300_000_000L || !valid(mc, current) || !mc.player.canSee(current))) clear();
    }
    private static boolean valid(MinecraftClient mc, LivingEntity entity) {
        //? if <1.21.9 {
        if (entity.getWorld() != mc.world) return false;
        //?} else {
        /*if (entity.getEntityWorld() != mc.world) return false;*/
        //?}
        return entity != mc.player && !(entity instanceof ArmorStandEntity) && !entity.isRemoved()
                && entity.isAlive() && !entity.isSpectator() && !entity.isInvisibleTo(mc.player);
    }
    public static LivingEntity current() { return current; }
    public static void clear() { current = null; }
}
