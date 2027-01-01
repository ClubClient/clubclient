package com.club.modules.itemview;

/** One rotation around a fixed grip per attack. No position curves, zoom or camera offsets. */
public enum Strike {
    ARC("Дуга", "Arc", 420, k(.15,12), k(.53,-109), k(.84,-19)),
    THRUST("Выпад","Thrust",365, k(.30,-54), k(.56,-61), k(.78,-32)),
    RISE("Снизу вверх","Rising cut",445, k(.32,-107), k(.68,22)),
    FLICK("Щелчок","Flick",310, k(.33,-78), k(.67,7)),
    CROSS("Крест","Cross",490, k(.32,-105), k(.69,34), k(.89,-6)),
    DROP("Отсечка","Chop",450, k(.29,24), k(.60,-91), k(.69,-94)),
    ORBIT("Оборот","Orbit",520, k(.26,-46), k(.66,-288), k(1,-360)),
    REVERSE("Реверс","Reverse",540, k(.35,105), k(.72,309), k(1,360));

    public record Pose(float inward,float down,float angle,float size) {
        public static final Pose REST=new Pose(0,0,0,1);
    }
    private record Key(float t,float degrees) {}
    private static Key k(double t,double angle) {return new Key((float)t,(float)angle);}
    private static final Strike[] ALL=values();
    public final String ru,en;
    public final int millis;
    private final Key[] keys;

    Strike(String ru,String en,int millis,Key... poses) {
        this.ru=ru; this.en=en; this.millis=millis;
        boolean ends=poses[poses.length-1].t==1;
        keys=new Key[poses.length + (ends?1:2)];
        System.arraycopy(poses,0,keys,1,poses.length);
        keys[0]=k(0,0);
        if (!ends) keys[keys.length-1]=k(1,0);
    }
    public static Strike named(String name) {
        for (Strike value:ALL) if (value.name().equals(name)) return value;
        return ARC;
    }

    // Zero angular velocity at the ends. Preserve direction through interior keys.
    private float slope(int i) {
        if(i==0 || i==keys.length-1)return 0;
        Key a=keys[i-1], b=keys[i], c=keys[i+1];
        float v=(b.degrees-a.degrees)/(b.t-a.t), w=(c.degrees-b.degrees)/(c.t-b.t);
        return v*w<=0 ? 0 : 2*v*w/(v+w);
    }
    public Pose sample(float phase,float amplitude) {
        if (!(phase>0 && phase<1))return Pose.REST;
        int i=0;
        while(keys[i+1].t<phase)i++;
        Key a=keys[i], b=keys[i+1];
        float dt=b.t-a.t, u=(phase-a.t)/dt;
        float angle=a.degrees+(b.degrees-a.degrees)*u*u*(3-2*u)
                +dt*u*(1-u)*((1-u)*slope(i)-u*slope(i+1));
        // A full turn must finish at exactly ±360 even when travel is changed.
        float turn=keys[keys.length-1].degrees * phase*phase*(3-2*phase);
        return new Pose(0,0,turn+(angle-turn)*Math.clamp(amplitude,.45f,1.25f),1);
    }
}
