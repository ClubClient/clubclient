package com.club.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(net.minecraft.client.gui.hud.InGameHud.class)
public interface InGameHudAccess {
    @Accessor("titleRemainTicks") int club$title();
    @Accessor("overlayRemaining") int club$overlay();
}
