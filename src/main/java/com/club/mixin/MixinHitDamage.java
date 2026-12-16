package com.club.mixin;

import com.club.modules.hitoutline.HitOutline;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayNetworkHandler;
import net.minecraft.network.packet.s2c.play.EntityDamageS2CPacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ClientPlayNetworkHandler.class)
abstract class MixinHitDamage {
    // Includes projectile damage attributed to the local player.
    @Inject(method = "onEntityDamage", at = @At("TAIL"))
    private void club$onDamage(EntityDamageS2CPacket event, CallbackInfo ci) {
        var client = MinecraftClient.getInstance();
        if (client.world != null && client.player != null && event.sourceCauseId() == client.player.getId())
            HitOutline.mark(client.world.getEntityById(event.entityId()));
    }
}
