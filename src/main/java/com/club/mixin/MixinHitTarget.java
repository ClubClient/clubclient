package com.club.mixin;

import com.club.modules.hitoutline.HitOutline;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.WorldRenderer;
import net.minecraft.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

//? if >=1.21.11 {
/*import net.minecraft.client.render.entity.state.EntityRenderState;

@Mixin(net.minecraft.client.render.entity.EntityRenderer.class)
abstract class MixinHitTarget {
    @Inject(method = "getAndUpdateRenderState(Lnet/minecraft/entity/Entity;F)Lnet/minecraft/client/render/entity/state/EntityRenderState;",
            at = @At("RETURN"))
    private void club$hitColor(Entity entity, float delta, CallbackInfoReturnable<EntityRenderState> cir) {
        EntityRenderState state = cir.getReturnValue();
        if (state.outlineColor == 0 && HitOutline.active(entity)) state.outlineColor = HitOutline.WHITE;
    }
}
*///?} else {
@Mixin(WorldRenderer.class)
abstract class MixinHitTarget {
    // Keep vanilla's global outline and team colour queries unchanged.
    //? if <1.21.5 {
    @WrapOperation(method = "render",
    //?} else {
    /*@WrapOperation(method = {"getEntitiesToRender", "renderEntities"},
    *///?}
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/MinecraftClient;hasOutline(Lnet/minecraft/entity/Entity;)Z"))
    private boolean club$includeHit(MinecraftClient client, Entity entity, Operation<Boolean> original) {
        return original.call(client, entity) || HitOutline.active(entity);
    }

    //? if <1.21.5 {
    @WrapOperation(method = "render",
    //?} else {
    /*@WrapOperation(method = "renderEntities",
    *///?}
            at = @At(value = "INVOKE", target = "Lnet/minecraft/entity/Entity;getTeamColorValue()I"))
    private int club$hitColor(Entity entity, Operation<Integer> original) {
        if (HitOutline.active(entity) && !MinecraftClient.getInstance().hasOutline(entity))
            return HitOutline.WHITE;
        return original.call(entity);
    }
}
//?}
