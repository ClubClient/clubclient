package com.club.ui.theme;

import com.club.ui.text.Weight;

public record Typography(Role display, Role title, Role heading, Role body, Role label, Role caption) {

    public static final Role CONTROL = new Role(Weight.MEDIUM, 9.5f, 12);
    public static final Role NOTE = new Role(Weight.REGULAR, 8.7f, 11);
    public static final Role PANEL_TITLE = new Role(Weight.SEMIBOLD, 14, 18);
    public record Role(Weight weight, float size, float lineHeight) {}
}
