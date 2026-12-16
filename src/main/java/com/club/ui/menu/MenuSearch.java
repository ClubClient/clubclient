package com.club.ui.menu;

import com.club.ui.Words;

import com.club.ui.Ui;
import com.club.ui.Color;
import com.club.ui.component.widget.TextEditState;
import net.minecraft.client.Keyboard;

import static com.club.ui.menu.ClubMenuScreen.*;
import static com.club.ui.text.Weight.REGULAR;
import static org.lwjgl.glfw.GLFW.*;

/** Search text editing, shared by the module overview and the particle list. */
final class MenuSearch {
    private static final int LIMIT = 80;
    private static final float SIZE = 9.7f;
    private static final float INSET = 23;
    private final TextEditState edit = new TextEditState();
    private float offset;
    private long lastClick;
    private int lastIndex = -1;

    String value() { return edit.text(); }
    void clear() { edit.clear(); offset = 0; }
    static Box clearBox(Box b) { return new Box(b.right() - 23, b.y() + 2, 20, b.h() - 4); }

    void paint(Box b, String hint, boolean focused, boolean hover, MenuMotion motion) {
        var r = Ui.renderer();
        float amount = motion.hover("search", hover || focused);
        int edge = Color.lerp(0x885E4855, focused ? ACCENT : 0xFF917381, amount);
        r.roundedRect(b.x(), b.y(), b.w(), b.h(), 6, 0x731B141B);
        r.border(b.x(), b.y(), b.w(), b.h(), 6, .65f, edge);
        float cx = b.x() + 11, cy = b.cy() - .8f;
        int ink = Color.lerp(MUTED, TEXT, amount);
        r.border(cx - 3.6f, cy - 3.6f, 7.2f, 7.2f, 3.6f, .85f, ink);
        r.line(cx + 2.4f, cy + 2.4f, cx + 5, cy + 5, .9f, ink);
        float max = b.w() - INSET - 25;
        Box action = clearBox(b);
        if (value().isEmpty() && !focused) {
            r.roundedRect(action.cx() - 6, action.cy() - 6, 12, 12, 3, 0x18FFD5E3);
            center("/", action.cx(), action.cy(), REGULAR, 8.8f, MUTED);
        } else if (!value().isEmpty()) {
            center("×", action.cx(), action.cy(), REGULAR, 11, TEXT);
        }
        if (value().isEmpty() && !focused) {
            text(fit(hint, REGULAR, SIZE, max), b.x() + INSET, b.cy(), REGULAR, SIZE, ink);
            return;
        }
        float current = advance(edit.caret());
        offset = Math.clamp(offset, Math.max(0, current - max + 1), current);
        float left = b.x() + INSET - offset;
        r.pushClip(b.x() + INSET, b.y() + 1, max + 2, b.h() - 2);
        if (focused && edit.hasSelection()) {
            float start = advance(edit.selectionStart()), end = advance(edit.selectionEnd());
            r.roundedRect(left + start, b.cy() - 6, end - start, 12, 2, 0xFF6D4554);
        }
        ClubMenuScreen.drawLiteral(value(), left, b.cy(), REGULAR, SIZE, TEXT, com.club.ui.text.Align.LEFT);
        if (focused && System.currentTimeMillis() % 1000 < 575)
            r.rect(left + current, b.cy() - 6, .85f, 12, ACCENT);
        r.popClip();
    }

    void click(Box b, double x, boolean shift) {
        int index = indexAt(x - b.x() - INSET + offset);
        long now = System.currentTimeMillis();
        if (!shift && index == lastIndex && now - lastClick < 350) edit.selectWordAt(index);
        else edit.moveCaret(index, shift);
        lastClick = now;
        lastIndex = index;
    }

    void drag(Box b, double x) {
        edit.moveCaret(indexAt(x - b.x() - INSET + offset), true);
    }

    private int indexAt(double x) {
        for (int i = 1; i <= value().length(); i++) {
            if (x < (advance(i - 1) + advance(i)) / 2) return i - 1;
        }
        return value().length();
    }

    private float advance(int i) { return Ui.text().width(value().substring(0, i), REGULAR, SIZE); }

    boolean typed(String characters) {
        String s = characters.replaceAll("\\p{C}", "");
        int available = LIMIT - value().length() + edit.selectedText().length();
        if (s.isEmpty() || available <= 0) return false;
        if (s.length() > available) {
            if (Character.isHighSurrogate(s.charAt(available - 1))) available--;
            if (available == 0) return false;
            s = s.substring(0, available);
        }
        return edit.insert(s);
    }

    boolean key(int key, int mods, Keyboard keyboard) {
        boolean ctrl = (mods & (GLFW_MOD_CONTROL | GLFW_MOD_SUPER)) != 0;
        boolean shift = (mods & GLFW_MOD_SHIFT) != 0;
        return switch (key) {
            case GLFW_KEY_LEFT -> { edit.left(shift); yield true; }
            case GLFW_KEY_RIGHT -> { edit.right(shift); yield true; }
            case GLFW_KEY_HOME -> { edit.home(shift); yield true; }
            case GLFW_KEY_END -> { edit.end(shift); yield true; }
            case GLFW_KEY_BACKSPACE -> { edit.backspace(ctrl); yield true; }
            case GLFW_KEY_DELETE -> { edit.delete(ctrl); yield true; }
            case GLFW_KEY_A -> { if (ctrl) edit.selectAll(); yield ctrl; }
            case GLFW_KEY_C -> { if (ctrl && edit.hasSelection()) keyboard.setClipboard(edit.selectedText()); yield ctrl; }
            case GLFW_KEY_X -> {
                if (ctrl && edit.hasSelection()) {
                    keyboard.setClipboard(edit.selectedText());
                    edit.deleteSelection();
                }
                yield ctrl;
            }
            case GLFW_KEY_V -> { if (ctrl) typed(keyboard.getClipboard()); yield ctrl; }
            default -> false;
        };
    }
}
