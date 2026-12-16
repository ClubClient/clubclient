package com.club.modules.fullbright;

import net.minecraft.client.MinecraftClient;

/** Render-side mirror shared by the module switch, key binding and profile import. */
public final class FullbrightModule {
    private FullbrightModule() {}
    // Terrain workers read the flag as well as the render thread.
    private static volatile boolean on;
    private static boolean rebuild;

    public static boolean on() { return on; }

    public static void set(boolean enabled) {
        if (enabled == on) return;
        on = enabled;
        rebuild = MinecraftClient.getInstance().world != null;
    }

    /** Rebuild baked vertex colors once on the client thread, never inside a draw call. */
    public static void refresh(MinecraftClient client) {
        if (!rebuild) return;
        rebuild = false;
        if (client.world != null) client.worldRenderer.reload();
    }
}
