package com.club.ui.menu;

import com.club.ui.Color;
import com.club.ui.Ui;
import com.club.ui.component.widget.FloatConsumer;

import java.util.ArrayList;
import java.util.List;
import java.util.function.IntConsumer;

import static com.club.ui.menu.ClubMenuScreen.*;

/** One clipped list. Paint, pointer hit tests and keyboard reveal use the same bounds and offset. */
final class MenuList {
    @FunctionalInterface interface Paint { void draw(Box box, boolean hover, boolean focus); }
    record Entry(String id, Box box, Box target, Paint paint, Runnable action, FloatConsumer drag, IntConsumer step) {}

    private final List<Entry> entries = new ArrayList<>();
    private Box bounds;
    private float offset, end, snap, grab = Float.NaN;
    private boolean cards;
    final MenuMotion motion = new MenuMotion();
    private float wheelTo, wheelVelocity;
    private long wheelStart;
    private static final float WHEEL_RATE = 32f;

    void begin(Box bounds) {
        begin(bounds, false);
    }

    void begin(Box bounds, boolean cards) {
        entries.clear();
        this.bounds = bounds;
        snap = 0;
        this.cards = cards;
        end = bounds.y();
    }

    void clear() { entries.clear(); bounds = null; grab = Float.NaN; wheelStart = 0; wheelVelocity = 0; }
    void resetScroll() { restoreScroll(0); }
    void restoreScroll(float value) { wheelStart = 0; wheelVelocity = 0; offset = Math.max(0, value); }
    Box bounds() { return bounds; }

    void add(String id, Box box, Paint paint, Runnable action) {
        add(id, box, paint, action, null, null);
    }

    void add(String id, Box box, Paint paint, Runnable action, FloatConsumer drag, IntConsumer step) {
        add(id, box, box, paint, action, drag, step);
    }

    void add(String id, Box box, Box target, Paint paint, Runnable action, FloatConsumer drag, IntConsumer step) {
        if (id != null && com.club.config.ClubConfig.readOnlyReason() != null && !navigation(id)) {
            action = null;
            drag = null;
            step = null;
        }
        entries.add(new Entry(id, box, target, paint, action, drag, step));
        end = Math.max(end, box.bottom() + 3);
    }

    private static boolean navigation(String id) {
        return id.startsWith("arrow/") || id.startsWith("name/") || (id.startsWith("sample/") && !id.startsWith("sample/outline/"))
                || id.startsWith("catalog/")
                || id.startsWith("particles/group/") || id.equals("particles/all") || id.equals("particles/clear")
                || id.equals("inline/action") || id.equals("details/sprint-indicator")
                || id.equals("setting/Position & size") || id.equals("setting/Controls");
    }

    void finishRows(float pitch, float contentEnd) {
        snap = pitch;
        end = contentEnd;
        finish();
    }

    void finish() {
        offset = Math.clamp(offset, 0, maxScroll());
        if (Float.isNaN(grab) && wheelStart == 0) offset = settled(offset);
    }

    private float settled(float value) {
        return snap > 0 ? Math.clamp(Math.round(value / snap) * snap, 0, maxScroll()) : value;
    }

    private float maxScroll() { return bounds == null ? 0 : Math.max(0, end - bounds.bottom()); }

    void paint(float mouseX, float mouseY, String focusId) {
        paint(mouseX, mouseY, focusId, null, 1);
    }

    void paint(float mouseX, float mouseY, String focusId, Box cover, float reveal) {
        if (bounds == null) return;
        motion.begin();
        advanceWheel();
        Entry hot = hit(mouseX, mouseY);
        var r = Ui.renderer();
        float side = cards ? 4 : 0;
        r.pushClip(bounds.x() - side, bounds.y(), bounds.w() + 2 * side, bounds.h());
        for (Entry entry : entries) {
            Box b = visibleBox(entry);
            if (b == null) continue;
            // Fade each covered row as a whole before the foreground text becomes legible.
            if (cover != null && MenuGeometry.overlaps(b, cover)) {
                if (reveal < .65f && entry.paint != null) {
                    r.pushOpacity(1 - reveal / .65f);
                    try {
                        entry.paint.draw(b, false, false);
                    } finally {
                        r.popOpacity();
                    }
                }
                continue;
            }
            boolean hover = entry == hot;
            boolean focus = focusId != null && focusId.equals(entry.id);
            if (entry.paint != null) entry.paint.draw(b, hover, focus);
            if (focus && !entry.id.startsWith("name/"))
                r.border(b.x() + .5f, b.y() + .5f, b.w() - 1, b.h() - 1.5f, 4, .8f, ClubMenuScreen.menuAccent());
        }
        r.popClip();
        Box track = scrollbar();
        if (track != null) {
            Box thumb = thumb(track);
            boolean hotTrack = !Float.isNaN(grab) || track.contains(mouseX, mouseY);
            float trackHeat = motion.hover("scrollbar", hotTrack);
            float half = .68f + trackHeat * .48f;
            r.roundedRect(track.cx() - half, track.y(), half * 2, track.h(), half, 0x0FF4F4FF);
            int ink = Color.lerp(0x67CDD2E4, ClubMenuScreen.menuAccent(), trackHeat);
            r.roundedRect(thumb.cx() - half, thumb.y(), half * 2, thumb.h(), half, ink);
        }
    }

    Entry entry(String id) {
        if (id == null) return null;
        for (Entry e : entries) if (id.equals(e.id)) return e;
        return null;
    }

    Box visibleBox(String id) {
        Entry entry = entry(id);
        Box b = entry == null ? null : visibleBox(entry);
        if (b == null) return null;
        float top = Math.max(bounds.y(), b.y()), bottom = Math.min(bounds.bottom(), b.bottom());
        return new Box(b.x(), top, b.w(), bottom - top);
    }

    Box paintedBox(String id) {
        Entry entry = entry(id);
        return entry == null ? null : visibleBox(entry);
    }

    boolean canActivate(String id) {
        Entry entry = entry(id);
        return entry != null && (entry.action != null || entry.drag != null);
    }

    private Box visibleBox(Entry entry) {
        Box b = entry.box.shifted(-offset);
        return b.bottom() <= bounds.y() || b.y() >= bounds.bottom() ? null : b;
    }

    Entry at(double x, double y) {
        var e = hit(x, y);
        if (e == null) return null;
        // A click claims the displayed frame. Do not let a pending wheel animation
        // move the slider or switch out from under the pointer during a drag.
        restoreScroll(offset);
        return new Entry(e.id, visibleBox(e), e.target.shifted(-offset), e.paint, e.action, e.drag, e.step);
    }

    private Entry hit(double x, double y) {
        if (bounds == null || !bounds.contains(x, y)) return null;
        for (int i = entries.size() - 1; i >= 0; i--) {
            Entry e = entries.get(i);
            if (e.id != null && (e.action != null || e.drag != null) && e.target.contains(x, y + offset))
                return e;
        }
        return null;
    }

    boolean scroll(double x, double y, double amount) {
        if (bounds == null || maxScroll() <= 0 || amount == 0) return false;
        if (!bounds.contains(x, y) && !scrollbar().contains(x, y)) return false;
        advanceWheel();
        float delta = snap > 0 ? (float) amount * 1.65f * snap : (float) amount * ROW * 1.8f;
        float start = wheelStart == 0 ? offset : wheelTo;
        wheelTo = Math.clamp(start - delta, 0, maxScroll());
        if (Math.abs(amount) >= .9) wheelTo = settled(wheelTo);
        wheelStart = System.nanoTime();
        if (!Float.isNaN(grab)) restoreScroll(wheelTo);
        return true;
    }

    /** Critically damped motion retains velocity through consecutive wheel events. */
    private void advanceWheel() {
        if (wheelStart == 0) return;
        long now = System.nanoTime();
        float dt = (now - wheelStart) / 1_000_000_000f;
        wheelStart = now;
        wheelTo = Math.min(maxScroll(), wheelTo);
        float delta = offset - wheelTo;
        // A shorter or reversed scroll may inherit more speed than the remaining distance allows.
        float limit = -WHEEL_RATE * delta;
        wheelVelocity = Math.clamp(wheelVelocity, Math.min(0, limit), Math.max(0, limit));
        float term = wheelVelocity + WHEEL_RATE * delta, decay = (float) Math.exp(-WHEEL_RATE * dt);
        offset = Math.clamp(wheelTo + (delta + term * dt) * decay, 0, maxScroll());
        wheelVelocity = (wheelVelocity - term * WHEEL_RATE * dt) * decay;
        if (Math.abs(offset - wheelTo) < .15f && Math.abs(wheelVelocity) < 6) {
            float goal = settled(wheelTo);
            if (goal != wheelTo) wheelTo = goal;
            else restoreScroll(goal);
        }
    }

    private Box scrollbar() {
        if (maxScroll() <= 0) return null;
        return new Box(bounds.right() + 4, bounds.y(), cards ? 4 : 3, bounds.h());
    }

    private Box thumb(Box track) {
        float max = maxScroll();
        float height = Math.clamp(track.h() * track.h() / (track.h() + max), Math.min(18, track.h()), track.h());
        return new Box(track.x(), track.y() + (track.h() - height) * offset / max, track.w(), height);
    }

    boolean pressScrollbar(double x, double y) {
        var track = scrollbar();
        if (track == null || x < track.x() - 3 || x >= track.right() + 3 || y < track.y() || y >= track.bottom())
            return false;
        var thumb = thumb(track);
        restoreScroll(offset);
        grab = y >= thumb.y() && y < thumb.bottom() ? (float) y - thumb.y() : thumb.h() / 2;
        dragScrollbar(y);
        return true;
    }

    boolean dragScrollbar(double y) {
        if (Float.isNaN(grab)) return false;
        Box track = scrollbar();
        if (track != null) {
            float travel = track.h() - thumb(track).h();
            if (travel > 0) offset = Math.clamp(((float) y - track.y() - grab) / travel, 0, 1) * maxScroll();
        }
        return true;
    }

    boolean dragging() { return !Float.isNaN(grab); }

    boolean releaseScrollbar() {
        if (Float.isNaN(grab)) return false;
        grab = Float.NaN;
        // Keep the release frame exactly where the pointer left the thumb.
        wheelTo = settled(offset);
        if (wheelTo != offset) wheelStart = System.nanoTime();
        return true;
    }

    float scrollOffset() { return offset; }

    Box scrollThumb() {
        Box track = scrollbar();
        return track == null ? null : thumb(track);
    }

    void reveal(String id) {
        Entry e = entry(id);
        if (e == null) return;
        // The caption and current value of a slider sit just above its hit area.
        float caption = e.drag != null && id.startsWith("setting/") && bounds.h() >= e.box.h() + 17 ? 17 : 0;
        restoreScroll(revealOffset(offset, e.box.y() - bounds.y() - caption, e.box.h() + caption,
                bounds.h(), maxScroll(), snap));
    }

    static float revealOffset(float offset, float top, float height, float viewport, float max, float pitch) {
        // Snap the starting point first. Rounding up a fractional wheel offset after
        // the visibility check can push the focused first row right out of view.
        float target = pitch > 0 ? Math.round(offset / pitch) * pitch : offset;
        float lowest = top + height - viewport;
        if (target > top || height > viewport)
            target = pitch > 0 ? (float) Math.floor(top / pitch) * pitch : top;
        else if (target < lowest)
            target = pitch > 0 ? (float) Math.ceil(lowest / pitch) * pitch : lowest;
        return Math.clamp(target, 0, max);
    }

    private static boolean tabStop(Entry e) {
        return e.id != null && (e.action != null || e.step != null) && MenuNavigation.tabStop(e.id);
    }

    String firstTarget() {
        for (Entry e : entries) if (tabStop(e)) return e.id;
        return null;
    }

    String visibleTarget(int direction) {
        String partial = null;
        for (int i = 0; i < entries.size(); i++) {
            Entry e = entries.get(direction > 0 ? i : entries.size() - 1 - i);
            if (!tabStop(e)) continue;
            Box b = visibleBox(e);
            if (b == null) continue;
            if (b.y() >= bounds.y() && b.bottom() <= bounds.bottom()) return e.id;
            if (partial == null) partial = e.id;
        }
        return partial;
    }

    List<String> targets() {
        List<String> result = new ArrayList<>();
        for (Entry e : entries) if (tabStop(e)) result.add(e.id);
        return result;
    }
}
