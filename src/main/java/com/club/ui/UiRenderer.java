package com.club.ui;

public interface UiRenderer {
    void rect(float x, float y, float w, float h, int color);
    void roundedRect(float x, float y, float w, float h, float radius, int color);
    void roundedRect(float x, float y, float w, float h, Radii radii, int color);
    void border(float x, float y, float w, float h, float radius, float thickness, int color);

    void gradient(float x, float y, float w, float h, float radius, int colorA, int colorB, Axis axis);

    /**
     * A slice of a single rounded surface. Both halves share the same outside edges.
     * The shader-free renderer only supports square corners.
     */
    default void verticalSlice(float x, float y, float w, float h, float radius,
                               float left, float right, int top, int bottom) {
        gradient(left, y, right - left, h, 0, top, bottom, Axis.VERTICAL);
    }

    /** Sample the world only for top-level surfaces. The tint remains usable without a sampler. */
    default void backdrop(float x, float y, float w, float h, float radius, float blur, float alpha) {}

    /** Diagonal gradient with a smooth falloff from the given box to a transparent outer edge. */
    default void softGradient(float x, float y, float w, float h, float radius, float feather, int a, int b) {
        // Shader-free fallback. Keep a translucent rim instead of using a high-contrast border.
        float pad = Math.round(feather * .5f);
        roundedRect(x - pad, y - pad, w + 2 * pad, h + 2 * pad, radius + pad,
                Color.scaleAlpha(Color.lerp(a, b, .5f), .38f));
        gradient(x, y, w, h, radius, Color.scaleAlpha(a, .88f), Color.scaleAlpha(b, .88f), Axis.DIAGONAL);
    }

    void shadow(float x, float y, float w, float h, float radius, float dx, float dy, float blur, int color);

    /** Clover's dark backing and soft accent. Keep the contact shadow without shaders. */
    default void cloverShadow(float x, float y, float w, float h, float scale, int tint) {
        float inset = .45f * scale;
        shadow(x + inset, y + inset, w - 2 * inset, h - 2 * inset, 5.05f * scale,
                0, inset, 3.75f * scale, Color.scaleAlpha(0x820E0813, Color.af(tint)));
    }

    void glow(float x, float y, float w, float h, float radius, float size, int color);

    void line(float x1, float y1, float x2, float y2, float thickness, int color);
    void circle(float cx, float cy, float r, int color);

    void pushClip(float x, float y, float w, float h);
    void pushRoundedClip(float x, float y, float w, float h, float radius);
    void popClip();

    void pushOpacity(float multiplier);
    void popOpacity();
    default float currentOpacity() { return 1f; }

    boolean isResolutionIndependent();
}
