package com.club.compat;

/** Direct GL draw counts are version-specific. CPU samples exist on all renderers. */
public final class HudCounters {
    private HudCounters() {}

    /** True where the direct GL draw counters exist. */
    //? if <1.21.5 {
    public static final boolean AVAILABLE = true;
    //?} else {
    /*public static final boolean AVAILABLE = false;*/
    //?}
}
