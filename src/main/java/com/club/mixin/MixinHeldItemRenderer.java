package com.club.mixin;

import com.club.modules.animations.AnimationModule;
import com.club.modules.animations.Pose;
import com.club.modules.animations.SwingOrigin;
import com.club.modules.animations.VanillaSwing;
import com.club.modules.hands.HandsModule;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.client.network.AbstractClientPlayerEntity;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.item.HeldItemRenderer;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.util.Arm;
import net.minecraft.util.Hand;
import net.minecraft.util.math.RotationAxis;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArgs;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.invoke.arg.Args;

/** Camera-space hand positioning and item-local swing poses. */
@Mixin(HeldItemRenderer.class)
public class MixinHeldItemRenderer {

    /** How far the blocking shield drops, in HeldItemRenderer item-space units (applyEquipOffset moves a full
     *  equip by 0.6). Baked in, no setting — one edit here is the only way to retune it, by owner's design. */
    private static final float LOW_SHIELD_DROP = 0.45f;

    /** Current eased drop, advanced once per frame while a shield renders. A short ease (not a hard step) so
     *  the shield settles into and out of the lowered pose smoothly instead of snapping — see the block in
     *  {@link #club$preItem} for why the gate is client-stable rather than the flickering isUsingItem() flag. */
    @Unique private final float[] club$shieldDrop = new float[2];
    @Unique private final long[] club$shieldAt = new long[2];

    /**
     * The call our pose brackets. Two independent changes hide in this one string, and BOTH are invisible to
     * the compiler — an {@code @At} target is text, and text does not fail to build. It fails at startup, and
     * {@code "required": true} makes that fatal (owner's 1.21.8 run: "Scanned 0 target(s)").
     *
     * <p>Measured out of the mappings, because the class moved AND was renamed, at different releases:</p>
     * <table>
     *   <tr><td>1.21.1</td><td>{@code client/render/model/json/ModelTransformationMode}</td><td>+ boolean</td></tr>
     *   <tr><td>1.21.2 – 1.21.4</td><td>{@code item/ModelTransformationMode} (moved)</td><td>+ boolean</td></tr>
     *   <tr><td>1.21.5 – 1.21.8</td><td>{@code item/ItemDisplayContext} (renamed)</td><td>boolean dropped</td></tr>
     *   <tr><td>1.21.9 +</td><td>…and {@code VertexConsumerProvider} → {@code OrderedRenderCommandQueue}</td><td></td></tr>
     * </table>
     *
     * <p>FOUR rows now, from four separate releases, on ONE string. Nothing about the name ever changed
     * after 1.21.5 — every later break is a parameter type, which is why the checker had to learn to read
     * descriptors before it could see any of this.</p>
     *
     * <p>A single guess would have been wrong on two of the three rows, and silently: this reads as "the
     * sword animation just doesn't play" long before anyone suspects a string.</p>
     */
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

    @Unique private final org.joml.Vector3f club$grip = new org.joml.Vector3f();
    @Unique private boolean club$foodPose;
    private float club$swing;
    private final Pose club$pose = new Pose();   // out-param, reused — no per-frame allocation

    // 1.21.1 has the crossbow and regular item swing translations inline. Newer nodes share swingArm.
    //? if <1.21.6 {
    @ModifyArgs(method = "renderFirstPersonItem",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/util/math/MatrixStack;translate(FFF)V", ordinal = 3))
    private void club$tuneCrossbowOffset(Args translation) {
        club$scaleStockTranslation(translation);
    }

    @ModifyArgs(method = "renderFirstPersonItem",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/util/math/MatrixStack;translate(FFF)V", ordinal = 12))
    //?} else {
    /*@ModifyArgs(method = "swingArm", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/util/math/MatrixStack;translate(FFF)V"))*/
    //?}
    private void club$tuneStockOffset(Args translation) {
        club$scaleStockTranslation(translation);
    }

    @Unique
    private static void club$scaleStockTranslation(Args translation) {
        float amplitude = AnimationModule.vanillaAmplitude();
        if (amplitude == 1f) return;
        for (int axis = 0; axis < 3; axis++)
            translation.set(axis, (float) translation.get(axis) * amplitude);
    }

    @Inject(method = "applySwingOffset", at = @At("HEAD"), cancellable = true)
    private void club$tuneStockRotation(MatrixStack matrices, Arm side, float progress, CallbackInfo ci) {
        float amplitude = AnimationModule.vanillaAmplitude();
        if (amplitude == 1f) return;
        int arm = side == Arm.RIGHT ? 1 : -1;
        VanillaSwing.rotate(matrices, VanillaSwing.sample(club$pose, progress, amplitude, arm), arm);
        ci.cancel();
    }

    /**
     * Kill the vanilla "equip dip" on air/entity hits. {@code updateHeldItems}
     * drives {@code equipProgressMainHand} from {@code getAttackCooldownProgress};
     * a fresh attack resets the cooldown, so the main hand sinks ~0.6 blocks and
     * floats back up. When our animation owns the swing we pin the progress to 1
     * (cooldown finished) so only our pose plays — block hits already read 1 here.
     * Item-switch equip animations are unaffected (they don't go through this call).
     */
    //? if <1.21.11 {
    @ModifyExpressionValue(
            method = "updateHeldItems",
            at = @At(value = "INVOKE",
                    target = "Lnet/minecraft/client/network/ClientPlayerEntity;getAttackCooldownProgress(F)F"))
    //?} else {
    /*// 1.21.11 renamed the thing this reads: updateHeldItems now asks getHandEquippingProgress, and
    // getAttackCooldownProgress still EXISTS — it is simply no longer what drives the dip. So the name
    // resolves, the enclosing method resolves, and the injection finds nothing. Read out of 1.21.11's own
    // updateHeldItems bytecode, not guessed; the offline checker flagged it before anyone launched.
    @ModifyExpressionValue(
            method = "updateHeldItems",
            at = @At(value = "INVOKE",
                    target = "Lnet/minecraft/client/network/ClientPlayerEntity;getHandEquippingProgress(F)F"))*/
    //?}
    private float club$noCooldownDip(float original) {
        return AnimationModule.overridesVanillaSwing() ? 1.0f : original;
    }

    /**
     * THE OTHER HALF OF THE EQUIP DIP — the one that fires when you HIT SOMETHING (owner, v0.1.3: "при
     * попадании по игроку меч продолжает моментами опускаться вниз"). {@link #club$noCooldownDip} kills the
     * cooldown-driven dip, but {@code updateHeldItems} has a SECOND path to it.
     *
     * <p>The bytecode: {@code if (ItemStack.areEqual(this.mainHand, current)) this.mainHand = current;} —
     * the field is refreshed only when the two are equal. Later, {@code equipProgress += clamp((this.mainHand
     * == current ? f³ : 0.0) - equipProgress, ...)} dips toward 0 when the references differ. And in 1.21 an
     * item's DAMAGE is a component, so {@code areEqual} returns false the instant your sword loses a point of
     * durability — which is exactly when you land a hit. The field is not refreshed, the reference check
     * fails, and the hand dips. It looks intermittent because it tracks connecting hits, not swings.
     *
     * <p>Fix: while our animation owns the swing, treat a stack that is the SAME ITEM (ignoring damage,
     * count, any component) as equal, so the field refreshes and the dip never arms. A genuine item switch
     * (sword → pickaxe) is a different item, still returns the real {@code false}, and still plays vanilla's
     * equip animation — which is correct. Main hand only (ordinal 0): the report is the sword, and the
     * off-hand does not carry our attack pose.
     */
    /**
     * <b>1.21.4 moved the call this wraps one level down.</b> {@code updateHeldItems} no longer asks
     * {@code ItemStack.areEqual} itself — it asks its own {@code shouldSkipHandAnimationOnSwap(a, b)}, which
     * asks {@code areEqual} and then falls back to whether the item's MODEL declares a swap animation:
     *
     * <pre>{@code if (ItemStack.areEqual(a, b)) return true;
     * return !itemModelManager.hasHandAnimationOnSwap(b);}</pre>
     *
     * <p>So the injection point vanished while the method it lived in stayed put, and the mod compiled and
     * died at startup with "Scanned 0 target(s)" — the same shape of failure as the held-item target above,
     * for a completely different reason. Measured: absent in 1.21.3, present from 1.21.4.</p>
     *
     * <p>The wrap simply moves down with it. The new method takes the SAME two stacks and means the same
     * thing — true = do not play the swap animation — so the body below is unchanged, and on both sides of
     * the boundary we are answering exactly the question the dip is decided by.</p>
     */
    //? if <1.21.4 {
    @WrapOperation(
            method = "updateHeldItems",
            at = @At(value = "INVOKE",
                    target = "Lnet/minecraft/item/ItemStack;areEqual(Lnet/minecraft/item/ItemStack;Lnet/minecraft/item/ItemStack;)Z",
                    ordinal = 0))
    private boolean club$noSwapDipOnDamage(ItemStack a, ItemStack b, Operation<Boolean> original) {
        if (club$sameItemMidSwing(a, b)) return true;
        return original.call(a, b);
    }
    //?} else {
    /*@WrapOperation(
            method = "updateHeldItems",
            at = @At(value = "INVOKE",
                    target = "Lnet/minecraft/client/render/item/HeldItemRenderer;shouldSkipHandAnimationOnSwap(Lnet/minecraft/item/ItemStack;Lnet/minecraft/item/ItemStack;)Z",
                    ordinal = 0))
    private boolean club$noSwapDipOnDamage(HeldItemRenderer self, ItemStack a, ItemStack b, Operation<Boolean> original) {
        // The receiver is in the signature because the call we now wrap is an INSTANCE method — areEqual was
        // static, shouldSkipHandAnimationOnSwap is not, and @WrapOperation hands the wrapper everything the
        // original invoke consumed, receiver first. Nothing else changes.
        if (club$sameItemMidSwing(a, b)) return true;
        return original.call(self, a, b);
    }*/
    //?}

    /** The decision itself, shared by both wrappers above: the same item mid-swing is not a swap. */
    @Unique
    private boolean club$sameItemMidSwing(ItemStack a, ItemStack b) {
        var player = net.minecraft.client.MinecraftClient.getInstance().player;
        return AnimationModule.overridesVanillaSwing() && player != null && player.handSwinging
                && a != null && b != null && !a.isEmpty() && !b.isEmpty() && a.isOf(b.getItem())
                && a.isDamageable() && a.getDamage() != b.getDamage() && a.getCount() == b.getCount()
                && a.getName().equals(b.getName());
    }

    /**
     * Capture the real swing; zero it so vanilla never swings (unless Vanilla mode).
     *
     * <p>The DESCRIPTOR is the version-specific part, not the name: 1.21.9 swapped this overload's
     * {@code VertexConsumerProvider.Immediate} for an {@code OrderedRenderCommandQueue}. {@code renderItem}
     * still exists, {@code getHandSwingProgress} is still called inside it — only the parameter type moved,
     * so the selector matches nothing and mixin kills the client at startup.</p>
     *
     * <p>The offline checker walked straight past this: it pulled the NAME out of {@code method = "..."} and
     * never read the descriptor after it, so an overload that exists satisfied a selector that does not.
     * Sixth shape of the same failure, sixth piece of the signature it was not reading. Fixed there too.</p>
     */
    //? if <1.21.9 {
    @ModifyExpressionValue(
            method = "renderItem(FLnet/minecraft/client/util/math/MatrixStack;Lnet/minecraft/client/render/VertexConsumerProvider$Immediate;Lnet/minecraft/client/network/ClientPlayerEntity;I)V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/network/ClientPlayerEntity;getHandSwingProgress(F)F"))
    //?} else {
    /*@ModifyExpressionValue(
            method = "renderItem(FLnet/minecraft/client/util/math/MatrixStack;Lnet/minecraft/client/render/command/OrderedRenderCommandQueue;Lnet/minecraft/client/network/ClientPlayerEntity;I)V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/network/ClientPlayerEntity;getHandSwingProgress(F)F"))*/
    //?}
    private float club$captureSwing(float original) {
        club$swing = 0f;
        if (!AnimationModule.enabled()) return original;
        if (!SwingOrigin.active(net.minecraft.client.MinecraftClient.getInstance().player)) return 0f;
        club$swing = original;
        return AnimationModule.overridesVanillaSwing() ? 0f : original;
    }

    /**
     * <b>A SIXTH shape of the same failure, and the one that costs a launch to see.</b> An {@code @Inject}
     * handler's parameters are not decoration — mixin matches them against the TARGET's parameters, and a
     * mismatch is not a warning, it is "Scanned 0 target(s)" at startup. The bracketed call is not the only
     * thing that changed at 1.21.9: {@code renderFirstPersonItem} ITSELF now takes an
     * {@code OrderedRenderCommandQueue} where it took a {@code VertexConsumerProvider}. Measured:
     *
     * <pre>{@code 1.21.8   (…Lclass_4587;Lclass_4597;I)V     ← VertexConsumerProvider
     * 1.21.9   (…Lclass_4587;Lclass_11659;I)V    ← OrderedRenderCommandQueue}</pre>
     *
     * <p>The parameter is threaded through untouched — we never call it, we only have to name its type to be
     * allowed to stand next to it. Hence the type swaps and the body does not: duplicating fifty lines of pose
     * maths to change one word would guarantee the two copies drift.</p>
     */
    @Inject(method = "renderFirstPersonItem", at = @At(value = "INVOKE", ordinal = 0,
            target = "Lnet/minecraft/client/util/math/MatrixStack;push()V", shift = At.Shift.AFTER))
    private void club$handOrigin(AbstractClientPlayerEntity player, float tickDelta, float pitch, Hand hand,
                              float swingProgress, ItemStack item, float equipProgress,
                              MatrixStack matrices,
                              //? if <1.21.9 {
                              VertexConsumerProvider vertexConsumers,
                              //?} else {
                              /*net.minecraft.client.render.command.OrderedRenderCommandQueue vertexConsumers,*/
                              //?}
                              int light,
                              CallbackInfo ci) {
        club$foodPose = false;
        if (item.isOf(Items.FILLED_MAP)) return;
        boolean right = (player.getMainArm() == Arm.RIGHT) == (hand == Hand.MAIN_HAND);
        if (HandsModule.isActive(right)) {
            // Use a single mirrored camera frame before eating, drinking and equipping rotate the item.
            matrices.translate(HandsModule.horizontal(HandsModule.offsetX(right), right),
                    HandsModule.offsetY(right), HandsModule.offsetZ(right));
            float sc = HandsModule.scale(right);
            float x = right ? .56f : -.56f;
            if (sc != 1f) {
                matrices.translate(x, -.52f, -.72f);
                matrices.scale(sc, sc, sc);
                matrices.translate(-x, .52f, .72f);
            }
            if (!item.isEmpty() && player.getItemUseTimeLeft() > 0 && player.getActiveHand() == hand) {
                String action = item.getUseAction().name();
                club$foodPose = action.equals("EAT") || action.equals("DRINK");
                if (club$foodPose) matrices.peek().getPositionMatrix().transformPosition(x, -.52f, -.72f, club$grip);
            }
        }
        // Bare hands take a separate vanilla render branch and never reach renderItem.
        if (item.isEmpty() && SwingOrigin.matches(hand, item) && AnimationModule.overridesVanillaSwing()
                && !(player.getItemUseTimeLeft() > 0 && player.getActiveHand() == hand)) {
            int arm = right ? 1 : -1;
            var p = AnimationModule.pose(club$pose, club$swing, arm);
            if (p != null) {
                matrices.translate(arm * .56f + p.tx, -.52f + p.ty, -.72f + p.tz);
                matrices.multiply(RotationAxis.POSITIVE_Z.rotationDegrees(p.rz * .38f));
                matrices.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(p.ry * .42f));
                matrices.multiply(RotationAxis.POSITIVE_X.rotationDegrees(p.rx * .48f));
                matrices.translate(-arm * .56f, .52f, .72f);
            }
        }
    }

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

        boolean main = hand == Hand.MAIN_HAND;
        // Visual side of THIS hand: main hand renders on the player's main arm,
        // the off-hand on the opposite side. Each side is configured independently.
        boolean rightSide = (player.getMainArm() == Arm.RIGHT) == main;

        // Preserve the vertical bob and tilt. Keep the horizontal grip tied to the configured side.
        if (club$foodPose) {
            var matrix = matrices.peek().getPositionMatrix();
            matrix.m30(club$grip.x + (matrix.m30() - club$grip.x) * .32f);
        }

        // Low Shield, take two — the jitter was isUsingItem(). Measured in LivingEntity: setCurrentHand and
        // clearActiveItem write activeHand and itemUseTimeLeft IMMEDIATELY on the local player, but the
        // isUsingItem() DataTracker flag only server-side, so that flag lags a round trip AND flickers around
        // the confirm/release edge — the server's "use started" packet can land a frame either side of the
        // client's release. Gating on the flag (even alongside useTimeLeft) let that flicker toggle the drop:
        // off → on → off in a couple of frames, exactly the "туда-сюда" the owner hit on a medium-length hold.
        //
        // getItemUseTimeLeft() > 0 is the CLIENT-STABLE truth instead: set the instant you press, cleared the
        // instant you release, never touched by the flag. It is true cleanly for the whole block and for a
        // shield is only ever true while blocking, so it needs no isUsingItem() and cannot flicker. The short
        // ease then absorbs the one honest transition each way (press/release) so the shield settles rather
        // than snaps — and absorbs vanilla's OWN brief raise-flash too, which we cannot remove but no longer
        // amplify. Advanced once per frame, here, because this branch runs only for the hand holding a shield.
        // −Y is DOWN (applyEquipOffset lowers the same way). Items.SHIELD only — a modded shield keeps vanilla
        // placement rather than risk an isShield guess.
        int side = main ? 0 : 1;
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

        // Custom attack pose — only on the hand that actually swung (vanilla gates the swing it
        // hands out by player.preferredHand; the captured progress belongs to that hand alone),
        // and not while VANILLA IS ALREADY DRAWING ITS OWN item-use pose for THIS hand.
        //
        // That last clause used to read `!player.isUsingItem()`, and it is not the complement of vanilla's
        // condition — the gap is a hole, not a rounding error. Vanilla takes its use-pose branch only when
        // ALL THREE hold (renderFirstPersonItem, 1.21.1 bytecode @643-662, and @199-218 for the crossbow):
        //     isUsingItem() && getItemUseTimeLeft() > 0 && getActiveHand() == hand
        // Two consequences of the old, broader gate, both of which SILENCE the animation entirely:
        //
        //  • Off-hand use. Shield up, food or a bow in the OFF hand: isUsingItem() is true, but
        //    getActiveHand() != MAIN_HAND, so vanilla renders the MAIN hand through its ORDINARY branch —
        //    with the swing club$captureSwing already zeroed. Vanilla therefore draws the rest pose, and
        //    the old gate refused to draw ours on top. The sword swung with NO animation at all.
        //  • Latency. isUsingItem() is not a local fact: it reads the LIVING_FLAGS DataTracker bit, and
        //    setCurrentHand only writes that bit when !world.isClient (LivingEntity @36-42). For the LOCAL
        //    player it is server-authoritative and lags by a round trip in BOTH directions, so for ~1 RTT
        //    after releasing right-click the gate still said "using" and ate the first swing after a block.
        //
        // Zeroing the swing is unconditional on overridesVanillaSwing(); the pose must be too, minus exactly
        // the frames vanilla is posing the hand itself. Anything wider is a frame with no animation from
        // either side — and "zero must be able to mean broken".
        Hand swingHand = player.preferredHand != null ? player.preferredHand : Hand.MAIN_HAND;
        boolean vanillaUsePose = player.getItemUseTimeLeft() > 0
                && player.getActiveHand() == hand;
        if (hand == swingHand && !vanillaUsePose && SwingOrigin.matches(hand, item) && AnimationModule.overridesVanillaSwing()) {
            int arm = rightSide ? 1 : -1;
            Pose pose = AnimationModule.pose(club$pose, club$swing, arm);
            if (pose != null && !pose.isIdentity()) {
                // rotate about the grip (current origin), paired with the arc translate
                matrices.translate(pose.tx, pose.ty, pose.tz);
                if (pose.rz != 0) matrices.multiply(RotationAxis.POSITIVE_Z.rotationDegrees(pose.rz));
                if (pose.ry != 0) matrices.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(pose.ry));
                if (pose.rx != 0) matrices.multiply(RotationAxis.POSITIVE_X.rotationDegrees(pose.rx));
            }
        }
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
