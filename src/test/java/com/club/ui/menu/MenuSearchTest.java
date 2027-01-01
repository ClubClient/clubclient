package com.club.ui.menu;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;
import static org.lwjgl.glfw.GLFW.*;

class MenuSearchTest {
    @Test void pasteAndReplaceKeepTheSearchOnOneLine() {
        var field = new MenuSearch();
        assertTrue(field.typed("Offset\r\nX"));
        assertEquals("Offset X", field.value());
        assertTrue(field.key(GLFW_KEY_A, GLFW_MOD_CONTROL, null));
        assertTrue(field.typed("левая\tрука"));
        assertEquals("левая рука", field.value());
        assertTrue(field.key(GLFW_KEY_BACKSPACE, GLFW_MOD_CONTROL, null));
        assertEquals("левая ", field.value());
        field.clear();
        assertEquals("", field.value());
    }

    @Test void userCanReplaceAFullQueryAndTheLengthLimitDoesNotSplitSurrogates() {
        var field = new MenuSearch();
        assertTrue(field.typed("a".repeat(79) + "\ud83d\ude00"));
        assertEquals("a".repeat(79), field.value());
        assertTrue(field.typed("b"));
        assertFalse(field.typed("c"));
        assertTrue(field.key(GLFW_KEY_A, GLFW_MOD_CONTROL, null));
        assertTrue(field.typed("броня"));
        assertEquals("броня", field.value());
    }
}
