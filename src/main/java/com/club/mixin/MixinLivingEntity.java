package com.club.mixin;

import com.club.modules.animations.AnimationModule;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import net.minecraft.client.MinecraftClient;
import net.minecraft.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import net.minecraft.util.Hand;
import com.club.modules.animations.SwingOrigin;

/** Animation "speed": scale the local player's hand-swing duration. */
@Mixin(LivingEntity.class)
public class MixinLivingEntity {

    // Only accepted starts write preferredHand. Ignored attempts during cooldown keep the old owner.
    @Inject(method = "swingHand(Lnet/minecraft/util/Hand;Z)V", at = @At(value = "FIELD",
            target = "Lnet/minecraft/entity/LivingEntity;preferredHand:Lnet/minecraft/util/Hand;",
            opcode = org.objectweb.asm.Opcodes.PUTFIELD))
    private void club$beginSwing(Hand hand, boolean fromServer, CallbackInfo ci) {
        if ((Object) this instanceof net.minecraft.client.network.ClientPlayerEntity local) SwingOrigin.begin(local, hand);
    }

    @ModifyReturnValue(method = "getHandSwingDuration", at = @At("RETURN"))
    private int club$swingDuration(int original) {
        if ((Object) this != MinecraftClient.getInstance().player) return original;
        return AnimationModule.swingTicks(original, AnimationModule.speed());
    }
}
