package com.club.mixin;

import org.spongepowered.asm.mixin.Mixin;
import net.minecraft.client.render.entity.LivingEntityRenderer;

@Mixin(LivingEntityRenderer.class)
abstract class MixinHitInvisible {
    // Older versions route only the visible features to the outline provider.
    //? if >=1.21.11 {
    /*@org.spongepowered.asm.mixin.injection.Inject(method = "getRenderLayer", at = @org.spongepowered.asm.mixin.injection.At("HEAD"), cancellable = true)
    private void club$skipInvisibleSkin(net.minecraft.client.render.entity.state.LivingEntityRenderState state,
                                        boolean visible, boolean translucent, boolean glowing,
                                        org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable<net.minecraft.client.render.RenderLayer> cir) {
        if (!visible && !translucent && state.outlineColor == com.club.modules.hitoutline.HitOutline.WHITE)
            cir.setReturnValue(null);
    }*/
    //?}
}
