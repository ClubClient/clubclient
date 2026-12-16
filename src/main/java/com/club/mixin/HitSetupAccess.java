package com.club.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

//? if <1.21.11 {
import com.google.common.collect.ImmutableList;
import net.minecraft.client.render.RenderPhase;

@Mixin(targets = "net.minecraft.client.render.RenderLayer$MultiPhaseParameters")
public interface HitSetupAccess {
    @Accessor("phases") ImmutableList<RenderPhase> club$phases();
}
//?} else {
/*import net.minecraft.client.render.LayeringTransform;
import net.minecraft.client.render.RenderSetup;

@Mixin(RenderSetup.class)
public interface HitSetupAccess {
    @Accessor("layeringTransform") LayeringTransform club$layering();
}
*///?}
