package com.club.modules.alerts;

import java.util.Arrays;

/** Track four worn items and both hands. The first reading is always silent. */
final class WearTracker {
    static final int MAIN = 4, OFF = 5;
    private final Object[] items = new Object[6], stacks = new Object[6];
    private final int[] damage = new int[6], max = new int[6];
    private int selected = -1;
    private final java.util.function.BiPredicate<Object, Object> sameProperties;

    WearTracker(java.util.function.BiPredicate<Object, Object> sameProperties) {
        this.sameProperties = sameProperties;
    }

    boolean observe(int slot, int selectedSlot, Object item, int limit, int wear) {
        return observe(slot, selectedSlot, item, item, limit, wear);
    }

    boolean observe(int slot, int selectedSlot, Object item, Object stack, int limit, int wear) {
        // Sync can replace a stack even on an ordinary single point of wear.
        // A discontinuous jump on a new stack is indistinguishable from swapping gear.
        Object previous = stacks[slot];
        stacks[slot] = stack;
        boolean same = slot != MAIN || selected == selectedSlot;
        if (slot == MAIN) selected = selectedSlot;
        boolean alert = same && item != null && item == items[slot] && limit > 0 && max[slot] == limit
                && damage[slot] >= 0 && wear > damage[slot]
                && limit - damage[slot] > limit / 10 && limit - wear <= limit / 10
                && (previous == stack || (wear - damage[slot] == 1 && sameProperties.test(previous, stack)));
        items[slot] = item;
        damage[slot] = wear;
        max[slot] = limit;
        return alert;
    }

    void clear() {
        Arrays.fill(items, null);
        Arrays.fill(stacks, null);
        selected = -1;
    }
}
