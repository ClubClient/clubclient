package com.club.ui.hud;

import com.club.ui.ClubCanvas;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.hud.ChatHud;
import net.minecraft.client.gui.screen.ChatScreen;
import net.minecraft.network.message.ChatVisibility;
import net.minecraft.scoreboard.ScoreboardDisplaySlot;
import net.minecraft.scoreboard.ScoreboardEntry;
import net.minecraft.scoreboard.Team;
import net.minecraft.scoreboard.number.StyledNumberFormat;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** Vanilla HUD bounds converted to Club units, with a small reading margin around each group. */
final class HudZones {
    private static final Comparator<ScoreboardEntry> SCORE_ORDER = Comparator
            .comparingInt(ScoreboardEntry::value).reversed().thenComparing(ScoreboardEntry::owner, String.CASE_INSENSITIVE_ORDER);

    private HudZones() {}

    record Zone(String name, int[] bounds) {}

    static List<Zone> collect(MinecraftClient mc) {
        var window = mc.getWindow();
        int width = window.getScaledWidth(), height = window.getScaledHeight();
        float scale = ClubCanvas.scale(mc);
        List<Zone> zones = new ArrayList<>(5);
        zones.add(zone("Crosshair", width / 2 - 22, height / 2 - 17, 44, 34, scale));
        int hotbarWidth = 232;
        int hotbarHeight = 59;
        if (mc.player != null) {
            int heartRows = Math.max(1, (int) Math.ceil((mc.player.getMaxHealth() + mc.player.getAbsorptionAmount()) / 20f));
            hotbarHeight += Math.min(42, (heartRows - 1) * 9);
            if (mc.player.hasVehicle()) hotbarHeight += 12;
        }
        zones.add(zone("Hotbar", width / 2 - hotbarWidth / 2, height - hotbarHeight, hotbarWidth, hotbarHeight, scale));

        var bars = ((com.club.mixin.BossBarHudAccess) mc.inGameHud.getBossBarHud()).club$bars().size();
        if (bars > 0) zones.add(zone("Boss", width / 2 - 94, 0, 188, Math.min(height / 3 + 20, bars * 19 + 6), scale));
        if (mc.options.getChatVisibility().getValue() != ChatVisibility.HIDDEN) {
            boolean open = mc.currentScreen instanceof ChatScreen;
            int chatWidth = Math.min(width - 8, ChatHud.getWidth(mc.options.getChatWidth().getValue()) + 8);
            double shown = open ? mc.options.getChatHeightFocused().getValue() : mc.options.getChatHeightUnfocused().getValue();
            int chatHeight = (int) Math.ceil(ChatHud.getHeight(shown) * mc.options.getChatScale().getValue()) + 6;
            int visible = 0;
            {
                // Reserve the rendered history even when focused, capped by the chat viewport.
                var messages = ((com.club.mixin.ChatHudAccess) mc.inGameHud.getChatHud()).club$messages();
                for (var message : messages) {
                    if (!open && mc.inGameHud.getTicks() - message.addedTime() >= 200) break;
                    visible++;
                }
                chatHeight = Math.min(chatHeight, (int) Math.ceil(visible * 9 * (1 + mc.options.getChatLineSpacing().getValue())
                        * mc.options.getChatScale().getValue()) + 6);
            }
            int bottom = height - 34;
            int top = Math.max(0, bottom - chatHeight);
            if ((open || visible > 0) && bottom > top) zones.add(zone("Chat", 0, top, chatWidth, bottom - top, scale));
            if (open) zones.add(zone("Chat input", 0, height - 17, width, 17, scale));
        }
        sidebar(mc, width, height, scale, zones);
        return zones;
    }

    static boolean obscured(MinecraftClient mc, HudElement element) {
        if (mc == null || mc.inGameHud == null) return false;
        int w = mc.getWindow().getScaledWidth(), h = mc.getWindow().getScaledHeight();
        var hud = (com.club.mixin.InGameHudAccess) mc.inGameHud;
        float scale = ClubCanvas.scale(mc);
        float x = element.xLeft() * scale, y = element.yTop() * scale;
        float right = x + element.width() * scale, bottom = y + element.height() * scale;
        if (mc.options.playerListKey.isPressed() && x < w * .85 && right > w * .15 && y < h * .58) return true;
        if (hud.club$title() > 0 && y < h / 2f + 32 && bottom > h / 2f - 42) return true;
        return hud.club$overlay() > 0 && y < h - 54 && bottom > h - 76 && x < w / 2f + 120 && right > w / 2f - 120;
    }

    private static java.lang.ref.WeakReference<Object> lastObjective = new java.lang.ref.WeakReference<>(null);
    private static int lastTick, lastW, lastH;
    private static float lastScale;
    private static Zone lastSidebar;

    private static void sidebar(MinecraftClient mc, int w, int h, float scale, List<Zone> zones) {
        if (mc.world == null || mc.player == null) return;
        var board = mc.world.getScoreboard();
        var team = mc.player.getScoreboardTeam();
        var slot = team == null ? null : ScoreboardDisplaySlot.fromFormatting(team.getColor());
        var objective = slot == null ? null : board.getObjectiveForSlot(slot);
        if (objective == null) objective = board.getObjectiveForSlot(ScoreboardDisplaySlot.SIDEBAR);
        if (objective == null) return;
        int tick = mc.inGameHud.getTicks();
        if (lastObjective.get() == objective && tick == lastTick && lastW == w && lastH == h && scale == lastScale) {
            zones.add(lastSidebar);
            return;
        }
        // Only the widest visible line matters. Keep the same top 15 as vanilla in bounded memory.
        var entries = new java.util.PriorityQueue<ScoreboardEntry>(15, SCORE_ORDER.reversed());
        for (ScoreboardEntry entry : board.getScoreboardEntries(objective)) {
            if (entry.hidden()) continue;
            if (entries.size() < 15) entries.add(entry);
            else if (SCORE_ORDER.compare(entry, entries.peek()) < 0) {
                entries.poll();
                entries.add(entry);
            }
        }
        int width = mc.textRenderer.getWidth(objective.getDisplayName());
        var format = objective.getNumberFormatOr(StyledNumberFormat.RED);
        for (var entry : entries) {
            var name = Team.decorateName(board.getScoreHolderTeam(entry.owner()), entry.name());
            int numberWidth = mc.textRenderer.getWidth(entry.formatted(format));
            width = Math.max(width, mc.textRenderer.getWidth(name) + (numberWidth > 0 ? numberWidth + 5 : 0));
        }
        int rows = entries.size() * 9;
        int bottom = h / 2 + rows / 3;
        lastSidebar = zone("Scoreboard", w - width - 8, bottom - rows - 12, width + 8, rows + 16, scale);
        lastW = w; lastH = h; lastScale = scale; lastTick = tick;
        if (lastObjective.get() != objective) lastObjective = new java.lang.ref.WeakReference<>(objective);
        zones.add(lastSidebar);
    }

    private static Zone zone(String name, int x, int y, int w, int h, float scale) {
        int left = (int) Math.floor((x - 3) / scale), top = (int) Math.floor((y - 3) / scale);
        int right = (int) Math.ceil((x + w + 3) / scale), bottom = (int) Math.ceil((y + h + 3) / scale);
        return new Zone(name, new int[]{left, top, right - left, bottom - top});
    }
}
