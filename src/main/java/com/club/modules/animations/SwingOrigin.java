package com.club.modules.animations;

import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.util.Hand;

/** First-person motion belongs to the item that started a swing, including an empty hand.
 * No stack reference is kept. Count and durability can change mid-swing. */
public final class SwingOrigin {
    private static Item item;
    private static int playerId, slot;
    private static Hand hand;
    private SwingOrigin() {}

    private static int slot(ClientPlayerEntity player, Hand side) {
        if (side == Hand.OFF_HAND) return -1;
        //? if <1.21.5 {
        return player.getInventory().selectedSlot;
        //?} else {
        /*return player.getInventory().getSelectedSlot();*/
        //?}
    }

    public static void begin(ClientPlayerEntity player, Hand side) {
        playerId = player.getId();
        hand = side;
        slot = slot(player, side);
        item = player.getStackInHand(side).getItem();
    }

    public static boolean active(ClientPlayerEntity player) {
        if (player == null || hand == null || player.getId() != playerId || hand != player.preferredHand
                || slot != slot(player, hand) || item != player.getStackInHand(hand).getItem()) {
            hand = null; // Returning to a previous slot must not resume an interrupted gesture.
            return false;
        }
        return true;
    }

    public static boolean matches(Hand side, ItemStack rendered) {
        return hand == side && rendered.getItem() == item;
    }
}
