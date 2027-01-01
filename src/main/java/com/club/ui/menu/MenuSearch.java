package com.club.ui.menu;

import com.club.ui.Ui;
import com.club.ui.Color;
import com.club.ui.component.widget.TextEditState;
import net.minecraft.client.Keyboard;

import static com.club.ui.menu.ClubMenuScreen.*;
import static com.club.ui.menu.MenuType.BODY;
import static org.lwjgl.glfw.GLFW.*;

/** Search text editing, shared by the module overview and the particle list. */
final class MenuSearch {
    private static final int LIMIT = 80;
    private static final float SIZE = 10;
    private static final float INSET = 21;
    private final TextEditState edit = new TextEditState();
    private float offset;
    private long lastClick;
    private int lastIndex = -1;

    String value() { return edit.text(); }
    void clear() { edit.clear(); offset = 0; lastIndex = -1; }
    static Box clearBox(Box b) { return new Box(b.right() - 23, b.y() + 2, 20, b.h() - 4); }

    void paint(Box b, String hint, boolean focused, boolean hover, MenuMotion motion) {
        var r = Ui.renderer();
        float amount = motion.hover("search", hover || focused);
        float active = motion.position("searchFocus", focused ? 1 : 0);
        int edge = Color.lerp(Color.lerp(LINE, 0x59DCE2F4, amount), ClubMenuScreen.menuColor(0xBDFFAECB,0xBDBFA2ED), active);
        r.gradient(b.x(), b.y(), b.w(), b.h(), 6+(b.h()/2-6)*ClubMenuScreen.skyWeight(), Color.lerp(0x67090B15, 0x90090B15, amount),
                Color.lerp(0x430B0E19, 0x780B0E19, amount), com.club.ui.Axis.VERTICAL);
        r.border(b.x(), b.y(), b.w(), b.h(), 6+(b.h()/2-6)*ClubMenuScreen.skyWeight(), .5f + .22f * active, edge);
        float cx = b.x() + 11, cy = b.cy() - .8f;
        int ink = Color.lerp(Color.lerp(MUTED, TEXT, amount), ClubMenuScreen.menuAccent(), active);
        r.border(cx - 3.6f, cy - 3.6f, 7.2f, 7.2f, 3.6f, .85f, ink);
        r.line(cx + 2.4f, cy + 2.4f, cx + 5, cy + 5, .9f, ink);
        float max = b.w() - INSET - 25;
        Box action = clearBox(b);
        if (value().isEmpty() && !focused) {
            keycap(new Box(action.cx() - 7, action.cy() - 7, 14, 14), "/", false);
        } else if (!value().isEmpty()) {
            center("×", action.cx(), action.cy(), BODY, 11, TEXT);
        }
        if (value().isEmpty() && !focused) {
            text(fit(hint, BODY, SIZE, max), b.x() + INSET, b.cy(), BODY, SIZE, ink);
            return;
        }
        float current = advance(edit.caret());
        // Reclaim blank space on the right after deleting or replacing a long query.
        float limit = Math.max(0, advance(value().length()) - max + 1);
        offset = Math.min(limit, Math.clamp(offset, Math.max(0, current - max + 1), current));
        float left = b.x() + INSET - offset;
        r.pushClip(b.x() + INSET, b.y() + 1, max + 2, b.h() - 2);
        if (focused && edit.hasSelection()) {
            float start = advance(edit.selectionStart()), end = advance(edit.selectionEnd());
            r.roundedRect(left + start, b.cy() - 6, end - start, 12, 2, ClubMenuScreen.menuColor(0x60F385AB,0x60C0A2EF));
        }
        ClubMenuScreen.drawLiteral(value(), left, b.cy(), BODY, SIZE, TEXT, com.club.ui.text.Align.LEFT);
        if (focused && System.currentTimeMillis() % 1000 < 575)
            r.rect(left + current, b.cy() - 6, .85f, 12, ClubMenuScreen.menuAccent());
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

    private float advance(int i) { return Ui.text().width(value().substring(0, i), BODY, SIZE); }

    boolean typed(String characters) {
        String s = characters.replaceAll("[\\p{Zl}\\p{Zp}\\r\\n\\t]+", " ").replaceAll("\\p{C}", "");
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
