package com.club.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(net.minecraft.client.gui.hud.ChatHud.class)
public interface ChatHudAccess {
    @Accessor("visibleMessages") java.util.List<net.minecraft.client.gui.hud.ChatHudLine.Visible> club$messages();
}
