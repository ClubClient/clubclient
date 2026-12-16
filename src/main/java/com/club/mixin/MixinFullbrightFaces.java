package com.club.mixin;

import com.club.modules.fullbright.FullbrightModule;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import net.minecraft.client.world.ClientWorld;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Face dimming is baked into terrain vertices separately from sky and block light. */
@Mixin(ClientWorld.class)
public abstract class MixinFullbrightFaces {
    @ModifyReturnValue(method = "getBrightness(Lnet/minecraft/util/math/Direction;Z)F", at = @At("RETURN"))
    private float club$faceBrightness(float original) {
        return FullbrightModule.on() ? 1f : original;
    }
}
