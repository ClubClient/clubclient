package com.club.mixin;

import com.club.modules.itemview.FlatItems;
import com.club.config.ClubConfig;
import com.club.hud.HudManager;
import com.club.modules.saturation.SaturationRender;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.hud.InGameHud;
import net.minecraft.entity.player.PlayerEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArgs;
import org.spongepowered.asm.mixin.injection.invoke.arg.Args;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Hooks for the status effects and saturation overlays.
 *
 * <ol>
 *   <li><b>Hide the vanilla status-effect overlay</b> while Club's Effects HUD can replace it.</li>
 *   <li><b>Saturation module</b> (AppleSkin-style): after vanilla has drawn the food and health bars, overlay
 *       the hidden saturation reserve and a held-food restore preview. Gated on {@code saturation}; off means
 *       the bars are never touched.</li>
 * </ol>
 *
 * <p>Both {@code renderFood} and {@code renderHealthBar} were measured to have one identical descriptor across
 * all four versions (1.21.1/1.21.6/1.21.8/1.21.11), so these injects carry no {@code //?} split. The overlay
 * draws through {@link DrawContext#fill} exactly as vanilla drew two instructions earlier, so the 1.21.5+
 * render-recording change does not reach it.</p>
 */
@Mixin(InGameHud.class)
public class MixinInGameHud {
    @Inject(method = "render", at = @At("HEAD"))
    private void club$flatItems(DrawContext context, net.minecraft.client.render.RenderTickCounter ticks, CallbackInfo ci) {
        FlatItems.render(context);
    }

    // Change only the lighting vignette, leaving the world border warning intact.
    @com.llamalad7.mixinextras.injector.ModifyExpressionValue(method = "renderVignetteOverlay",
            at = @At(value = "FIELD", target = "Lnet/minecraft/client/gui/hud/InGameHud;vignetteDarkness:F"))
    private float club$vignette(float darkness) {
        return com.club.modules.fullbright.FullbrightModule.on() ? 0f : darkness;
    }

    @Inject(method = "renderStatusEffectOverlay", at = @At("HEAD"), cancellable = true)
    private void club$hideVanillaEffects(CallbackInfo ci) {
        if (HudManager.replacesVanillaEffects()) {
            ci.cancel();
        }
    }

    @Inject(method = "renderFood", at = @At("HEAD"))
    private void club$startFood(CallbackInfo ci) { SaturationRender.beginFood(); }

    //? if <1.21.5 {
    @ModifyArgs(method = "renderFood", at = @At(value = "INVOKE", ordinal = 0,
            target = "Lnet/minecraft/client/gui/DrawContext;drawGuiTexture(Lnet/minecraft/util/Identifier;IIII)V"))
    private void club$foodIcon(Args args) {
        if (ClubConfig.get().saturation) SaturationRender.foodIcon(args.get(1), args.get(2));
    }
    //?} else {
    /*@ModifyArgs(method = "renderFood", at = @At(value = "INVOKE", ordinal = 0,
            target = "Lnet/minecraft/client/gui/DrawContext;drawGuiTexture(Lcom/mojang/blaze3d/pipeline/RenderPipeline;Lnet/minecraft/util/Identifier;IIII)V"))
    private void club$foodIcon(Args args) {
        if (ClubConfig.get().saturation) SaturationRender.foodIcon(args.get(2), args.get(3));
    }*/
    //?}

    @Inject(method = "renderHealthBar", at = @At("HEAD"))
    private void club$startHearts(CallbackInfo ci) { SaturationRender.beginHearts(); }

    // Only read the two coordinates at the container draw. @ModifyArgs generates an external
    // accessor for HeartType, which is package-private in the distributed Minecraft jar.
    // HeartOverlayHookTest checks these two local slots against each supported game version.
    @Inject(method = "renderHealthBar", at = @At(value = "INVOKE", ordinal = 0,
            target = "Lnet/minecraft/client/gui/hud/InGameHud;drawHeart(Lnet/minecraft/client/gui/DrawContext;Lnet/minecraft/client/gui/hud/InGameHud$HeartType;IIZZZ)V"))
    private void club$heartIcon(CallbackInfo ci, @Local(index = 20) int x, @Local(index = 21) int y) {
        if (ClubConfig.get().saturation) SaturationRender.heartIcon(x, y);
    }

    @Inject(method = "renderFood", at = @At("TAIL"))
    private void club$saturationFood(DrawContext ctx, PlayerEntity player, int top, int right, CallbackInfo ci) {
        if (ClubConfig.get().saturation) {
            SaturationRender.onRenderFood(ctx, player, top, right);
        }
    }

    /**
     * Ghost hearts for the health natural regen would restore. The handler mirrors the full target parameter
     * list (measured identical on all four) up to the {@link CallbackInfo}; only {@code x}, {@code y},
     * {@code maxHealth} and {@code health} are used.
     */
    @Inject(method = "renderHealthBar", at = @At("TAIL"))
    private void club$saturationHealth(DrawContext ctx, PlayerEntity player, int x, int y, int lines,
                                       int regeneratingHeartIndex, float maxHealth, int lastHealth, int health,
                                       int absorption, boolean blinking, CallbackInfo ci) {
        if (ClubConfig.get().saturation) {
            SaturationRender.onRenderHealth(ctx, player, x, y, maxHealth, health, lines);
        }
    }
}
