package com.club.ui.menu;

import com.club.ui.motion.Curves;
import com.club.ui.motion.Transition;

import java.util.HashMap;
import java.util.Map;

/** Animation state belongs to the view, so a layout pass cannot restart a hover or switch. */
final class MenuMotion {
    private final Map<String, Transition> values = new HashMap<>();
    private final long start = System.nanoTime();
    private float now;

    void begin() {
        begin((System.nanoTime() - start) / 1_000_000_000f);
    }

    void begin(float time) {
        now = time;
    }

    void reset() { values.clear(); }

    float hover(String id, boolean hot) {
        return move("hover/" + id, hot ? 1 : 0, 0, .15f);
    }

    float position(String id, float target) {
        return move(id, target, target, .21f);
    }

    private float move(String id, float target, float initial, float seconds) {
        Transition t = values.get(id);
        if (t == null) {
            t = new Transition(initial, seconds, id.startsWith("hover/") ? Curves.DECELERATE : Curves.STANDARD);
            values.put(id, t);
        }
        t.target(target, now);
        return t.value(now);
    }
}
