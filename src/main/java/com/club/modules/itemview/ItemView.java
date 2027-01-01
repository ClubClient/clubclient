package com.club.modules.itemview;

import com.club.modules.itemview.Strike.Pose;

/** Coordinates refer to the displayed side, independent of the player's preferred arm. */
public final class ItemView {
    public boolean enabled = true;
    public Side left = new Side(), right = new Side();

    public static final class Side {
        public float scale = 1, x = 0, y = 0, tilt = 0;
        public void copy(Side other) {
            scale=other.scale; x=other.x; y=other.y; tilt=other.tilt;
        }
        public void sanitize() {
            scale=limit(scale,.45f,1.7f,1);
            x=limit(x,-.20f,.12f,0);
            y=limit(y,-.12f,.32f,0);
            tilt=limit(tilt,-65,65,0);
        }
    }
    public Side side(boolean isRight) { return isRight ? right : left; }
    public void sanitize() {
        if (right==null) right=new Side();
        if (left==null) left=new Side();
        left.sanitize(); right.sanitize();
    }
    private static float limit(float n,float min,float max,float def) {
        return Float.isFinite(n) ? Math.clamp(n,min,max) : def;
    }
    public static final class Motion {
        public boolean enabled = true;
        public String style = "ARC";
        public float amplitude=1, tempo=1;
        public void sanitize() {
            style=Strike.named(style).name();
            amplitude=limit(amplitude,.45f,1.25f,1);
            tempo=limit(tempo,.55f,1.75f,1);
        }
        public long durationNanos() {
            return Math.round(Strike.named(style).millis * 1_000_000.0 / tempo);
        }
        public Pose at(float fraction) {
            return enabled ? Strike.named(style).sample(fraction,amplitude) : Pose.REST;
        }
    }

    public record Placement(float x, float y, float side, float radians, float gripX, float gripY) {}
    public static Placement place(Side setup, boolean right, boolean tool, boolean shield,
                                  int width,int height,float stretch,Pose motion) {
        // Work in the same logical frame as the world, then apply horizontal projection once.
        float w=width/stretch, h=height;
        float side=h*(shield ? .257f : tool ? .174f : .158f)*setup.scale*motion.size();
        float rest=(float)Math.toRadians((tool ? -32f : 0f)+setup.tilt);
        float angle=rest+(float)Math.toRadians(motion.angle());
        float u=tool?3.5f:8f, v=tool?12.5f:8f;
        float x=w*(.796f+setup.x)-motion.inward()*h;
        float y=h*((shield ? .794f : tool ? .805f : .843f)-setup.y+motion.down());
        // Constrain the resting grip once. An animated blade must never tug the grip at the screen edge.
        float cs=(float)Math.cos(rest), sn=(float)Math.sin(rest);
        float extent=side*(Math.abs(cs)+Math.abs(sn))*.5f;
        float pad=side*.095f;
        float tipX=(cs+sn)*side*.69f, tipY=(sn-cs)*side*.69f;
        float tailX=-(cs+sn)*side*.17f, tailY=-(sn-cs)*side*.17f;
        float minX=tool?Math.min(-pad,Math.min(tipX,tailX)):-extent;
        float minY=tool?Math.min(-pad,Math.min(tipY,tailY)):-extent;
        float maxX=tool?Math.max(pad,Math.max(tipX,tailX)):extent;
        float maxY=tool?Math.max(pad,Math.max(tipY,tailY)):extent;
        x=inside(x,w,minX,maxX);
        y=inside(y,h,minY,maxY);
        return new Placement((right ? x : w-x)*stretch,y,side,right ? angle : (tool ? -(float)Math.PI*.5f : 0)-angle,u,v);
    }
    private static float inside(float p,float length,float min,float max) {
        float a=length*.008f-min,b=length*.992f-max;
        return a<=b ? Math.clamp(p,a,b) : (a+b)*.5f;
    }
}
