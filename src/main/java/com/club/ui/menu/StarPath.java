package com.club.ui.menu;

/** Distances in the 780 by 80 viewBox of constellation.svg. */
final class StarPath {
    private static final float[] X = {255,291,326,335,404,436,452,481};
    private static final float[] Y = {51,29,36,59,22,27,16,51};
    static final int LAST = X.length - 1;
    private static final float[] DISTANCE = new float[X.length];
    static {
        for (int i=1;i<=LAST;i++)
            DISTANCE[i]=DISTANCE[i-1]+(float)Math.hypot(X[i]-X[i-1],Y[i]-Y[i-1]);
    }

    private StarPath() {}
    static float stop(int i) { return DISTANCE[i]; }
    static int section(float p) {
        int i=1;
        while(i<LAST && p>DISTANCE[i]) i++;
        return i;
    }
    private static float fraction(int i,float p) {
        return Math.clamp((p-stop(i-1))/(stop(i)-stop(i-1)),0f,1f);
    }
    static float x(int i,float p) { return X[i-1]+fraction(i,p)*(X[i]-X[i-1]); }
    static float y(int i,float p) { return Y[i-1]+fraction(i,p)*(Y[i]-Y[i-1]); }
    static float position(float seconds) {
        float p=stop(LAST)*Math.clamp((seconds-.15f)/4.55f,0f,1f);
        int i=section(p);
        double turn=2*Math.PI;
        float u=fraction(i,p);
        return (float)(p-.58*Math.sin(turn*u)/turn*(stop(i)-stop(i-1)));
    }
    static float smooth(float u) {
        float t=Math.clamp(u,0f,1f);
        return t*t*(3-2*t);
    }
    static float fade(float t) { return smooth(t/.32f)*smooth((5.15f-t)/.55f); }
    static float tail(float t) { return 42*smooth((5.1f-t)/.72f); }
}
