package com.club.mixin;

import com.club.modules.fullbright.FullbrightModule;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import net.minecraft.client.MinecraftClient;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Disable baked corner shading for the terrain renderer without editing the graphics option. */
@Mixin(MinecraftClient.class)
public abstract class MixinFullbrightCorners {
    @ModifyReturnValue(method = "isAmbientOcclusionEnabled", at = @At("RETURN"))
    private static boolean club$ambientOcclusion(boolean original) {
        return original && !FullbrightModule.on();
    }
}
