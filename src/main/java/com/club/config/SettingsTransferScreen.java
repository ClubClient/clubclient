package com.club.config;

import com.club.ui.Words;

import com.club.ClubMod;
import com.club.compat.Mtx;
import com.club.modules.binds.ModuleBinds;
import com.club.modules.fullbright.FullbrightModule;
import com.club.ui.ClubCanvas;
import com.club.ui.Ui;
import com.club.ui.component.Container;
import com.club.ui.component.FocusManager;
import com.club.ui.component.UiContextImpl;
import com.club.ui.component.widget.Button;
import com.club.ui.text.TextStyle;
import com.club.ui.text.Weight;
import com.club.ui.theme.ClubSurfaces;
import com.google.gson.JsonParseException;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.text.Text;
import net.minecraft.util.Util;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;

import static org.lwjgl.glfw.GLFW.*;

/** Transfer a Club profile between instances using the clipboard. */
public final class SettingsTransferScreen extends Screen {
    private final com.club.ui.ClubPointer cursor = new com.club.ui.ClubPointer();
    @Override public void removed() { cursor.release(); }
    private static final float PAD = 15, GAP = 8, ACTION_H = 20;
    private static final String PROFILE_DESCRIPTION =
            "Transfer modules, HUD layout and hotkeys. Set Menu and Zoom keys in Minecraft Controls.";

    private final UiContextImpl ui = new UiContextImpl();
    private final FocusManager focus = new FocusManager();
    private final Container actions = new Container() {};
    private final long start = System.nanoTime();
    private final Screen parent;
    private ClubConfig.Transfer pending;
    private static final int PAGE_SIZE = 5;
    private final java.util.Set<ClubConfig.Section> excluded = java.util.EnumSet.noneOf(ClubConfig.Section.class);
    private List<ProfileChange> changeSummary = List.of();
    private final java.util.ArrayList<Integer> pageStarts = new java.util.ArrayList<>();
    private int page;
    private boolean writing, replacing;
    private String reviewed;
    private String status;
    private float scale = 1;
    private boolean activationHeld;

    public SettingsTransferScreen(Screen parent) {
        super(Text.literal("Settings Transfer"));
        this.parent = parent;
    }

    @Override protected void init() {
        activationHeld = false;
        rebuildActions();
    }

    private void rebuildActions() {
        focus.clear();
        actions.children().clear();
        if (pending != null) {
            var cancel = action("Cancel", Button.Variant.GHOST, this::cancelReview);
            action(writing ? Words.text("Saving…") : Words.text(replacing ? "Replace all" : "Apply changes")
                    + " (" + changeSummary.size() + ")", Button.Variant.PRIMARY,
                    this::confirmImport).enabled = !writing && !changeSummary.isEmpty();
            if (pageStarts.size() > 1) {
                action("Previous", Button.Variant.GHOST, () -> turnPage(-1));
                action("Next", Button.Variant.GHOST, () -> turnPage(1));
            }
            if (!replacing) for (var section : ClubConfig.Section.values()) {
                boolean included = !excluded.contains(section);
                action((included ? "+ " : "- ") + Words.text(section.label),
                        included ? Button.Variant.PRIMARY : Button.Variant.GHOST, () -> {
                            if (!excluded.remove(section)) excluded.add(section);
                            review(reviewed, false);
                        });
            }
            if (pending.complete()) action(replacing ? "Merge instead" : "Replace all…", Button.Variant.GHOST,
                    () -> review(reviewed, !replacing));
            focus.focusKeyboard(cancel);
            return;
        }
        action("Copy profile", Button.Variant.GHOST, this::copy);
        action("Open folder", Button.Variant.GHOST, () ->
                Util.getOperatingSystem().open(FabricLoader.getInstance().getConfigDir()));
        var paste = action("Review clipboard", Button.Variant.PRIMARY, () -> reviewImport(client.keyboard.getClipboard()));
        paste.enabled = ClubConfig.readOnlyReason() == null;
        action("Esc · Modules", Button.Variant.TEXT, this::close);
        action("Review backup", Button.Variant.GHOST, () -> {
            try {
                var latest = SettingsFiles.latestBackup(FabricLoader.getInstance().getConfigDir());
                if (latest == null) status = "No pre-import backup found.";
                else reviewImport(SettingsFiles.read(latest));
            } catch (java.io.IOException | java.io.UncheckedIOException e) {
                status = "Cannot read the latest backup.";
            }
        }).enabled = paste.enabled;
    }

    private Button action(String label, Button.Variant variant, Runnable run) {
        var button = new Button(Words.text(label)).accent(ClubSurfaces.menuAccent()).variant(variant).compact().onClick(run);
        actions.children().add(button);
        focus.register(button);
        return button;
    }

    private void copy() {
        try {
            client.keyboard.setClipboard(ClubConfig.exportSettings());
            status = "Profile copied. Choose Review clipboard in your other instance.";
        } catch (IllegalStateException e) {
            status = e.getMessage();
        }
    }

    /** Validate a received profile and present the changes for confirmation. */
    public void reviewImport(String profile) {
        excluded.clear();
        review(profile, false);
    }

    private void review(String profile, boolean replace) {
        if (writing || ClubConfig.readOnlyReason() != null) return;
        final ClubConfig.Transfer transfer;
        try {
            var menu = com.club.ClubClient.openMenuKey;
            var incoming = ClubConfig.prepareTransfer(profile, ClubConfig.get(), replace,
                    ClubCanvas.HEIGHT / Math.max(1, client.getWindow().getScaledHeight()), true);
            transfer = ProfileMerge.preserveReserved(incoming, ClubConfig.get(), key ->
                    com.club.modules.binds.HoldKeys.usesKey(key) || menu != null && !menu.isUnbound()
                            && key.equals(menu.getBoundKeyTranslationKey()));
            for (var key : transfer.settings().moduleBinds.values()) {
                try {
                    if (net.minecraft.client.util.InputUtil.fromTranslationKey(key).getCode() < 0)
                        throw new IllegalArgumentException();
                } catch (RuntimeException e) { throw new JsonParseException("Unknown key: " + key); }
            }
        } catch (JsonParseException e) {
            status = (Words.ru() ? "Ошибка импорта. " : "Import failed. ") + Words.text(e.getMessage() == null ? "Copy a Club settings file first." : e.getMessage());
            return;
        }
        var changes = ClubConfig.transferChanges(ClubConfig.get(), transfer);
        if (changes.isEmpty() && !transfer.complete()) {
            status = transfer.note().isEmpty() ? "This profile already matches your settings." : note(transfer.note());
            return;
        }
        if (changes.isEmpty()) {
            if (replace) { status = "This profile already matches your settings."; cancelReview(); return; }
            var replacement = ClubConfig.prepareTransfer(profile, ClubConfig.get(), true);
            if (ClubConfig.transferChanges(ClubConfig.get(), replacement).isEmpty()) {
                status = "This profile already matches your settings."; return;
            }
        }
        reviewed = profile;
        replacing = replace;
        pending = replace ? transfer : ClubConfig.selectSections(transfer, ClubConfig.get(), excluded);
        changes = ClubConfig.transferChanges(ClubConfig.get(), pending);
        changeSummary = List.copyOf(changes);
        pageStarts.clear();
        if (changes.isEmpty()) pageStarts.add(0);
        page = 0;
        for (int i = 0; i < changes.size(); i++) {
            if (i == 0 || !changes.get(i).group().equals(changes.get(i - 1).group())
                    || i - pageStarts.getLast() == PAGE_SIZE) pageStarts.add(i);
        }
        rebuildActions();
    }

    private void confirmImport() {
        if (writing || pending == null || changeSummary.isEmpty()) return;
        writing = true;
        rebuildActions();
        ClubConfig.importSettings(pending, client).whenComplete((backup, error) -> {
            writing = false;
            if (error == null) {
                FullbrightModule.set(ClubConfig.get().fullbright);
                ModuleBinds.init();
                com.club.modules.alerts.DurabilityAlert.clear();
                com.club.modules.zoom.ZoomModule.reset(false);
                com.club.hud.HitDistanceTracker.clear();
                com.club.hud.TargetHud.clear();
                status = backup == null ? "Settings imported." : "Imported. Backup in config/club-backups.";
            } else {
                status = "Import failed. The previous profile is still active.";
                ClubMod.LOGGER.warn("[Club] Import failed", error);
            }
            cancelReview();
        });
    }

    private void cancelReview() {
        pending = null;
        changeSummary = List.of();
        rebuildActions();
    }



    @Override public void render(DrawContext context, int mouseX, int mouseY, float delta) {
        float canvasWidth = ClubCanvas.width(client);
        scale = ClubCanvas.scale(client) * Math.min(1f, Math.min(canvasWidth / 405f, height / (ClubCanvas.scale(client) * 318f)));
        canvasWidth = width / scale;
        ui.setTime((System.nanoTime() - start) / 1_000_000_000f);
        Mtx.push(context);
        try {
            Mtx.scale(context, scale);
            Ui.beginFrame(context, scale);
            try {
                renderPanel(canvasWidth);
                actions.mouseMoved(mouseX / scale, mouseY / scale);
                actions.render(ui);
                cursor.paint(context, mouseX / scale, mouseY / scale, false);
            } finally { Ui.endFrame(); }
        } finally { Mtx.pop(context); }
    }

    private void renderPanel(float canvasWidth) {
        var r = ui.renderer();
        var text = ui.text();
        var copyStyle = TextStyle.of(Weight.CLOVER_MEDIUM, 9.1f, ClubSurfaces.MUTED);
        var captionStyle = TextStyle.of(Weight.CLOVER, 10.2f, ClubSurfaces.TEXT);
        var statusStyle = TextStyle.of(Weight.MEDIUM, 9.3f, ClubSurfaces.TEXT);
        float w = Math.min(pending == null ? 411 : 455, canvasWidth * .92f);
        float x = (canvasWidth - w) / 2, left = x + PAD, right = x + w - PAD;
        boolean reviewing = pending != null;
        float split = left + 122, outputX = split + 16, outputW = right - outputX;
        String hint = status == null ? ClubConfig.saveWarning() : status;
        if (hint != null && hint.length() > 108) hint = hint.substring(0, 105) + "…";
        String message = Words.text(hint == null ? "Review the changes before applying a copied profile." : hint);
        TextStyle messageStyle = hint == null ? copyStyle : statusStyle;
        int lines = text.wrap(message, messageStyle.weight, messageStyle.size, outputW).size();
        float h = reviewing ? (replacing ? 136 : 166) + Math.max(1, Math.min(PAGE_SIZE, changeSummary.size())) * 21
                + (pageStarts.size() > 1 ? 28 : 0) : 166 + Math.max(0, lines - 2) * 12;
        float y = (height / scale - h) / 2;
        float bodyY = y + (reviewing ? (replacing ? 54 : 84) : 61), footer = y + h - (reviewing ? 35 : 30);
        float bodyH = footer - bodyY - 9;

        r.rect(0, 0, canvasWidth + 2, height / scale + 2, 0x12161019);
        if(com.club.config.ClubConfig.get().blurMenu()) r.backdrop(x, y, w, h, 10, 2.45f, .98f);
        ClubSurfaces.menuPanel(r, x, y, w, h);
        text.draw(Words.text(title.getString()), left, y + 10, TextStyle.of(Weight.CLOVER, 14f, ClubSurfaces.TEXT));
        String summary = Words.ru() ? "Изменений " + changeSummary.size()
                + (replacing ? " · Замена профиля" : " · Объединение") + " · С копией"
                : changeSummary.size() + (changeSummary.size() == 1 ? " change" : " changes")
                + (replacing ? " · Replace entire profile" : " · Merge only") + " · Backup first";
        drawLines(reviewing ? summary
                    + (pending.note().isEmpty() ? "" : " · " + shortValue(note(pending.note()), 210)) : Words.text(PROFILE_DESCRIPTION),
                left, y + 32, right - left, copyStyle);
        r.rect(left, footer, right - left, .65f, ClubSurfaces.RULE);

        var buttons = actions.children();
        if (reviewing) {
            if (!replacing) {
                int offset = pageStarts.size() > 1 ? 4 : 2;
                float step = (right - left + GAP) / ClubConfig.Section.values().length;
                for (int i = 0; i < ClubConfig.Section.values().length; i++)
                    buttons.get(offset + i).layout(left + step * i, bodyY - 28, step - GAP, ACTION_H);
            }
            int first = pageStarts.get(page);
            int end = page + 1 == pageStarts.size() ? changeSummary.size() : pageStarts.get(page + 1);
            float fieldWidth = (right - left - 22) * .44f;
            float valueWidth = (right - left - 22 - fieldWidth - 18) / 2;
            float oldX = left + 10 + fieldWidth, newX = oldX + valueWidth + 18;
            ClubSurfaces.well(r, left, bodyY, right - left, bodyH - (pageStarts.size() > 1 ? 28 : 0), 5);
            text.draw(changeSummary.isEmpty() ? Words.text("No changes to merge") : shortValue(groupLabel(changeSummary.get(first).group()), fieldWidth - 5),
                    left + 10, bodyY + 8, statusStyle);
            text.draw(Words.text("Current"), oldX, bodyY + 8, copyStyle);
            text.draw(Words.text("Incoming"), newX, bodyY + 8, copyStyle);
            var incoming = TextStyle.of(Weight.CLOVER, 10, ClubSurfaces.constellation()?0xFFC5B7E5:ClubSurfaces.ACCENT);
            for (int i = first; i < end; i++) {
                float rowY = bodyY + 27 + (i - first) * 21;
                var change = changeSummary.get(i);
                r.rect(left + 9, rowY - 5, right - left - 18, .55f, ClubSurfaces.RULE);
                text.draw(shortValue(change.label(), fieldWidth - 7), left + 10, rowY, statusStyle);
                text.draw(shortValue(change.before(), valueWidth - 3), oldX, rowY, statusStyle);
                text.draw("→", newX - 15, rowY, copyStyle);
                text.draw(shortValue(change.after(), valueWidth - 4), newX, rowY, incoming);
            }
            if (pageStarts.size() > 1) {
                text.draw((Words.ru() ? "Стр. " : "Page ") + (page + 1) + " / " + pageStarts.size(), left, footer - 26, statusStyle);
                buttons.get(2).layout(right - 150, footer - 31, 72, ACTION_H);
                buttons.get(3).layout(right - 72, footer - 31, 72, ACTION_H);
            }
            if (pending.complete()) buttons.getLast().layout(left, footer + 7, 100, ACTION_H);
            float importWidth = 115, cancelWidth = 57;
            buttons.get(0).layout(right - importWidth - cancelWidth - GAP, footer + 7, cancelWidth, ACTION_H);
            buttons.get(1).layout(right - importWidth, footer + 7, importWidth, ACTION_H);
        } else {
            r.rect(split, bodyY, .65f, bodyH, ClubSurfaces.RULE);
            text.draw(Words.text("Current profile"), left, bodyY, captionStyle);
            text.draw(Words.text("Import a profile"), outputX, bodyY, captionStyle);
            float actionW = split - left - 15;
            buttons.get(0).layout(left, bodyY + 19, actionW, ACTION_H);
            buttons.get(1).layout(left, bodyY + 44, actionW, ACTION_H);
            drawLines(message, outputX, bodyY + 17, outputW, messageStyle);
            buttons.get(2).layout(outputX, bodyY + bodyH - ACTION_H - 2, 109, ACTION_H);
            buttons.get(3).layout(right - 95, footer + 5, 95, ACTION_H);
            buttons.get(4).layout(left, footer + 5, 125, ACTION_H);
        }
    }

    private static String groupLabel(String group) {
        if (!Words.ru()) return group;
        int split = group.indexOf(" / ");
        return split < 0 ? Words.text(group) : Words.text(group.substring(0, split)) + " / "
                + Words.text(group.substring(split + 3));
    }

    private static String note(String message) {
        return Words.ru() ? message.replace("Local key kept", "Сохранена клавиша")
                .replace("Skipped", "Пропущено").replace("Adjusted", "Исправлено")
                .replace("Menu/Zoom key skipped", "Пропущена клавиша меню или зума") : message;
    }

    private String shortValue(String value, float width) {
        value = Words.text(value);
        if (ui.text().width(value, Weight.CLOVER, 10) <= width) return value;
        int n = Math.min(value.length(), 60);
        while (n > 0 && ui.text().width(value.substring(0, n) + "…", Weight.CLOVER, 10) > width) n--;
        return value.substring(0, n) + "…";
    }

    private void turnPage(int delta) {
        if (pending != null) page = Math.floorMod(page + delta, pageStarts.size());
    }

    @Override public boolean mouseScrolled(double x, double y, double horizontal, double vertical) {
        if (pending == null || vertical == 0) return false;
        turnPage(vertical > 0 ? -1 : 1);
        return true;
    }

    private void drawLines(String message, float x, float y, float width, TextStyle style) {
        var text = ui.text();
        for (String line : text.wrap(message, style.weight, style.size, width)) {
            text.draw(line, x, y, style);
            y += 12;
        }
    }

    @Override public boolean shouldPause() { return false; }

    @Override public void renderBackground(DrawContext context, int x, int y, float delta) {}

    //? if <1.21.9 {
    @Override public boolean mouseClicked(double x, double y, int button) {
        return clickAction(x, y, button) || super.mouseClicked(x, y, button);
    }
    @Override public boolean mouseReleased(double x, double y, int button) {
        return releaseAction(x, y, button) || super.mouseReleased(x, y, button);
    }
    @Override public boolean keyPressed(int key, int scan, int mods) {
        return keyAction(key, scan, mods) || super.keyPressed(key, scan, mods);
    }
    @Override public boolean keyReleased(int key, int scan, int mods) {
        if (activationKey(key)) activationHeld = false;
        return super.keyReleased(key, scan, mods);
    }
    //?} else {
    /*@Override public boolean mouseClicked(net.minecraft.client.gui.Click c, boolean doubled) {
        return clickAction(c.x(), c.y(), c.button()) || super.mouseClicked(c, doubled);
    }
    @Override public boolean mouseReleased(net.minecraft.client.gui.Click c) {
        return releaseAction(c.x(), c.y(), c.button()) || super.mouseReleased(c);
    }
    @Override public boolean keyPressed(net.minecraft.client.input.KeyInput input) {
        return keyAction(input.key(), input.scancode(), input.modifiers()) || super.keyPressed(input);
    }
    @Override public boolean keyReleased(net.minecraft.client.input.KeyInput input) {
        if (activationKey(input.key())) activationHeld = false;
        return super.keyReleased(input);
    }*/
    //?}

    private boolean clickAction(double x, double y, int button) {
        if (button != 0) return false;
        focus.clickFocus(x / scale, y / scale);
        return !writing && actions.mouseClicked(x / scale, y / scale, button);
    }

    private boolean releaseAction(double x, double y, int button) {
        return !writing && button == 0 && actions.mouseReleased(x / scale, y / scale, button);
    }

    private boolean keyAction(int key, int scan, int mods) {
        if (writing) return true;
        if (pending != null && (key == GLFW_KEY_PAGE_UP || key == GLFW_KEY_PAGE_DOWN)) {
            turnPage(key == GLFW_KEY_PAGE_UP ? -1 : 1);
            return true;
        }
        if (key == GLFW_KEY_ESCAPE) {
            close();
            return true;
        }
        if (key == GLFW_KEY_TAB) {
            do {
                if ((mods & GLFW_MOD_SHIFT) == 0) focus.next(); else focus.previous();
            } while (!focus.focused().enabled);
            return true;
        }
        if (activationKey(key)) {
            if (activationHeld) return true;
            activationHeld = true;
        }
        return focus.keyPressed(key, scan, mods);
    }

    private static boolean activationKey(int key) {
        return key == GLFW_KEY_SPACE || key == GLFW_KEY_ENTER || key == GLFW_KEY_KP_ENTER;
    }

    @Override public void close() {
        if (writing) return;
        if (pending != null) cancelReview();
        else if (client != null) client.setScreen(parent);
    }
}
