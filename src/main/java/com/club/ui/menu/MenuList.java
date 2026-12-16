package com.club.ui.menu;

import com.club.ui.Ui;
import com.club.ui.component.widget.FloatConsumer;

import java.util.ArrayList;
import java.util.List;
import java.util.function.IntConsumer;

import static com.club.ui.menu.ClubMenuScreen.*;

/** One clipped list. Paint, pointer hit tests and keyboard reveal use the same bounds and offset. */
final class MenuList {
    @FunctionalInterface interface Paint { void draw(Box box, boolean hover, boolean focus); }
    record Entry(String id, Box box, Paint paint, Runnable action, FloatConsumer drag, IntConsumer step) {}

    private final List<Entry> entries = new ArrayList<>();
    private Box bounds;
    private float offset, end, snap, grab = Float.NaN;
    private boolean cards;
    final MenuMotion motion = new MenuMotion();
    private float wheelTo, wheelVelocity;
    private long wheelStart;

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

    void clear() { entries.clear(); bounds = null; wheelStart = 0; wheelVelocity = 0; }
    void resetScroll() { restoreScroll(0); }
    void restoreScroll(float value) { wheelStart = 0; wheelVelocity = 0; offset = Math.max(0, value); }
    Box bounds() { return bounds; }

    void add(String id, Box box, Paint paint, Runnable action) {
        add(id, box, paint, action, null, null);
    }

    void add(String id, Box box, Paint paint, Runnable action, FloatConsumer drag, IntConsumer step) {
        if (id != null && com.club.config.ClubConfig.readOnlyReason() != null && !navigation(id)) {
            action = null;
            drag = null;
            step = null;
        }
        entries.add(new Entry(id, box, paint, action, drag, step));
        end = Math.max(end, box.bottom() + 3);
    }

    private static boolean navigation(String id) {
        return id.startsWith("name/") || id.startsWith("sample/") || id.startsWith("catalog/") || id.startsWith("tab/")
                || id.startsWith("particles/group/") || id.equals("particles/all") || id.equals("particles/clear")
                || id.equals("inline/action") || id.equals("details/sprint-indicator")
                || id.equals("setting/Position & size") || id.equals("setting/Controls")
                || (id.startsWith("animation/") && !id.startsWith("animation/preset/"));
    }

    void finishRows(float pitch, float contentEnd) {
        snap = pitch;
        end = contentEnd;
        finish();
    }

    void finish() {
        offset = Math.clamp(offset, 0, maxScroll());
        if (snap > 0 && Float.isNaN(grab) && wheelStart == 0) offset = Math.round(offset / snap) * snap;
    }
    private float maxScroll() { return bounds == null ? 0 : Math.max(0, end - bounds.bottom()); }

    void paint(float mouseX, float mouseY, String focusId) {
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
            boolean hover = entry == hot;
            boolean focus = focusId != null && focusId.equals(entry.id);
            if (entry.paint != null) entry.paint.draw(b, hover, focus);
            if (focus && !entry.id.startsWith("name/"))
                r.border(b.x() + .5f, b.y() + .5f, b.w() - 1, b.h() - 1.5f, 4, .8f, ACCENT);
        }
        r.popClip();
        Box track = scrollbar();
        if (track != null) {
            Box thumb = thumb(track);
            r.roundedRect(track.x(), track.y(), track.w(), track.h(), track.w() / 2, 0xFF553C44);
            r.roundedRect(thumb.x(), thumb.y(), thumb.w(), thumb.h(), thumb.w() / 2, 0xFFB0818E);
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
        return e == null ? null : new Entry(e.id, visibleBox(e), e.paint, e.action, e.drag, e.step);
    }

    private Entry hit(double x, double y) {
        if (bounds == null || !bounds.contains(x, y)) return null;
        for (int i = entries.size() - 1; i >= 0; i--) {
            Entry e = entries.get(i);
            if (e.id != null && (e.action != null || e.drag != null) && e.box.contains(x, y + offset))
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
        if (snap > 0 && Math.abs(amount) >= .9) wheelTo = Math.clamp(Math.round(wheelTo / snap) * snap, 0, maxScroll());
        if (wheelVelocity * (wheelTo - offset) < 0) wheelVelocity = 0;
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
        float term = wheelVelocity + 27 * delta, decay = (float) Math.exp(-27 * dt);
        offset = Math.clamp(wheelTo + (delta + term * dt) * decay, 0, maxScroll());
        wheelVelocity = (wheelVelocity - term * 27 * dt) * decay;
        if (Math.abs(offset - wheelTo) < .15f && Math.abs(wheelVelocity) < 6) {
            float goal = snap > 0 ? Math.clamp(Math.round(wheelTo / snap) * snap, 0, maxScroll()) : wheelTo;
            if (goal != wheelTo) wheelTo = goal;
            else restoreScroll(goal);
        }
    }

    private Box scrollbar() {
        if (maxScroll() <= 0) return null;
        return new Box(bounds.right() + (cards ? 7 : 5), bounds.y(), cards ? 4.5f : 3, bounds.h());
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
        wheelStart = 0;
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

    boolean releaseScrollbar() {
        if (Float.isNaN(grab)) return false;
        grab = Float.NaN;
        finish();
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
        wheelStart = 0;
        wheelVelocity = 0;
        float top = e.box.y() - bounds.y(), bottom = e.box.bottom() - bounds.bottom();
        float target = offset > top || e.box.h() > bounds.h() ? top : Math.max(offset, bottom);
        if (snap > 0) target = (float) (target < offset ? Math.floor(target / snap) : Math.ceil(target / snap)) * snap;
        offset = Math.clamp(target, 0, maxScroll());
    }

    String firstTarget() {
        for (Entry e : entries) if (e.id != null && (e.action != null || e.step != null)) return e.id;
        return null;
    }

    void targets(List<String> result) {
        for (Entry e : entries) if (e.id != null && (e.action != null || e.step != null)) result.add(e.id);
    }
}
