package com.club.mixin;

import com.club.modules.itemview.FlatItems;
import net.minecraft.client.network.AbstractClientPlayerEntity;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.item.HeldItemRenderer;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.util.Hand;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Flat mode replaces the first-person picture only. Low Shield still supports the vanilla renderer. */
@Mixin(HeldItemRenderer.class)
public class MixinHeldItemRenderer {

    @Inject(method = "renderFirstPersonItem", at = @At("HEAD"), cancellable = true)
    private void club$recordItem(AbstractClientPlayerEntity player, float tickDelta, float pitch, Hand hand,
                              float swingProgress, ItemStack item, float equipProgress,
                              MatrixStack matrices,
                              //? if <1.21.9 {
                              VertexConsumerProvider vertexConsumers,
                              //?} else {
                              /*net.minecraft.client.render.command.OrderedRenderCommandQueue vertexConsumers,*/
                              //?}
                              int light,
                              CallbackInfo ci) {
        if (FlatItems.capture(hand, item, swingProgress)) ci.cancel();
    }

    @Inject(method = {"renderArm", "renderArmHoldingItem"}, at = @At("HEAD"), cancellable = true)
    private void club$hideMapArms(CallbackInfo ci) {
        if (FlatItems.active()) ci.cancel();
    }

    @Unique private static final float LOW_SHIELD_DROP = 0.45f;
    @Unique private final float[] club$shieldDrop = new float[2];
    @Unique private final long[] club$shieldAt = new long[2];

    // The item draw signature changed between Minecraft versions.
    //? if <1.21.2 {
    private static final String RENDER_ITEM =
            "Lnet/minecraft/client/render/item/HeldItemRenderer;renderItem(Lnet/minecraft/entity/LivingEntity;Lnet/minecraft/item/ItemStack;Lnet/minecraft/client/render/model/json/ModelTransformationMode;ZLnet/minecraft/client/util/math/MatrixStack;Lnet/minecraft/client/render/VertexConsumerProvider;I)V";
    //?} elif <1.21.5 {
    /*private static final String RENDER_ITEM =
            "Lnet/minecraft/client/render/item/HeldItemRenderer;renderItem(Lnet/minecraft/entity/LivingEntity;Lnet/minecraft/item/ItemStack;Lnet/minecraft/item/ModelTransformationMode;ZLnet/minecraft/client/util/math/MatrixStack;Lnet/minecraft/client/render/VertexConsumerProvider;I)V";*/
    //?} elif <1.21.9 {
    /*private static final String RENDER_ITEM =
            "Lnet/minecraft/client/render/item/HeldItemRenderer;renderItem(Lnet/minecraft/entity/LivingEntity;Lnet/minecraft/item/ItemStack;Lnet/minecraft/item/ItemDisplayContext;Lnet/minecraft/client/util/math/MatrixStack;Lnet/minecraft/client/render/VertexConsumerProvider;I)V";*/
    //?} else {
    /*private static final String RENDER_ITEM =
            "Lnet/minecraft/client/render/item/HeldItemRenderer;renderItem(Lnet/minecraft/entity/LivingEntity;Lnet/minecraft/item/ItemStack;Lnet/minecraft/item/ItemDisplayContext;Lnet/minecraft/client/util/math/MatrixStack;Lnet/minecraft/client/render/command/OrderedRenderCommandQueue;I)V";*/
    //?}

    @Inject(method = "renderFirstPersonItem",
            at = @At(value = "INVOKE", target = RENDER_ITEM, shift = At.Shift.BEFORE))
    private void club$preItem(AbstractClientPlayerEntity player, float tickDelta, float pitch, Hand hand,
                              float swingProgress, ItemStack item, float equipProgress,
                              MatrixStack matrices,
                              //? if <1.21.9 {
                              VertexConsumerProvider vertexConsumers,
                              //?} else {
                              /*net.minecraft.client.render.command.OrderedRenderCommandQueue vertexConsumers,*/
                              //?}
                              int light,
                              CallbackInfo ci) {
        matrices.push();

        // The local use timer updates immediately. Keep separate shield easing for each hand.
        int side = hand == Hand.MAIN_HAND ? 0 : 1;
        if (item.isOf(Items.SHIELD) && com.club.config.ClubConfig.get().lowShield) {
            float target = (player.getItemUseTimeLeft() > 0 && player.getActiveHand() == hand) ? LOW_SHIELD_DROP : 0f;
            long now = System.nanoTime();
            long dt = now - club$shieldAt[side];
            if (club$shieldAt[side] == 0 || dt > 250_000_000L) {
                club$shieldDrop[side] = 0;
                dt = 16_666_667L;
            }
            club$shieldAt[side] = now;
            float blend = 1f - (float) Math.exp(-dt / 47_000_000.0);
            club$shieldDrop[side] += (target - club$shieldDrop[side]) * blend;
            if (club$shieldDrop[side] > .001f) matrices.translate(0f, -club$shieldDrop[side], 0f);
        } else { club$shieldAt[side] = 0; club$shieldDrop[side] = 0; }
    }

    @Inject(method = "renderFirstPersonItem",
            at = @At(value = "INVOKE", target = RENDER_ITEM, shift = At.Shift.AFTER))
    private void club$postItem(AbstractClientPlayerEntity player, float tickDelta, float pitch, Hand hand,
                               float swingProgress, ItemStack item, float equipProgress,
                               MatrixStack matrices,
                               //? if <1.21.9 {
                               VertexConsumerProvider vertexConsumers,
                               //?} else {
                               /*net.minecraft.client.render.command.OrderedRenderCommandQueue vertexConsumers,*/
                               //?}
                               int light,
                               CallbackInfo ci) {
        matrices.pop();
    }
}
