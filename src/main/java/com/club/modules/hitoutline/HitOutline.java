package com.club.modules.hitoutline;

import com.club.config.ClubConfig;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientWorldEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.minecraft.client.MinecraftClient;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.PlayerEntity;

public final class HitOutline {
    public static final int WHITE = 0xFFFEFEFE;
    private static final HitWindow hits = new HitWindow();

    private HitOutline() {}

    public static void init() {
        net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents.CLIENT_STOPPING.register(
                client -> OutlineBatch.release());
        //? if <1.21.5 {
        ExteriorStroke.register();
        //?}
        // Only a damage event attributed to this client can start a mark (MixinHitDamage).
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> clear());
        ClientWorldEvents.AFTER_CLIENT_WORLD_CHANGE.register((client, world) -> clear());
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            if (hits.isEmpty()) return;
            if (client.world == null || client.player == null || !client.player.isAlive()
                    || client.player.isSpectator() || !ClubConfig.get().hitOutline) {
                clear();
                return;
            }
            hits.expire(System.nanoTime());
            for (PlayerEntity player : client.world.getPlayers())
                if (!player.isAlive()) hits.forget(player.getUuid());
        });
    }

    public static void mark(Entity entity) {
        if (!(entity instanceof PlayerEntity player) || !player.isAlive() || player.isSpectator()) return;
        var local = MinecraftClient.getInstance().player;
        if (local == null || local == player || local.isSpectator() || !local.isAlive()
                || !ClubConfig.get().hitOutline) return;
        hits.hit(player.getUuid(), player.getId(), System.nanoTime());
    }

    public static boolean active(Entity entity) {
        return !hits.isEmpty() && entity instanceof PlayerEntity player && player.isAlive()
                && !player.isSpectator() && player != MinecraftClient.getInstance().player
                && ClubConfig.get().hitOutline && hits.active(player.getUuid(), player.getId(), System.nanoTime());
    }

    public static void clear() { hits.clear(); }
}
