package com.club.ui.component.widget;

import com.club.ui.UiContext;
import com.club.ui.layout.Size;
import com.club.ui.component.SwitchPaint;
import com.club.ui.motion.Transition;
import com.club.ui.motion.Curves;

/** Boolean control with a visible state and a keyboard focus indicator. */
public final class Toggle extends Control {
    private boolean value;
    private BoolConsumer onChange;
    private int accent;

    private final Transition slide;

    public Toggle(boolean value) {
        this.value = value;
        slide = new Transition(value ? 1 : 0, .21f, Curves.STANDARD);
    }
    public Toggle onChange(BoolConsumer cb) { this.onChange = cb; return this; }
    public Toggle accent(int color) { this.accent = color; return this; }
    public boolean value() { return value; }

    @Override protected void activate() {
        value = !value;
        if (onChange != null) onChange.accept(value);
    }

    @Override public Size measure(float availW, float availH) { return new Size(46, 16); }

    @Override public void render(UiContext ctx) {
        var r = ctx.renderer();
        slide.target(value ? 1 : 0, ctx.time());
        float a = slide.value(ctx.time());
        SwitchPaint.draw(r, ctx.text(), x + w - 2, y + h / 2, value, a, hovered ? 1 : 0, pressed);
        if (isFocusVisible()) r.border(x, y, w, h, 4, .8f, WidgetPaint.acc(accent));
    }
}
