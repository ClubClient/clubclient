package com.club.recovery;

import com.club.ui.Words;

import com.club.ui.theme.ClubSurfaces;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.text.OrderedText;
import net.minecraft.text.Text;
import net.minecraft.util.Util;

import java.util.List;

public final class RecoveryScreen extends Screen {
    private final Screen parent;
    private final ClubRecovery recovery;
    private String status;
    private List<OrderedText> explanation;
    private int panelX, panelY, panelW, panelH, statusY;

    public RecoveryScreen(Screen parent, ClubRecovery recovery) {
        super(Text.literal(Words.text("Club Safe Mode")));
        this.parent = parent;
        this.recovery = recovery;
    }

    @Override protected void init() {
        panelW = Math.min(300, width - 20);
        int buttonWidth = Math.min(216, panelW - 20);
        explanation = textRenderer.wrapLines(Text.literal(explanation()), panelW - 20);
        panelH = 136 + explanation.size() * 11;
        panelX = (width - panelW) / 2;
        panelY = Math.max(4, (height - panelH) / 2);
        int left = (width - buttonWidth) / 2;
        int top = panelY + 36 + explanation.size() * 11;
        statusY = top + 76;
        addDrawableChild(ButtonWidget.builder(Text.literal(Words.text("Continue playing")), b -> close())
                .dimensions(left, top, buttonWidth, 20).build());
        var retry = addDrawableChild(ButtonWidget.builder(Text.literal(Words.text("Retry Club next launch")), b -> {
            if (recovery.scheduleRetry()) {
                status = retryMessage();
                b.active = false;
            } else {
                status = "Could not save your choice. Check access to the settings folder.";
            }
        }).dimensions(left, top + 24, buttonWidth, 20).build());
        retry.active = recovery.canRetry();
        addDrawableChild(ButtonWidget.builder(Text.literal(Words.text("Open settings folder")), b ->
                Util.getOperatingSystem().open(FabricLoader.getInstance().getConfigDir()))
                .dimensions(left, top + 48, buttonWidth, 20).build());
    }

    @Override public void render(DrawContext context, int mouseX, int mouseY, float delta) {
        // Recovery can run before Club's shaders and fonts were registered.
        context.fill(0, 0, width, height, 0xF5181118);
        context.fill(panelX, panelY, panelX + panelW, panelY + panelH, ClubSurfaces.EDGE);
        context.fill(panelX + 1, panelY + 1, panelX + panelW - 1, panelY + panelH - 1, ClubSurfaces.PANEL);
        int center = width / 2;
        context.drawCenteredTextWithShadow(textRenderer, title, center, panelY + 9, ClubSurfaces.TEXT);
        drawLines(context, explanation, panelY + 24);
        String message = status;
        if (message == null && recovery.retryScheduled()) message = retryMessage();
        if (message == null && !recovery.canRetry() && !recovery.requested() && !recovery.retryScheduled())
            message = "Close other instances and check folder access.";
        if (message == null && recovery.requested()) message = retryMessage();
        if (message != null)
            drawLines(context, textRenderer.wrapLines(Text.literal(Words.text(message)), panelW - 20), statusY);
        super.render(context, mouseX, mouseY, delta);
    }

    private String retryMessage() {
        return recovery.requested() ? "Remove -Dclub.safeMode=true before restarting."
                : "Restart Minecraft to load Club normally.";
    }

    private String explanation() {
        String why = switch (recovery.reason()) {
            case STARTUP_INTERRUPTED -> "Minecraft closed before the last startup finished.";
            case CLIENT_CRASH -> "The last session created a Minecraft crash report.";
            case HUD_FAILURE -> "Club's HUD stopped after a rendering error.";
            case UNAVAILABLE -> "Unable to read the launch journal. Check the settings folder.";
            case REQUESTED -> "Safe Mode was requested for this launch.";
        };
        return Words.text(why) + " " + Words.text("Club features are paused. Your settings file is preserved.");
    }

    private void drawLines(DrawContext context, List<OrderedText> lines, int y) {
        for (var line : lines) {
            context.drawCenteredTextWithShadow(textRenderer, line, width / 2, y, ClubSurfaces.MUTED);
            y += 11;
        }
    }

    @Override public void close() {
        if (client != null) client.setScreen(parent);
    }
}
