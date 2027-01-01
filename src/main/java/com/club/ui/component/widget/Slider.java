package com.club.ui.component.widget;

import com.club.ui.Ui;
import com.club.ui.UiContext;
import com.club.ui.component.Component;
import com.club.ui.component.Container;
import com.club.ui.layout.CrossAlign;
import com.club.ui.layout.Row;
import com.club.ui.layout.Size;
import com.club.ui.layout.Sizing;
import com.club.ui.text.Align;
import com.club.ui.text.TextStyle;
import com.club.ui.theme.Tokens;
import com.club.ui.theme.ClubSurfaces;
import com.club.ui.theme.Typography;

import java.util.Locale;
import static org.lwjgl.glfw.GLFW.*;

/**
 * Numeric slider — a full interactive control, not a "line with a knob".
 *
 * The track captures a drag, and arrow keys step the value when focused. The readout has a fixed width.
 */
public final class Slider extends Container {

    private static final float TRACK_INSET = 4;

    private final float min, max, step;
    private float value;
    private FloatConsumer onChange;
    private Runnable onRelease;   // commit hook: apply value live via onChange, persist to disk here
    private boolean showValue = true;
    private float lastFormatted = Float.NaN;   // cache: reformat readout only when value changes (alloc-free)

    private final Track track = new Track();
    private final Value valueView = new Value();
    private Row row;
    private boolean built;

    public Slider(float value, float min, float max, float step) {
        this.min = min; this.max = max; this.step = step;
        this.value = quantize(value, min, max, step);
    }

    public Slider onChange(FloatConsumer cb) { this.onChange = cb; return this; }
    /** Fired once when a gesture COMMITS (drag release, or each keyboard step) — persist to disk here,
     *  not in {@link #onChange}, so a 150-step drag is ONE file write, applied live throughout. */
    public Slider onRelease(Runnable cb) { this.onRelease = cb; return this; }
    public Slider showValue(boolean s) { this.showValue = s; built = false; return this; }
    /** Overrides the accent colour (fill/knob/focus ring); 0 restores the theme accent. */
    public Slider accent(int color) { this.accent = color; return this; }
    public float value() { return value; }
    /** Inverse of Track.mapTo for in-game input verification at any canvas scale. */
    public float trackX(float fraction) {
        return track.xLeft() + TRACK_INSET
                + Math.clamp(fraction, 0f, 1f) * Math.max(1f, track.width() - 2 * TRACK_INSET);
    }

    /** Refresh a bound value without committing a new user gesture. */
    public void syncValue(float current) { value = quantize(current, min, max, step); }

    private int accent;   // 0 = theme accent; set for category-tinted contexts (Stage 11.9)

    /** Clamp to [min,max] then snap to step (step==0 → continuous). Pure — unit-tested without GL. */
    static float quantize(float raw, float min, float max, float step) {
        float v = Math.max(min, Math.min(max, raw));
        if (step > 0f) v = min + Math.round((v - min) / step) * step;
        return Math.max(min, Math.min(max, v));
    }

    /** Display every distinct step of the control, including half-tenths of HUD scale. */
    static String format(float v, float step) {
        if (step >= 1f && step == Math.rint(step)) return Integer.toString(Math.round(v));
        boolean tenths = Math.abs(step * 10 - Math.round(step * 10)) < .0001f;
        return String.format(Locale.ROOT, tenths ? "%.1f" : "%.2f", v);
    }

    /** Apply a value LIVE (fires onChange, no disk write). Returns true if the value actually moved. */
    private boolean setValue(float v) {
        float q = quantize(v, min, max, step);
        if (q != value) { value = q; if (onChange != null) onChange.accept(value); return true; }
        return false;
    }
    /** Persist the current value (the drag/step gesture committed). */
    private void commit() { if (onRelease != null) onRelease.run(); }

    private void build() {
        row = new Row().gap(Tokens.spacing().md()).crossAlign(CrossAlign.CENTER);
        row.add(track, Sizing.fill());
        if (showValue) row.add(valueView);          // Fixed column: reserves a stable width (no rail jiggle)
        children.clear();
        children.add(row);
        built = true;
    }

    @Override public Size measure(float availW, float availH) {
        if (!built) build();
        return row.measure(availW, availH);
    }

    @Override public void layout(float x, float y, float w, float h) {
        if (!built) build();
        super.layout(x, y, w, h);
        row.layout(x, y, w, h);
    }

    @Override public boolean keyPressed(int key, int scan, int mods) {
        if (!enabled) return false;
        float d = step > 0f ? step : (max - min) / 100f;
        // each arrow step is its own commit — a keyboard nudge is discrete, not a 150-event flood
        if (key == GLFW_KEY_LEFT)  { if (setValue(value - d)) commit(); return true; }
        if (key == GLFW_KEY_RIGHT) { if (setValue(value + d)) commit(); return true; }
        return false;
    }

    @Override public void render(UiContext ctx) {
        if (showValue && value != lastFormatted) {     // reformat only on change — no per-frame String alloc
            valueView.set(format(value, step));
            lastFormatted = value;
        }
        super.render(ctx);                             // renders the Row (track + readout)
    }

    // -------------------------------------------------------------------------
    // Value readout: fixed-width, right-aligned column so the right edge is anchored
    // and the track's Fill width stays constant across value changes (no jiggle).
    // -------------------------------------------------------------------------
    private final class Value extends Component {
        private String text = "";
        private TextStyle style;     // cached once — alloc-free render

        void set(String t) { this.text = t; }

        @Override public Size measure(float availW, float availH) {
            Typography.Role r = Typography.CONTROL;
            // Reserve the widest the readout can ever be (min vs max), so the column never resizes.
            float w = Math.max(Ui.text().width(format(min, step), r.weight(), r.size()),
                               Ui.text().width(format(max, step), r.weight(), r.size()));
            return new Size(w, r.lineHeight());
        }

        @Override public void render(UiContext ctx) {
            if (style == null) {
                Typography.Role r = Typography.CONTROL;
                style = TextStyle.of(r.weight(), r.size(), Tokens.palette().textHi()).align(Align.RIGHT);
            }
            ctx.text().draw(text, x + w, y, style);    // RIGHT align → right edge anchored at x+w
        }
    }

    // -------------------------------------------------------------------------
    // Interactive track: recessed groove + accent fill + light-accent knob; owns the drag (pointer-capture).
    // -------------------------------------------------------------------------
    private final class Track extends Component {
        @Override public Size measure(float availW, float availH) {
            return new Size(Tokens.spacing().xxl() * 3f, Tokens.spacing().xl());   // min width, 24px lane
        }

        @Override public boolean mouseClicked(double mx, double my, int button) {
            if (button == 0) { pressed = true; mapTo(mx); return true; }
            return false;
        }
        @Override public boolean mouseDragged(double mx, double my, int button, double dx, double dy) {
            mapTo(mx); return true;
        }
        @Override public boolean mouseReleased(double mx, double my, int button) {
            pressed = false; commit(); return true;   // gesture end → ONE disk write for the whole drag
        }

        /** Map cursor x → value across the inset travel range (so the ends map to the puck's extremes). */
        private void mapTo(double mx) {
            float travelL = x + TRACK_INSET, travelW = Math.max(1f, w - 2f * TRACK_INSET);
            float frac = (float) ((mx - travelL) / travelW);
            setValue(min + frac * (max - min));
        }

        @Override public void render(UiContext ctx) {
            var r = ctx.renderer();
            int ink = WidgetPaint.acc(accent);
            float cy = y + h / 2f;
            float fraction = max > min ? (value - min) / (max - min) : 0;
            ClubSurfaces.menuSlider(r, x + TRACK_INSET, cy, Math.max(1, w - 2 * TRACK_INSET), fraction, 2.2f, 6, ink, enabled);
            if (Slider.this.isFocusVisible()) r.border(x, y, w, h, 5, .75f, ink);
        }
    }
}
