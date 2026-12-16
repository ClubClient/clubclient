package com.club.modules.alerts;

import com.club.compat.Equip;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientWorldEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.minecraft.client.MinecraftClient;
import net.minecraft.item.ItemStack;

public final class DurabilityAlert {
    private static final WearTracker wear = new WearTracker((oldStack, newStack) -> {
        // Only a replacement exactly at the threshold reaches this path. Never mutate the live inventory.
        ItemStack before = (ItemStack) oldStack;
        ItemStack normalized = ((ItemStack) newStack).copy();
        normalized.setDamage(before.getDamage());
        return ItemStack.areItemsAndComponentsEqual(before, normalized);
    });
    private static int owner = -1;

    private DurabilityAlert() {}

    public static void init() {
        ClientTickEvents.END_CLIENT_TICK.register(DurabilityAlert::tick);
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> clear());
        ClientWorldEvents.AFTER_CLIENT_WORLD_CHANGE.register((client, world) -> clear());
    }

    public static void clear() {
        owner = -1;
        wear.clear();
    }

    private static void tick(MinecraftClient client) {
        var player = client.player;
        if (!com.club.config.ClubConfig.get().wearAlert || player == null || !player.isAlive() || player.isSpectator()) {
            if (owner != -1) clear();
            return;
        }
        if (owner != player.getId()) {
            clear();
            owner = player.getId();
        }
        int selected = Equip.selectedSlot(player);
        boolean warn = false;
        for (int slot = 0; slot <= WearTracker.OFF; slot++) {
            ItemStack stack = switch (slot) {
                case WearTracker.MAIN -> player.getMainHandStack();
                case WearTracker.OFF -> player.getOffHandStack();
                default -> Equip.armor(player, slot);
            };
            // Always sample every slot even when several items cross the threshold in one tick.
            boolean track = !stack.isEmpty() && stack.isDamageable();
            warn |= wear.observe(slot, selected, track ? stack.getItem() : null, stack,
                    track ? stack.getMaxDamage() : 0, track ? stack.getDamage() : -1);
        }
        if (warn) Equip.playDurabilityAlert(client);
    }
}
