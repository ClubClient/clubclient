package com.club.ui.menu;

import com.club.ui.motion.Curves;

import java.util.HashMap;
import java.util.Map;

/** Animation state belongs to the view, so a layout pass cannot restart a hover or switch. */
final class MenuMotion {
    private final Map<String, Track> values = new HashMap<>();
    private final long start = System.nanoTime();
    private float now;
    private int frame;
    private boolean animated = true;

    void animate(boolean enabled) {
        if (animated != enabled) reset();
        animated = enabled;
    }

    void begin() {
        begin((System.nanoTime() - start) / 1_000_000_000f);
    }

    void begin(float time) {
        now = time;
        frame++;
    }

    void reset() { values.clear(); }

    float hover(String id, boolean hot) {
        return move("hover/" + id, hot ? 1 : 0, 0, hot && !id.startsWith("name/") ? .085f : .115f, true);
    }

    /** Rows paint before their children. Read their current highlight without changing the target. */
    float hoverValue(String id) {
        Track track = values.get("hover/" + id);
        return track == null || frame - track.lastFrame > 1 ? 0 : track.value(track.progress(now));
    }

    float position(String id, float target) {
        return move(id, target, target, id.startsWith("switch/") ? .17f : .19f, false);
    }

    private float move(String id, float target, float initial, float seconds, boolean hover) {
        if (!animated) return target;
        Track track = values.get(id);
        // A clipped row must not flash an old highlight on return. If the pointer is
        // still on it, however, finish the active transition instead of blinking off.
        if (track == null || (hover && frame - track.lastFrame > 1 && (target == 0 || track.to == 0))) {
            track = new Track(initial);
            values.put(id, track);
        }
        track.lastFrame = frame;
        return track.sample(now, target, seconds, hover);
    }

    /** A cubic with zero arrival speed. Retargeting samples the current position and velocity. */
    private static final class Track {
        private float from, to, start, duration, tangent;
        private int lastFrame;

        Track(float initial) { from = to = initial; }

        float progress(float now) {
            return duration == 0 ? 1 : Math.clamp((now - start) / duration, 0f, 1f);
        }

        float value(float t) {
            float remaining = 1 - t;
            return t == 1 ? to : from + (to - from) * Curves.STANDARD.apply(t)
                    + tangent * t * remaining * remaining;
        }

        float sample(float now, float target, float seconds, boolean hover) {
            float t = progress(now);
            float value = value(t);
            if (target == to) return value;

            float remaining = 1 - t, span = to - from;
            float velocity = t == 1 ? 0 : remaining * (6 * span * t + tangent * (1 - 3 * t)) / duration;
            float distance = target - value;
            // A short reversal retraces only the visible part of the trip.
            float fraction = span * distance < 0 && t < 1 ? Math.min(1, Math.abs(distance / span)) : 1;
            duration = Math.max(.055f, seconds * (float) Math.sqrt(fraction));
            from = value;
            to = target;
            start = now;
            // Bound the starting tangent so a rapid sequence of tab clicks cannot overshoot.
            if (hover) tangent = 2 * distance;
            else if (velocity * distance > 0) tangent = Math.copySign(
                    Math.min(Math.abs(velocity) * duration, 3 * Math.abs(distance)), distance);
            else tangent = .6f * distance;
            return value;
        }
    }
}
