package com.club.hud;

import net.minecraft.client.MinecraftClient;
import net.minecraft.entity.effect.StatusEffectInstance;

import java.util.ArrayList;
import java.util.List;

/**
 * Active-effects DATA source for the V2 Effects HUD ({@code com.club.ui.hud.EffectsElement}): the
 * Active effects, with harmful effects first and the shortest remaining durations first.
 */
public final class PotionHud {
    private PotionHud() {}

    public static List<StatusEffectInstance> effects(MinecraftClient mc) {
        List<StatusEffectInstance> list = new ArrayList<>(mc.player.getStatusEffects());
        list.removeIf(effect -> !effect.shouldShowIcon() || !effect.isInfinite() && effect.getDuration() <= 0);
        list.sort(java.util.Comparator
                .comparing((StatusEffectInstance effect) -> effect.getEffectType().value().getCategory()
                        != net.minecraft.entity.effect.StatusEffectCategory.HARMFUL)
                .thenComparingInt(effect -> effect.isInfinite() ? Integer.MAX_VALUE : effect.getDuration())
                .thenComparing(effect -> effect.getEffectType().value().getTranslationKey()));
        return list;
    }
}
