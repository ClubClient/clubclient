package com.club.ui;

import com.club.compat.Mtx;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.util.Identifier;

import static org.lwjgl.glfw.GLFW.*;

/** Screen-local pointer. Only hide a normal OS cursor and never take over Minecraft's camera grab. */
public final class ClubPointer {
    private static final Identifier ATLAS = Identifier.of("club", "ui/cursors.png");
    private static final int CELL = 64;
    private long hiddenWindow;

    public void release() {
        if (hiddenWindow != 0 && glfwGetInputMode(hiddenWindow, GLFW_CURSOR) == GLFW_CURSOR_HIDDEN)
            glfwSetInputMode(hiddenWindow, GLFW_CURSOR, GLFW_CURSOR_NORMAL);
        hiddenWindow = 0;
    }

    public void paint(DrawContext context, float x, float y, boolean text) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client.getOverlay() != null || client.currentScreen == null) {
            release();
            return;
        }
        long handle = client.getWindow().getHandle();
        int mode = glfwGetInputMode(handle, GLFW_CURSOR);
        if (mode == GLFW_CURSOR_NORMAL) {
            glfwSetInputMode(handle, GLFW_CURSOR, GLFW_CURSOR_HIDDEN);
            hiddenWindow = handle;
        } else if (mode != GLFW_CURSOR_HIDDEN || hiddenWindow != handle) return;
        if (x < 0 || y < 0) return;
        Ui.endFrame();
        // Draw at device resolution. Menu scale and Minecraft GUI scale may both be fractional.
        int column = Math.clamp(Math.round((client.getWindow().getFramebufferHeight() * (18f / 1080) - 16) / 2), 0, 15);
        int row = text ? 2 : glfwGetMouseButton(handle, GLFW_MOUSE_BUTTON_LEFT) == GLFW_PRESS ? 1 : 0;
        int origin = text ? -32 : -8;
        Mtx.push(context);
        try {
            Mtx.translate(context, Ui.snapPx(x), Ui.snapPx(y));
            Mtx.scale(context, Ui.onePx() * Math.min(1f, Math.max(.75f, client.getWindow().getFramebufferHeight() / 960f)));
            //? if <1.21.5 {
            context.drawTexture(ATLAS, origin, origin, CELL, CELL, column * CELL, row * CELL,
                    CELL, CELL, 16 * CELL, 3 * CELL);
            //?} else {
            /*context.drawTexture(net.minecraft.client.gl.RenderPipelines.GUI_TEXTURED, ATLAS, origin, origin,
                    column * CELL, row * CELL, CELL, CELL, CELL, CELL, 16 * CELL, 3 * CELL);*/
            //?}
        } finally { Mtx.pop(context); }
    }
}
