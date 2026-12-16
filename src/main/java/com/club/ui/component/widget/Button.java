package com.club.ui.component.widget;

import com.club.ui.Color;
import com.club.ui.UiContext;
import com.club.ui.layout.Size;
import com.club.ui.text.Align;
import com.club.ui.theme.Tokens;
import com.club.ui.theme.Typography;
import com.club.ui.motion.Transition;
import com.club.ui.motion.Curves;

/** Action button with shared pointer and keyboard handling from Control. */
public final class Button extends Control {
    public enum Variant { PRIMARY, GHOST, TEXT, VALUE }

    private final Label label;
    private final Transition hot = new Transition(0, .125f, Curves.DECELERATE);
    private Variant variant = Variant.PRIMARY;
    private Runnable onClick;
    private boolean compact;   // pin to the 24px control lane (popover value fields, Stage 34)
    private boolean hug;       // drop the 96px width floor — for a control that SHOWS rather than ACTS
    private boolean armed;
    private float minWidth;
    private int accent;

    public Button(String text) { this.label = new Label(text).align(Align.CENTER); }

    public Button variant(Variant v) {
        this.variant = v;
        // A VALUE chip is a quiet value, not a control: smaller type than a button's label so "Not set" / "Left
        // Alt" stop shouting (owner, pack 5 #4: "почему текст в боксах так сильно выделяется и такой большой").
        if (!compact && v == Variant.VALUE) this.label.role(Tokens.type().label());
        return this;
    }
    public Button onClick(Runnable r) { this.onClick = r; return this; }
    /** Overrides the accent colour (PRIMARY fill / GHOST hover tint / focus ring); 0 = theme accent. */
    public Button accent(int color) { this.accent = color; return this; }
    /** Pin the height to the 24px control lane (spacing.xl — the Slider's lane): an inline value field
     *  in a settings row must not stretch the row taller than the slider rows around it (Stage 34). */
    public Button compact() {
        compact = true;
        label.role(Typography.CONTROL).ellipsize(true);
        return this;
    }
    /** Width hugs the label (md padding), skipping the 96px alignment floor — see {@link #measure}. */
    public Button hug() { this.hug = true; return this; }
    /** Left-align the label instead of centring it. A TEXT button pinned to a width floor (so an
     *  arm/confirm swap cannot shift it) reads as INDENTED when its shorter label is centred in the wider
     *  box — "Reset to default" floated away from the left edge (owner, v0.1.3: "почему ресет так съехано
     *  выглядит"). Flush-left, both labels start on the same pixel: no shift, no float. */
    public Button labelLeft() { this.label.align(com.club.ui.text.Align.LEFT); return this; }
    /** Centre the label — the counterpart to {@link #labelLeft()}, for the moment a TEXT button GROWS A
     *  GROUND. Flush-left is right while there is nothing behind the text, but {@link #armed(boolean)} paints
     *  a rounded chip + border around the same box, and a chip whose text hugs one edge while all its padding
     *  piles up on the other looks crooked, not confirmatory. Centre while a ground is painted, flush-left
     *  while there is none. (The panel's reset no longer arms a ground at all — it stays flush-left in both
     *  states — so this is currently API for the next control that does.) */
    public Button labelCenter() { this.label.align(com.club.ui.text.Align.CENTER); return this; }
    /** Armed / listening state (confirm-reset, keybind capture): a SOFT accent chip — subtle tinted
     *  fill + accent border + accent text — instead of a solid PRIMARY fill, which read as a garish
     *  pastel block against the flat dark UI (owner, Stage 50). Distinct and urgent, still premium. */
    public Button armed(boolean v) { this.armed = v; return this; }
    /** Swap the label text in place (armed/confirm states) — bounds are kept, callers pass a narrower
     *  or equal label so no re-layout is needed. */
    public Button label(String text) { this.label.text(text); return this; }
    /** Width floor in px: a state-swapped label (e.g. armed "Sure? Reset") keeps the idle box, so the
     *  click target never shrinks under the cursor between the two clicks of a confirmation. */
    public Button minWidth(float px) { this.minWidth = px; return this; }

    /** Package-private for same-package tests (NOT public §3 API). */
    Variant variantValue() { return variant; }

    @Override protected void activate() { if (onClick != null) onClick.run(); }

    @Override public Size measure(float availW, float availH) {     // text-width: not headless-tested
        Size t = label.measure(availW, availH);
        // Generous horizontal padding (lg/side) + a min-width floor (xxl*3 = 96) so a row of buttons
        // aligns to a common width instead of hugging each label — the key "designed" signal.
        //
        // HUG opts out of BOTH, and it exists because that floor is the wrong instinct for a control that
        // shows a VALUE rather than offering an ACTION (owner, v0.1.3: "зачем клавише столько места и такое
        // большое отдельное окно?"). A key binding is read constantly and rebound roughly once in a lifetime;
        // padding it out to 96px made it the heaviest object in a 236px sheet, heavier than the sliders the
        // player actually drags. A value hugs its content and sits in the same column as the numbers beside it.
        float w = hug
                ? Math.max(t.w() + Tokens.spacing().sm() * 2f, minWidth)   // sm, not md: a key chip is a tag, not a button (owner, v0.1.3 #8)
                : Math.max(Math.max(t.w() + Tokens.spacing().lg() * 2f, Tokens.spacing().xxl() * 3f), minWidth);
        // A VALUE chip hugs its text vertically too — the 24px control lane made "Left Alt" a chunky pill for a
        // one-word value ("для чего им столько места", owner #8). It drops to line-height + sm; PRIMARY/GHOST
        // fields keep the lane so they still align with the sliders beside them.
        float h = compact
                ? (variant == Variant.VALUE ? t.h() + Tokens.spacing().sm() : Tokens.spacing().xl())
                : t.h() + Tokens.spacing().sm() * 2f;
        return new Size(w, h);
    }

    @Override public void layout(float x, float y, float w, float h) {
        super.layout(x, y, w, h);
        float lh = label.role().lineHeight();          // token lineHeight — no text-measure, no alloc
        label.layout(x, y + (h - lh) / 2f, w, lh);     // vertical-center; Label.align handles horizontal
    }

    @Override public void render(UiContext ctx) {
        var r = ctx.renderer();
        var palette = Tokens.palette();
        int ink = WidgetPaint.acc(accent);
        boolean highlight = enabled && (hovered || isFocusVisible());
        hot.target(highlight ? 1 : 0, ctx.time());
        float a = hot.value(ctx.time());
        if (variant == Variant.PRIMARY && !armed) {
            r.roundedRect(x, y, w, h, 5, Color.lerp(ink, WidgetPaint.accHi(accent), a));
        } else {
            if ((a > 0 && variant != Variant.TEXT) || armed)
                r.roundedRect(x, y, w, h, 5, armed ? Tokens.accent().accentQuiet() : Color.scaleAlpha(Tokens.interaction().hoverWash(), a));
            if (armed || variant == Variant.GHOST && !isFocusVisible())
                r.border(x, y, w, h, 5, .65f, armed ? ink : Color.lerp(Tokens.border().strong(), ink, a));
        }
        if (pressed && variant != Variant.TEXT) r.roundedRect(x, y, w, h, 5, Tokens.interaction().pressOverlay());
        int textColor = armed ? ink : switch (variant) {
            case PRIMARY -> Tokens.accent().onAccent();
            case VALUE, TEXT -> Color.lerp(palette.textMuted(), ink, a);
            case GHOST -> Color.lerp(palette.textHi(), ink, a);
        };
        label.color(enabled ? textColor : Color.scaleAlpha(textColor, .6f));
        label.render(ctx);
        if (isFocusVisible()) r.border(x - 1, y - 1, w + 2, h + 2, 6, .75f, ink);
    }
}
