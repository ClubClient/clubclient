package com.club.ui.menu;

import java.util.ArrayList;
import java.util.List;

/** Keyboard destinations are logical controls, independent of the order of mouse hit regions. */
final class MenuNavigation {
    enum Page { CATALOGUE, DETAILS, PARTICLES, POPOVER }

    private MenuNavigation() {}

    static boolean tabStop(String id) {
        // Enter opens the row and Space switches it. The arrow and single-result
        // preview are alternate ways of opening the same settings with a pointer.
        return !id.startsWith("arrow/") && !id.startsWith("toggle/") && !id.equals("catalog/inspect");
    }

    static String anchor(String id) {
        if (id.startsWith("arrow/") || id.startsWith("toggle/"))
            return "name/" + id.substring(id.indexOf('/') + 1);
        return id;
    }

    static List<String> order(Page page, String category, boolean searching,
                              List<String> overview, List<String> inspector) {
        List<String> stops = new ArrayList<>();
        switch (page) {
            case CATALOGUE -> {
                if (searching) stops.add(category);
                stops.add("search");
                if (!searching) stops.add(category);
                stops.addAll(overview);
                stops.add("exit");
            }
            case PARTICLES -> {
                stops.add("search");
                if (!searching) stops.addAll(overview);
                stops.addAll(inspector);
                if (searching) stops.addAll(overview);
                stops.add("back");
            }
            case DETAILS, POPOVER -> {
                stops.addAll(inspector);
                stops.add(page == Page.POPOVER ? "popup/close" : "back");
            }
        }
        return stops;
    }

    static String next(List<String> stops, String current, int direction) {
        if (stops.isEmpty()) return null;
        int index = current == null ? -1 : stops.indexOf(current);
        if (index >= 0) return stops.get(Math.floorMod(index + direction, stops.size()));
        if (direction < 0) return stops.getLast();
        for (String id : stops)
            if (id.startsWith("name/") || id.equals("catalog/show-all")) return id;
        return stops.getFirst();
    }

    /** A disappearing option returns focus to the control that produced it. */
    static String restore(List<String> stops, String current) {
        if (current == null || stops.contains(current)) return current;
        String fallback = switch (current) {
            case "details/clear-key" -> "details/key";
            case "particles/undo", "particles/hide" -> "particles/results";
            default -> current.startsWith("setting/") ? current.substring(0, current.lastIndexOf('/')) : "";
        };
        return stops.contains(fallback) ? fallback : next(stops, null, 1);
    }

    /** A menu shortcut on Shift is a tap only if it was not used as a modifier. */
    static final class ShiftTap {
        private int pending = -1;

        void press(int key, boolean menuShift) { pending = menuShift ? key : -1; }
        void cancel() { pending = -1; }
        boolean release(int key) {
            if (pending == -1 || key != pending) return false;
            cancel();
            return true;
        }
    }
}
