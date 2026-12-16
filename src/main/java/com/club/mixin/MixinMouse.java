package com.club.mixin;

import com.club.modules.zoom.ZoomModule;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.client.Mouse;
import net.minecraft.client.network.ClientPlayerEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Adjusts zoom with the wheel and scales mouse sensitivity with the current magnification. */
@Mixin(Mouse.class)
public class MixinMouse {
    @Inject(method = "onMouseScroll", at = @At("HEAD"), cancellable = true)
    private void club$zoomScroll(long window, double horizontal, double vertical, CallbackInfo ci) {
        if (ZoomModule.onScroll(vertical)) ci.cancel();
    }

    /**
     * The single look seam: scale the delta by the zoom (a magnified view must turn slower — the world
     * then moves at the same speed ACROSS THE SCREEN at any zoom, Stage 58).
     *
     * <p>{@link WrapOperation}, NOT {@code @Redirect} (Stage 59 audit): {@code changeLookDirection} is
     * the single most contested call in the client — every zoom and camera
     * mod hooks it. Two {@code @Redirect}s on one instruction is an EXCLUSIVE claim: with
     * {@code "required": true} the loser's mixin fails to apply and the game refuses to launch. A wrap
     * composes: several mods can wrap the same call and each one's transform is applied.</p>
     */
    @WrapOperation(method = "updateMouse", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/network/ClientPlayerEntity;changeLookDirection(DD)V"))
    private void club$look(ClientPlayerEntity player, double dx, double dy, Operation<Void> original) {
        float s = ZoomModule.sensitivityScale();
        original.call(player, dx * s, dy * s);
    }
}
