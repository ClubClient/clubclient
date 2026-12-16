package com.club.hud;

import com.club.config.ClubConfig;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.event.player.AttackEntityCallback;
import net.minecraft.util.ActionResult;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;

/**
 * Distance at the last local attack input. AttackEntityCallback runs before a server can accept
 * or reject the attack. This is a geometric measurement only.
 *
 * <p>The reading lives for {@link #WINDOW_MS} after the hit; the element hides once it lapses (and the canvas
 * fades it out). A fresh hit refreshes both the value and the clock. Data-only — the fade in/out and the
 * white paint live in the element.
 */
public final class HitDistanceTracker {
    private HitDistanceTracker() {}

    /** How long the last-hit reading stays on screen with no new hit (1.5 s), then it dissolves. */
    public static final long WINDOW_MS = 1_500;

    private static long lastHitAt;   // local attack time (0 = none)
    private static java.util.UUID lastTarget;
    private static double lastDist;  // eye → nearest point of the struck entity's hitbox, in blocks

    /** Register the attack hook + disconnect cleanup. Called once from {@code ClubClient.init}. */
    public static void init() {
        AttackEntityCallback.EVENT.register((player, world, hand, entity, hitResult) -> {
            // CLIENT side only (singleplayer fires this on the integrated server too), and only while the
            // readout is switched on — no reason to measure a hit nobody will see.
            if (world.isClient() && entity != null && !player.isSpectator() && player.isAlive()
                    && player == net.minecraft.client.MinecraftClient.getInstance().player
                    && ClubConfig.get().hud.hitDistance) {
                lastTarget = entity.getUuid();
                record(nearestDistance(player.getEyePos(), entity.getBoundingBox()));
            }
            return ActionResult.PASS;   // we only observe the attack, never consume it
        });
        // The callback stops firing outside a world; drop the stale reading so a lingering hit from the last
        // session can't flash on the next world's first frame.
        ClientPlayConnectionEvents.DISCONNECT.register((h, c) -> clear());
        net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientWorldEvents.AFTER_CLIENT_WORLD_CHANGE.register(
                (client, world) -> clear());
    }

    private static void record(double dist) { lastDist = dist; lastHitAt = System.currentTimeMillis(); }

    /** Visibility of the last local attempt. */
    public static boolean hasHit(long now) { return within(now, lastHitAt); }

    /** Pure window test (unit-tested): a hit at {@code lastHitAt} is live at {@code now} until WINDOW_MS elapses;
     *  {@code lastHitAt == 0} means "no hit yet". */
    public static boolean within(long now, long lastHitAt) {
        return lastHitAt > 0 && now >= lastHitAt && now - lastHitAt < WINDOW_MS;
    }

    /** Distance at local attack time, from the eye to the nearest hitbox point. */
    public static double distance() { return lastDist; }

    public static void clear() { lastHitAt = 0; lastDist = 0; lastTarget = null; }

    /** Eye → the NEAREST point of {@code box} (component-wise clamp): the true reach distance of the hit,
     *  not the inflated centre distance. Pure — unit-tested. */
    public static double nearestDistance(Vec3d eye, Box box) {
        double cx = clamp(eye.x, box.minX, box.maxX);
        double cy = clamp(eye.y, box.minY, box.maxY);
        double cz = clamp(eye.z, box.minZ, box.maxZ);
        return eye.distanceTo(new Vec3d(cx, cy, cz));
    }
    private static double clamp(double v, double lo, double hi) { return v < lo ? lo : Math.min(v, hi); }

    /** Harness seam (dev only): pin a hit at a known distance so the readout can be screenshotted without a
     *  live swing. Inert in production — nothing outside com.club.harness calls it. */
    public static void recordForHarness(double dist) { lastTarget = null; record(dist); }

    static void updateTarget(net.minecraft.client.MinecraftClient mc) {
        if (lastHitAt == 0) return;
        var aimed = TargetHud.current();
        var pointed = mc.targetedEntity;
        if (!ClubConfig.get().hud.hitDistance || !hasHit(System.currentTimeMillis())
                || lastTarget != null && ((aimed != null && !lastTarget.equals(aimed.getUuid()))
                || (pointed != null && !lastTarget.equals(pointed.getUuid())))) clear();
    }
}
