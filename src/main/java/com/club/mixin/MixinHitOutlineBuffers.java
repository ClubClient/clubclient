package com.club.mixin;

import com.club.modules.hitoutline.HitOutline;
import com.club.modules.hitoutline.OutlineBatch;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.client.render.OutlineVertexConsumerProvider;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.render.VertexConsumerProvider;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(OutlineVertexConsumerProvider.class)
abstract class MixinHitOutlineBuffers {
    @Unique private final OutlineBatch club$hits = new OutlineBatch();
    //? if <1.21.11 {
    @Shadow private int red;
    @Shadow private int green;
    @Shadow private int blue;
    //?} else {
    /*@Shadow private int OUTLINE_COLOR;*/
    //?}

    @WrapOperation(method = "getBuffer", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/render/VertexConsumerProvider$Immediate;getBuffer(Lnet/minecraft/client/render/RenderLayer;)Lnet/minecraft/client/render/VertexConsumer;"))
    private VertexConsumer club$collectHit(VertexConsumerProvider.Immediate provider, RenderLayer layer,
                                            Operation<VertexConsumer> original, @Local(argsOnly = true) RenderLayer source) {
        //? if <1.21.11 {
        boolean marked = red == 254 && green == 254 && blue == 254;
        //?} else {
        /*boolean marked = OUTLINE_COLOR == HitOutline.WHITE;*/
        //?}
        return marked && layer.isOutline() ? club$hits.vertices(layer, source) : original.call(provider, layer);
    }

    @Inject(method = "draw", at = @At("HEAD"))
    private void club$drawHits(CallbackInfo ci) {
        club$hits.flush();
    }
}
