package com.club.harness;

import com.club.hud.TargetHud;
import net.minecraft.client.MinecraftClient;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.decoration.ArmorStandEntity;
import net.minecraft.entity.projectile.ProjectileUtil;
import net.minecraft.util.hit.EntityHitResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;


/** Local-only comparison of the replaced target lookup on a dense client fixture. Excluded from jars. */
final class CrowdProbe {
    private static volatile int sink;
    private static final int FIRST = -1_000_001, COUNT = 80;
    static void spawn(MinecraftClient mc) {
        if (mc.getServer() == null) throw new IllegalStateException("Local fixture only");
        var eye = mc.player.getEyePos();
        var view = mc.player.getRotationVec(1);
        var side = view.crossProduct(new Vec3d(0,1,0)).normalize();
        for (int i=0; i<COUNT; i++) {
            var profile = new com.mojang.authlib.GameProfile(new java.util.UUID(42,i+1), "Crowd" + i);
            var bot = new net.minecraft.client.network.OtherClientPlayerEntity(mc.world,profile);
            bot.setId(FIRST-i);
            var p = eye.add(view.multiply(1.7 + .25*(i/10))).add(side.multiply((i%10-5)*.24));
            bot.setPosition(p.x,p.y-1.1,p.z);
            bot.setNoGravity(true);
            mc.world.addEntity(bot);
        }
    }
    static int count(MinecraftClient mc) {
        int n = 0;
        for (int i = 0; i < COUNT; i++) if (mc.world.getEntityById(FIRST - i) != null) n++;
        return n;
    }

    static void clear(MinecraftClient mc) {
        for (int i = 0; i < COUNT; i++) mc.world.removeEntity(FIRST - i, Entity.RemovalReason.DISCARDED);
    }

    static void outlines(MinecraftClient mc, boolean visible) {
        if (mc.getServer() == null) throw new IllegalStateException("Local fixture only");
        //? if >=1.21.11 {
        /*var key = net.minecraft.client.gui.hud.debug.DebugHudEntries.ENTITY_HITBOXES;
        if (mc.debugHudEntryList.isEntryVisible(key) != visible) mc.debugHudEntryList.toggleVisibility(key);*/
        //?} else {
        mc.getEntityRenderDispatcher().setRenderHitboxes(visible);
        //?}
        if (!visible) {
            for (int i=0; i<2; i++) mc.world.removeEntity(FIRST-i,Entity.RemovalReason.DISCARDED);
            return;
        }
        var view = mc.player.getRotationVec(1);
        var center = mc.player.getEyePos().add(view.multiply(3.1)).add(0,-1.05,0);
        var side = view.crossProduct(new Vec3d(0,1,0)).normalize();
        for (int i=0; i<2; i++) {
            var profile = new com.mojang.authlib.GameProfile(new java.util.UUID(42,1), "Player");
            Entity model = i==0 ? new net.minecraft.client.network.OtherClientPlayerEntity(mc.world,profile)
                    : new net.minecraft.entity.passive.PigEntity(net.minecraft.entity.EntityType.PIG,mc.world);
            var p=center.add(side.multiply(i==0 ? -.80 : .80));
            model.setId(FIRST-i);
            model.setPosition(p.x,p.y,p.z);
            model.setNoGravity(true);
            mc.world.addEntity(model);
        }
    }

    static String run(MinecraftClient mc) {
        int count = 0;
        for (int i=0; i<COUNT; i++) if (mc.world.getEntityById(FIRST-i)!=null) count++;
        long[] before=new long[101], after=new long[before.length];
        int oldHits=0, newHits=0;
        try {
            for (int pass=-24;pass<before.length;pass++) {
                for (int j=0; j<2; j++) {
                    boolean prior = (pass+j)%2==0;
                    long start=System.nanoTime();
                    for (int k=0; k<16; k++) {
                        if (!prior) TargetHud.frame(mc,1);
                        var entity=prior ? raycastTarget(mc,1) : TargetHud.current();
                        sink=entity == null ? 0 : entity.getId();
                        if (sink <= FIRST && sink > FIRST-COUNT) {
                            if (prior) oldHits++; else newHits++;
                        }
                    }
                    if (pass>=0) (prior ? before : after)[pass]=(System.nanoTime()-start)/16;
                }
            }
        } finally {
            for(int i=0;i<COUNT;i++) mc.world.removeEntity(FIRST-i,Entity.RemovalReason.DISCARDED);
            TargetHud.clear();
        }
        java.util.Arrays.sort(before);
        java.util.Arrays.sort(after);
        return "CROWD players="+count+" hits="+oldHits+"/"+newHits+" lookup ns median="+before[50]+"/"+after[50]+" p95="+before[95]+"/"+after[95];
    }
    private static LivingEntity raycastTarget(MinecraftClient mc, float tickDelta) {
        Entity camera = mc.getCameraEntity();
        if (camera == null || mc.world == null) return null;
        double reach = 4.0;
        Vec3d start = camera.getCameraPosVec(tickDelta);
        Vec3d dir = camera.getRotationVec(tickDelta);
        Vec3d end = start.add(dir.multiply(reach));
        double maxSq = reach * reach;
        HitResult block = camera.raycast(reach, tickDelta, false);
        if (block.getType() != HitResult.Type.MISS) maxSq = block.getPos().squaredDistanceTo(start);
        Box box = camera.getBoundingBox().stretch(dir.multiply(reach)).expand(1.0);
        EntityHitResult hit = ProjectileUtil.raycast(camera, start, end, box,
                e -> e instanceof LivingEntity && e != camera && !e.isSpectator() && e.isAlive() && e.canHit()
                        && !(e instanceof ArmorStandEntity) && !e.isInvisible(),
                maxSq);
        if (hit != null && hit.getEntity() instanceof LivingEntity le) return le;
        return null;
    }
}
