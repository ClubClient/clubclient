package com.club.mixin;

import com.club.modules.fullbright.FullbrightModule;
import net.minecraft.client.render.LightmapTextureManager;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LightmapTextureManager.class)
public abstract class MixinLightmapTextureManager {
    @Shadow private boolean dirty;
    //? if <1.21.5 {
    @Shadow @Final private net.minecraft.client.texture.NativeImage image;
    @Shadow @Final private net.minecraft.client.texture.NativeImageBackedTexture texture;
    //?} else {
    /*@Shadow @Final private com.mojang.blaze3d.textures.GpuTexture glTexture;*/
    //?}
    @Unique private boolean club$white;

    // Gamma cannot brighten zero light. Keep the entire sky/block lookup white until switched off.
    // State belongs to this texture, so a newly constructed manager also gets its first upload.
    @Inject(method = "update", at = @At("HEAD"), cancellable = true)
    private void club$fullbright(float delta, CallbackInfo ci) {
        if (!FullbrightModule.on()) {
            if (club$white) {
                club$white = false;
                dirty = true; // rebuild in this call, even between ticks
            }
            return;
        }
        if (!club$white) {
            //? if <1.21.5 {
            image.fillRect(0, 0, image.getWidth(), image.getHeight(), -1);
            texture.upload();
            //?} else {
            /*com.mojang.blaze3d.systems.RenderSystem.getDevice().createCommandEncoder()
                    .clearColorTexture(glTexture, -1);*/
            //?}
            club$white = true;
        }
        ci.cancel();
    }
}
