package com.club.mixin;

import com.club.modules.hitoutline.HitLayer;
import net.minecraft.client.render.BuiltBuffer;
import net.minecraft.client.render.RenderLayer;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

//? if <1.21.11 {
@Mixin(targets = "net.minecraft.client.render.RenderLayer$MultiPhase")
abstract class MixinHitLayer extends RenderLayer implements HitLayer {
    @Shadow @Final private MultiPhaseParameters phases;
//?} else {
/*@Mixin(RenderLayer.class)
abstract class MixinHitLayer implements HitLayer {
    @Shadow @Final private net.minecraft.client.render.RenderSetup renderSetup;
*///?}

    //? if <1.21.5 {
    private MixinHitLayer() { super("", null, null, 0, false, false, null, null); }
    //?}
    //? if >=1.21.5 && <1.21.11 {
    /*private MixinHitLayer() { super("", 0, false, false, null, null); }*/
    //?}

    @Override
    public void club$drawLayered(RenderLayer outline, BuiltBuffer buffer) {
        // Only copy layering. Starting the whole source would also change textures and targets.
        //? if <1.21.11 {
        for (var phase : ((HitSetupAccess) (Object) phases).club$phases()) {
            if (phase instanceof Layering) {
                phase.startDrawing();
                try {
                    outline.draw(buffer);
                } finally {
                    phase.endDrawing();
                }
                return;
            }
        }
        //?} else {
        /*var transform = ((HitSetupAccess) (Object) renderSetup).club$layering().getTransform();
        if (transform != null) {
            var stack = com.mojang.blaze3d.systems.RenderSystem.getModelViewStack();
            stack.pushMatrix();
            try {
                transform.accept(stack);
                outline.draw(buffer);
            } finally {
                stack.popMatrix();
            }
            return;
        }
        *///?}
        outline.draw(buffer);
    }
}
