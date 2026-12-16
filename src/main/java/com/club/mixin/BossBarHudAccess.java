package com.club.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(net.minecraft.client.gui.hud.BossBarHud.class)
public interface BossBarHudAccess {
    @Accessor("bossBars") java.util.Map<java.util.UUID,net.minecraft.client.gui.hud.ClientBossBar> club$bars();
}
