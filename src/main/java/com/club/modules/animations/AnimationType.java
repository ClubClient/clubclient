package com.club.modules.animations;

/** Saved ids remain stable. Keys contain translation and local rotation about the item's grip. */
public enum AnimationType {
    VANILLA("Vanilla"),
    CLASSIC("Arc",
            new float[]{0.038f, 0.052f, 0.025f, 11f, -7f, 7f},
            new float[]{-0.142f, 0.022f, -0.145f, -23f, 18f, -19f},
            new float[]{-0.224f, -0.048f, -0.115f, -37f, 25f, -24f},
            new float[]{-0.087f, -0.026f, -0.036f, -13f, 7f, -8f}),
    THRUST("Pulse",
            new float[]{0.012f, -0.018f, 0.045f, 5f, 0f, 4f},
            new float[]{-0.062f, 0.037f, -0.218f, -9f, 7f, -6f},
            new float[]{-0.088f, 0.056f, -0.292f, -16f, 10f, -10f},
            new float[]{-0.035f, 0.018f, -0.073f, -4f, 4f, -3f}),
    OVERHEAD("Rise",
            new float[]{0.017f, 0.097f, 0.012f, 21f, -4f, 6f},
            new float[]{-0.061f, 0.113f, -0.084f, 4f, 8f, -2f},
            new float[]{-0.103f, -0.057f, -0.154f, -51f, 12f, -10f},
            new float[]{-0.057f, -0.055f, -0.052f, -21f, 6f, -6f}),
    SHORT_SLASH("Sweep",
            new float[]{0.049f, 0.011f, 0.012f, 2f, -12f, 8f},
            new float[]{-0.169f, 0.022f, -0.07f, -12f, 24f, -14f},
            new float[]{-0.246f, 0.013f, -0.092f, -17f, 38f, -24f},
            new float[]{-0.086f, 0.026f, -0.034f, -7f, 9f, -12f}),
    SPIN("Orbit",
            new float[]{0.046f, 0.058f, 0f, 9f, -11f, 18f},
            new float[]{-0.07f, 0.116f, -0.11f, -9f, 9f, 36f},
            new float[]{-0.182f, 0.016f, -0.163f, -30f, 26f, -8f},
            new float[]{-0.112f, -0.044f, -0.046f, -12f, 17f, -24f}),
    FLICK("Flick", new float[]{0, 0.16f, 0.29f, 0.48f, 0.68f, 1}, new float[][]{
            new float[]{0.02f, -0.04f, 0.02f, -6, 9, -14},
            new float[]{-0.13f, 0.052f, -0.08f, -22, -9, 34},
            new float[]{-0.095f, 0.12f, -0.14f, -8, 2, 43},
            new float[]{-0.02f, 0.024f, -0.027f, 6, 6, -6}}),
    HELIX("Helix", new float[]{0, 0.19f, 0.41f, 0.61f, 0.8f, 1}, new float[][]{
            new float[]{0.026f, 0.082f, -0.032f, 8, -14, 32},
            new float[]{-0.105f, 0.075f, -0.15f, -7, 8, 98},
            new float[]{-0.206f, -0.035f, -0.173f, -22, 27, 64},
            new float[]{-0.107f, -0.048f, -0.06f, -11, 11, 12}}),
    ECHO("Echo", new float[]{0, 0.12f, 0.27f, 0.43f, 0.605f, 0.765f, 1}, new float[][]{
            new float[]{0.04f, 0.014f, 0.025f, 7, 0, 8},
            new float[]{-0.18f, 0.047f, -0.134f, -23, 18, -22},
            new float[]{-0.04f, 0.004f, -0.027f, -4, 4, 11},
            new float[]{-0.19f, -0.04f, -0.214f, -32, 23, -12},
            new float[]{-0.075f, -0.03f, -0.08f, -12, 9, -2}}),
    GLIDE("Glide", new float[]{0, 0.22f, 0.46f, 0.61f, 0.83f, 1}, new float[][]{
            new float[]{-0.092f, -0.041f, 0.03f, 3, 17, -32},
            new float[]{-0.24f, 0.014f, -0.04f, -4, 34, -55},
            new float[]{-0.104f, 0.097f, -0.12f, -24, 0, -16},
            new float[]{0.036f, 0.033f, -0.006f, -10, -10, 8}}),
    BLOOM("Bloom", new float[]{0, 0.16f, 0.33f, 0.52f, 0.71f, 0.86f, 1}, new float[][]{
            new float[]{0.045f, 0.04f, 0.018f, 10, -10, -6},
            new float[]{-0.08f, 0.129f, -0.078f, 24, 16, -32},
            new float[]{-0.215f, 0.065f, -0.145f, -9, 37, 5},
            new float[]{-0.091f, -0.064f, -0.096f, -27, 8, 39},
            new float[]{0.016f, -0.025f, -0.03f, -8, -6, 17}}),
    VAULT("Vault", new float[]{0, 0.19f, 0.39f, 0.56f, 0.77f, 1}, new float[][]{
            new float[]{-0.04f, -0.107f, -0.013f, -18, 3, -9},
            new float[]{-0.162f, -0.021f, -0.177f, 15, 16, 2},
            new float[]{-0.145f, 0.136f, -0.139f, 48, 9, 24},
            new float[]{-0.036f, 0.074f, -0.028f, 9, -5, 9}});

    private final String label;
    private final float[][] keys;
    private final float[] times;
    AnimationType(String label, float[]... keys) {
        this(label, new float[]{0, .155f, .34f, .485f, .715f, 1}, keys);
    }
    AnimationType(String label, float[] times, float[][] keys) {
        if (keys.length > 0 && times.length != keys.length + 2) throw new IllegalArgumentException(label);
        this.label = label;
        this.keys = keys;
        this.times = times;
    }
    public String label() { return label; }

    private float key(int i, int channel) {
        return i <= 0 || i > keys.length ? 0f : keys[i - 1][channel];
    }
    // Time-normalized Hermite tangents. Stop at extrema to keep the curve within the keyed limits.
    private float tangent(int i, int c) {
        if (i <= 0 || i >= times.length - 1) return 0f;
        float a = (key(i,c) - key(i-1,c)) / (times[i] - times[i-1]);
        float b = (key(i+1,c) - key(i,c)) / (times[i+1] - times[i]);
        return a*b <= 0 ? 0 : 2*a*b / (a+b);
    }
    private float at(int i, int c, float u, float dt) {
        float v = 1-u, blend = u*u*(3-2*u);
        return (1-blend)*key(i,c) + blend*key(i+1,c)
                + dt*u*v*(v*tangent(i,c)-u*tangent(i+1,c));
    }
    public Pose sample(Pose p, float t, float amp, int arm) {
        if (this == VANILLA || !(t > 0 && t < 1)) return p.set(0,0,0,0,0,0);
        int i = 0;
        while (times[i+1] < t) i++;
        float dt = times[i+1] - times[i], u = (t-times[i])/dt;
        float signed = amp * arm;
        return p.set(at(i,0,u,dt)*signed, at(i,1,u,dt)*amp, at(i,2,u,dt)*amp,
                at(i,3,u,dt)*amp, at(i,4,u,dt)*signed, at(i,5,u,dt)*signed);
    }
    public static AnimationType fromName(String name) {
        try { return valueOf(name); } catch (IllegalArgumentException | NullPointerException e) { return CLASSIC; }
    }
}
