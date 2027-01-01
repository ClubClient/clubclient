package com.club.modules.itemview;

import com.club.compat.Mtx;
import com.club.config.ClubConfig;
import com.club.modules.itemview.Strike.Pose;
import com.club.modules.screenstretch.ScreenStretchModule;
import com.club.ui.menu.ClubMenuScreen;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.registry.tag.ItemTags;
import net.minecraft.util.Arm;
import net.minecraft.util.Hand;

/** The real item model as drawn by the game in the inventory. No proxy arm or second preview model. */
public final class FlatItems {
    private FlatItems() {}
    private static final ItemStack SWORD = new ItemStack(Items.DIAMOND_SWORD);
    private static final ItemStack SHIELD = new ItemStack(Items.SHIELD);
    private static final ItemStack AXE = new ItemStack(Items.IRON_AXE);

    /** Owned by the menu, never persisted or written to the inventory. */
    public static final class Preview {
        public boolean right=true, play;
        public int scene;
        public float scrub;
        private long start;
        public void restart() { start=System.nanoTime(); play=true; }
        public void resume() {
            if(scrub>=1) scrub=0;
            start=System.nanoTime()-(long)(ClubConfig.get().strikes.durationNanos()*scrub);
            play=true;
        }
        public float phase() {
            if (!play) return scrub;
            long duration=ClubConfig.get().strikes.durationNanos();
            long elapsed=System.nanoTime()-start;
            if(elapsed>=duration){pause(1);return 1;}
            return Math.min(1f,(float)elapsed/duration);
        }
        public void pause(float at) { play=false; scrub=Math.clamp(at,0f,1f); }
    }

    private static final class Track {
        private float swing;
        private final SwingClock clock=new SwingClock();
        Pose update(ItemStack stack, ItemView.Motion m, long now) {
            if (stack.isEmpty() || !m.enabled || map(stack)) {
                clock.reset();
                return Pose.REST;
            }
            return m.at(clock.phase(stack.getItem(),swing,now,m.durationNanos()));
        }
    }
    private static final Track main=new Track(), off=new Track();
    public static boolean active() {
        var mc=MinecraftClient.getInstance();
        return ClubConfig.get().itemView.enabled && mc.player!=null && mc.world!=null
                && mc.getCameraEntity()==mc.player && !mc.player.isSpectator()
                && mc.options.getPerspective().isFirstPerson();
    }
    public static boolean capture(Hand hand, ItemStack stack, float swing) {
        if (!active()) return false;
        (hand==Hand.MAIN_HAND ? main : off).swing=swing;
        // Filled maps keep their readable map canvas. The arm passes are suppressed separately.
        var mc=MinecraftClient.getInstance();
        if (mc.currentScreen instanceof ClubMenuScreen menu && menu.itemPreview()!=null
                && menu.itemPreview().scene!=0) return true;
        return !map(stack);
    }
    private static boolean map(ItemStack s) {
        return s.isOf(Items.FILLED_MAP) || s.contains(net.minecraft.component.DataComponentTypes.MAP_ID);
    }
    public static void frame() { main.swing=off.swing=0; }

    public static void render(DrawContext ctx) {
        var mc=MinecraftClient.getInstance();
        if(!active() || mc.options.hudHidden || mc.player.isUsingSpyglass() || mc.player.isSleeping()) return;
        var player=mc.player;
        var preview=mc.currentScreen instanceof ClubMenuScreen menu ? menu.itemPreview() : null;
        long now=System.nanoTime();
        if(preview!=null) { main.clock.reset(); off.clock.reset(); }
        float phase=preview==null?0:preview.phase();
        boolean mainRight=player.getMainArm()==Arm.RIGHT;
        renderSide(ctx,!mainRight,Hand.OFF_HAND,off,preview,phase,now);
        renderSide(ctx,mainRight,Hand.MAIN_HAND,main,preview,phase,now);
    }
    private static void renderSide(DrawContext ctx,boolean right,Hand hand,Track track,Preview preview,float phase,long now) {
        var mc=MinecraftClient.getInstance();
        var c=ClubConfig.get();
        var stack=mc.player.getStackInHand(hand);
        if(preview!=null && preview.scene!=0) {
            stack=right==preview.right ? SWORD : switch(preview.scene) {
                case 2 -> SHIELD;
                case 3 -> AXE;
                default -> ItemStack.EMPTY;
            };
        }
        Pose motion=preview==null ? track.update(stack,c.strikes,now)
                : right==preview.right ? c.strikes.at(phase) : Pose.REST;
        if(stack.isEmpty() || map(stack))return;
        boolean shield=stack.isOf(Items.SHIELD);
        boolean tool=stack.isIn(ItemTags.SWORDS) || stack.isIn(ItemTags.AXES)
                || stack.isIn(ItemTags.PICKAXES) || stack.isIn(ItemTags.SHOVELS)
                || stack.isIn(ItemTags.HOES) || stack.isOf(Items.MACE) || stack.isOf(Items.TRIDENT);
        if(preview==null && mc.player.isUsingItem() && mc.player.getActiveHand()==hand) {
            if(shield) motion=new Pose(.076f, c.lowShield ? .041f : -.112f, -8, 1.16f);
            else if (stack.contains(net.minecraft.component.DataComponentTypes.FOOD)
                    || stack.isOf(Items.POTION) || stack.isOf(Items.MILK_BUCKET)) {
                float bite=(float)Math.sin(mc.player.getItemUseTimeLeft()*.82);
                motion=new Pose(.221f,-.076f+.018f*bite, -29+4*bite,1.12f);
            }
        }
        float stretch=ScreenStretchModule.projectionScaleX();
        var pos=ItemView.place(c.itemView.side(right),right,tool,shield,ctx.getScaledWindowWidth(),
                ctx.getScaledWindowHeight(),stretch,motion);
        Mtx.push(ctx);
        try {
            Mtx.translate(ctx,pos.x(),pos.y());
            //? if <1.21.6 {
            ctx.getMatrices().scale(stretch,1f,1f);
            //?} else {
            /*ctx.getMatrices().scale(stretch,1f);*/
            //?}
            // Keep the GUI quad front-facing. Reflect the long axis about the grip
            // by turning a diagonal tool 90 degrees, never by flipping vertex winding.
            Mtx.rotateZ(ctx,pos.radians());
            Mtx.scale(ctx,pos.side()/16f);
            Mtx.translate(ctx,-pos.gripX(),-pos.gripY());
            ctx.drawItem(stack,0,0);
        } finally { Mtx.pop(ctx); }
    }
}
