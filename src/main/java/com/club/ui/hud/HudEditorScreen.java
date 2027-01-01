package com.club.ui.hud;

import com.club.ui.Words;

import com.club.config.ArmorLayout;
import com.club.config.ClubConfig;
import com.club.hud.HudSpace;
import com.club.hud.PixelIcons;
import com.club.ui.ClubCanvas;
import com.club.ui.Ui;
import com.club.ui.UiContext;
import com.club.ui.UiRenderer;
import com.club.ui.motion.Curves;
import com.club.ui.motion.Transition;
import com.club.ui.component.Component;
import com.club.ui.component.Container;
import com.club.ui.component.FocusManager;
import com.club.ui.component.DuoPaint;
import com.club.ui.component.UiContextImpl;
import com.club.ui.component.widget.Button;
import com.club.ui.component.widget.Label;
import com.club.ui.component.widget.Slider;
import com.club.ui.component.widget.Toggle;
import com.club.ui.layout.Size;
import com.club.ui.text.Align;
import com.club.ui.text.TextStyle;
import com.club.ui.theme.Tokens;
import com.club.ui.theme.ClubSurfaces;
import com.club.ui.theme.Typography;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.text.Text;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.lwjgl.glfw.GLFW.*;

/** Editor using the same boxes and scaled samples as the in-world HUD. */
public final class HudEditorScreen extends Screen {
    private final com.club.ui.ClubPointer cursor = new com.club.ui.ClubPointer();
    private static final int PANEL_W = 234, MARGIN = 12, PAD = 11, ROW = 22;
    private static final int STACKED_LABEL = 14;
    private boolean narrow;
    private float panelTop = 68, tabsY, settingsY;
    private final Screen parent;
    private final String initialElement;
    private final List<HudElement> elements = List.of(new TargetElement(), new ArmorElement(), new EffectsElement(),
            new HitDistanceElement(), new SprintElement(), new InfoElement());
    private final int[][] occupied = new int[elements.size() + 1][4];
    private final HudCanvas canvas = new HudCanvas(true, true);
    private final UiContextImpl ui = new UiContextImpl();
    private final FocusManager focus = new FocusManager();
    private final Pane toolbar = new Pane(), settings = new Pane();
    private final List<Label> labels = new ArrayList<>();
    private final long start = System.nanoTime();
    private final Button[] elementButtons = new Button[elements.size()];
    private final Transition[] tabSelection = new Transition[elements.size()];
    private Toggle grid;
    private Segmented appearance, tint;
    private Slider sizeControl, opacityControl;
    private Button reset, done;
    private boolean confirmReset;
    private record WidgetState(int x, int y, float scale, boolean visible) {}
    private record Layout(List<WidgetState> widgets, Map<String, Integer> origins,
                          int style, GlassSettings glass,
                          int armorLayout, boolean percent, boolean horizontal) {}
    record GlassSettings(Map<String, Integer> tints, Map<String, Integer> opacities) {
        static GlassSettings capture(ClubConfig.Hud h) {
            return new GlassSettings(Map.copyOf(h.cloverTints), Map.copyOf(h.cloverOpacities));
        }

        void restore(ClubConfig.Hud h) {
            h.cloverTints.clear();
            h.cloverTints.putAll(tints);
            h.cloverOpacities.clear();
            h.cloverOpacities.putAll(opacities);
        }
    }
    private final java.util.ArrayDeque<Layout> undo = new java.util.ArrayDeque<>();

    private Layout currentLayout() {
        var h = hud();
        return new Layout(elements.stream().map(e ->
                new WidgetState(e.cfgX(), e.cfgY(), e.cfgScale(), e.cfgEnabled())).toList(),
                Map.copyOf(h.origins), h.style, GlassSettings.capture(h),
                h.armorLayout, h.armorPercent, h.potionHorizontal);
    }

    private void checkpoint() {
        if (ClubConfig.readOnlyReason() != null) return;
        Layout before = currentLayout();
        if (before.equals(undo.peekLast())) return;
        if (undo.size() == 32) undo.removeFirst();
        undo.addLast(before);
    }

    private void undoChange() {
        if (canvas.dragging() || pressOwner != 0 || ClubConfig.readOnlyReason() != null) return;
        Layout current = currentLayout();
        while (!undo.isEmpty()) {
            Layout previous = undo.removeLast();
            if (previous.equals(current)) continue;
            var h = hud();
            for (int i = 0; i < elements.size(); i++) {
                var e = elements.get(i);
                var state = previous.widgets.get(i);
                e.cfgX(state.x);
                e.cfgY(state.y);
                setScale(e, state.scale);
                if (e.cfgEnabled() != state.visible) setVisibility(e, state.visible);
            }
            h.origins.clear();
            h.origins.putAll(previous.origins);
            h.style = previous.style;
            previous.glass.restore(h);
            h.armorLayout = previous.armorLayout;
            h.armorPercent = previous.percent;
            h.potionHorizontal = previous.horizontal;
            Component active = focus.focused();
            int row = settings.children().indexOf(active);
            int tool = toolbar.children().indexOf(active);
            boolean keyboard = active != null && active.isFocusVisible();
            init();
            if (keyboard && tool >= 0) focus.focusKeyboard(toolbar.children().get(tool));
            else if (keyboard && current.style == previous.style && row >= 0 && row < settings.children().size())
                focus.focusKeyboard(settings.children().get(row));
            ClubConfig.save();
            return;
        }
    }
    private float confirmUntil;
    private float scale = 1f, panelX, panelW, panelH;
    private double mouseX, mouseY;
    private int pressOwner;

    public HudEditorScreen() { this(null); }

    public HudEditorScreen(Screen parent) { this(parent, null); }

    public HudEditorScreen(Screen parent, String initialElement) {
        super(Text.literal("HUD Layout"));
        this.parent = parent;
        this.initialElement = initialElement;
        elements.forEach(canvas::add);
    }

    private ClubConfig.Hud hud() { return ClubConfig.get().hud; }

    @Override protected void init() {
        finishInput();
        HudSpace.migrate(MinecraftClient.getInstance());
        scale = ClubCanvas.scale(MinecraftClient.getInstance());
        toolbar.clear();
        settings.clear();
        confirmReset = false;
        grid = new Toggle(canvas.gridSnap()).onChange(canvas::setGridSnap);
        reset = new Button(Words.text("Reset all positions…")).variant(Button.Variant.GHOST).compact().onClick(this::resetAll);
        done = new Button(Words.text("Done")).accent(ClubSurfaces.menuAccent()).variant(Button.Variant.PRIMARY).compact().onClick(this::close);
        appearance = new Segmented(new String[]{"Clover", "Air", "Contrast"}, hud().style, i -> {
            boolean keyboard = appearance.isFocusVisible();
            hud().style = i;
            rebuildSettings();
            if (keyboard) focus.focusKeyboard(appearance);
            else focus.focus(appearance);
            ClubConfig.save();
        });
        toolbar.add(appearance);
        toolbar.add(grid);
        toolbar.add(reset);
        toolbar.add(done);
        for (int i = 0; i < elements.size(); i++) {
            HudElement element = elements.get(i);
            Button tab = new Button(Words.ru() && element.id.equals("hitDistance") ? "Дистанция" : Words.text(element.displayName()))
                    .variant(Button.Variant.TEXT).compact();
            elementButtons[i] = tab.onClick(() -> {
                boolean keyboard = tab.isFocusVisible();
                canvas.selectByDisplayName(element.displayName());
                if (keyboard) focus.focusKeyboard(tab);
            });
            tabSelection[i] = new Transition(0, .18f, Curves.DECELERATE);
            toolbar.add(elementButtons[i]);
        }
        canvas.onSelectionChanged = this::rebuildSettings;
        if (initialElement != null && canvas.selected() == null) {
            for (HudElement element : elements)
                if (element.id.equals(initialElement)) canvas.selectByDisplayName(element.displayName());
        }
        rebuildSettings();
    }

    private void resetAll() {
        if (!confirmReset) {
            confirmReset = true;
            confirmUntil = ui.time() + 3;
            reset.label(Words.text("Reset all positions?")).armed(true);
            return;
        }
        cancelReset();
        for (HudElement element : elements) resetPosition(element);
        ClubConfig.save();
    }

    private void cancelReset() {
        confirmReset = false;
        reset.label(Words.text("Reset all positions…")).armed(false);
    }

    private static void resetPosition(HudElement element) {
        for (String suffix : new String[]{"", "W", "Y", "H"})
            ClubConfig.get().hud.origins.remove(element.id + suffix);
        int start = "info".equals(element.id) ? 8 : -1;
        element.cfgX(start);
        element.cfgY(start);
    }

    private void rebuildSettings() {
        if (confirmReset) cancelReset();
        settings.clear();
        sizeControl = null;
        opacityControl = null;
        tint = null;
        labels.clear();
        focus.clear();
        for (Button button : elementButtons) focus.register(button);
        focus.register(appearance);
        HudElement selected = canvas.selected();
        if (selected != null) addWidgetSettings(selected);
        focus.register(grid);
        focus.register(reset);
        focus.register(done);
    }

    private void addWidgetSettings(HudElement selected) {
        addRow("Visible", new Toggle(selected.cfgEnabled()).onChange(v -> {
            setVisibility(selected, v);
            ClubConfig.save();
        }));
        sizeControl = new Slider(selected.cfgScale(), .5f, 2f, .05f).onChange(v -> setScale(selected, v))
                .onRelease(ClubConfig::save);
        addRow("Size", sizeControl);
        if (hud().style == 0 && !(selected instanceof TargetElement)) {
            // Bind each control to its own widget for the entire gesture, including release.
            String id = selected.id;
            tint = new Segmented(new String[]{"Graphite", "Plum", "Cherry"}, hud().tintFor(id), i -> {
                hud().cloverTints.put(id, i);
                ClubConfig.save();
            });
            addRow("HUD tint", tint);
            opacityControl = new Slider(hud().opacityFor(id), ClubConfig.Hud.MIN_OPACITY,
                    ClubConfig.Hud.MAX_OPACITY, 1)
                    .onChange(v -> hud().cloverOpacities.put(id, Math.round(v)))
                    .onRelease(ClubConfig::save);
            addRow("Opacity, %", opacityControl);
        }
        if (selected instanceof ArmorElement) {
            addRow("Value", new Segmented(new String[]{"Percent", "Count"}, hud().armorPercent ? 0 : 1, i -> {
                hud().armorPercent = i == 0;
                ClubConfig.save();
            }));
            addRow("Layout", new Segmented(new String[]{"Row", "Column"}, 1 - ArmorLayout.fromIndex(hud().armorLayout).index(), i -> {
                hud().armorLayout = 1 - i;
                ClubConfig.save();
            }));
        } else if (selected instanceof EffectsElement) {
            addRow("Layout", new Segmented(new String[]{"Row", "Column"}, hud().potionHorizontal ? 0 : 1, i -> {
                hud().potionHorizontal = i == 0;
                ClubConfig.save();
            }));
        }
        Button resetPosition = new Button(Words.ru() ? Words.text("Reset position") : "Reset " + selected.displayName() + " position").variant(Button.Variant.GHOST).compact().onClick(() -> {
            resetPosition(selected);
            ClubConfig.save();
        });
        settings.add(resetPosition);
        focus.register(resetPosition);
    }

    private void addRow(String name, Component control) {
        labels.add(new Label(Words.text(name), Typography.CONTROL).color(Tokens.palette().textMuted()).ellipsize(true));
        settings.add(control);
        focus.register(control);
    }

    private void layout(MinecraftClient mc) {
        float canvasWidth = ClubCanvas.width(mc);
        panelW = Math.min(PANEL_W, canvasWidth - 2 * MARGIN);
        canvas.setScreen(Math.round(canvasWidth), ClubCanvas.heightI());
        canvas.layoutFromConfig(mc, true);
        float inner = panelW - 2 * PAD;
        // Grid label + switch (77), gap (6) and reset (119) need 202 units side by side.
        narrow = inner < 202;
        int caption = narrow ? STACKED_LABEL : 0;
        int extra = caption + (tint == null ? 0 : caption);
        panelH = 160 + extra + (canvas.selected() == null ? 0 : 48 + ROW * labels.size())
                + (narrow ? ROW + Typography.NOTE.lineHeight() : 0);
        if (pressOwner == 0 || panelX < MARGIN) placePanel(Math.round(canvasWidth));
        tabsY = panelTop + 34;
        settingsY = tabsY + 75 + caption;
        float tabW = inner / 3;
        for (int i = 0; i < elementButtons.length; i++) {
            elementButtons[i].layout(panelX + PAD + (i % 3) * tabW, tabsY + (i / 3) * 20, tabW, 20);
        }
        done.layout(panelX + panelW - PAD - 42, panelTop + 6, 42, 18);
        float labelW = narrow ? 0 : 60;
        float controlX = panelX + PAD + labelW, controlW = inner - labelW;
        appearance.layout(controlX, tabsY + 46 + caption, controlW, 20);
        float footer = settingsY;
        if (canvas.selected() != null) {
            sizeControl.syncValue(canvas.selected().cfgScale());
            float y = settingsY + 22;
            float available = Math.min(130, (panelW - 2 * PAD) * .63f);
            for (int i = 0; i < labels.size(); i++) {
                Component control = settings.children().get(i);
                if (control == tint && narrow) {
                    labels.get(i).layout(panelX + PAD, y, inner, 12);
                    tint.layout(panelX + PAD, y + caption, inner, 20);
                    y += caption + ROW;
                    continue;
                }
                labels.get(i).layout(panelX + PAD, y + 5, inner - available - 6, 12);
                Size size = control.measure(available, 22);
                float cw = Math.min(available, Math.max(26, size.w())), ch = Math.min(22, size.h());
                control.layout(panelX + panelW - PAD - cw, y + (ROW - ch) / 2, cw, ch);
                y += ROW;
            }

            settings.children().getLast().layout(panelX + PAD, y + 2, panelW - 2 * PAD, 20);
            footer = y + 26;
        }
        grid.layout(panelX + PAD + (narrow ? inner - 46 : 31), footer + 11, 46, 14);
        float resetW = narrow ? inner : 119;
        reset.layout(panelX + panelW - PAD - resetW, footer + 6 + (narrow ? ROW : 0), resetW, 22);
    }

    // The preview always keeps its in-game coordinates. Only the editor moves.
    private void placePanel(int width) {
        int n = 0;
        var selected = canvas.selected();
        for (var element : elements) {
            if (element.width() <= 0 || element.height() <= 0) continue;
            int[] rect = occupied[n];
            rect[0] = (int)element.xLeft() - 9;
            rect[1] = (int)element.yTop() - 9;
            rect[2] = (int)element.width() + 18;
            rect[3] = (int)element.height() + 18;
            if (element == selected) { occupied[n] = occupied[0]; occupied[0] = rect; }
            n++;
        }
        var sidebar = canvas.sidebar();
        int widgets = n;
        if (sidebar != null) {
            var rect = occupied[n++];
            rect[0] = sidebar[0] - 8; rect[1] = sidebar[1] - 8;
            rect[2] = sidebar[2] + 16; rect[3] = sidebar[3] + 16;
        }
        // Try both edges before moving into the play area. Preserve the active side when possible.
        int left = MARGIN, right = width - MARGIN - (int)panelW;
        int first = panelX > width / 2f ? right : left, other = first == left ? right : left;
        int w = (int)panelW, h = (int)panelH;
        int[] pos = HudSnap.nearestFree(first, 68, w, h, width, ClubCanvas.heightI(), MARGIN, occupied, n);
        if (pos == null || pos[0] != first || pos[1] != 68) {
            int[] alternate = HudSnap.nearestFree(other, 68, w, h, width, ClubCanvas.heightI(), MARGIN, occupied, n);
            if (alternate != null && alternate[0] == other && alternate[1] == 68) pos = alternate;
        }
        if (pos == null && sidebar != null)
            pos = HudSnap.nearestFree(first, 68, w, h, width, ClubCanvas.heightI(), MARGIN, occupied, widgets);
        if (pos == null && selected != null && selected.width() > 0)
            pos = HudSnap.nearestFree(first, 68, w, h, width, ClubCanvas.heightI(), MARGIN, occupied, 1);
        panelX = pos == null ? first : pos[0];
        panelTop = pos == null ? 68 : pos[1];
    }

    public boolean sampleAtSavedPosition(String id) {
        var e = canvas.visibleElement(id);
        return e != null && e.yTop() == e.cfgY() && e.xLeft() == e.cfgX();
    }

    public boolean panelClearsSelection() {
        var selected = canvas.selected();
        return selected != null && selected.width() > 0 && (panelX + panelW <= selected.xLeft()
                || panelX >= selected.xLeft() + selected.width() || panelTop + panelH <= selected.yTop()
                || panelTop >= selected.yTop() + selected.height());
    }

    private static void panel(UiRenderer renderer, float x, float y, float w, float h) {
        if(com.club.config.ClubConfig.get().blurMenu()) renderer.backdrop(x, y, w, h, 10, 2.45f, .98f);
        ClubSurfaces.menuPanel(renderer, x, y, w, h);
    }

    private void label(String value, float x, float y, Typography.Role role, int color) {
        ui.text().draw(Words.text(value), x, y, TextStyle.of(role.weight(), role.size(), color));
    }

    @Override public void render(DrawContext dc, int mx, int my, float tickDelta) {
        MinecraftClient mc = MinecraftClient.getInstance();
        ui.setTime((System.nanoTime() - start) / 1_000_000_000f);
        scale = ClubCanvas.scale(mc);
        mouseX = mx / scale;
        mouseY = my / scale;
        if (confirmReset && ui.time() > confirmUntil) {
            cancelReset();
        }
        com.club.compat.Mtx.push(dc);
        com.club.compat.Mtx.scale(dc, scale);
        Ui.beginFrame(dc, scale);
        try {
            PixelIcons.set(dc);
            layout(mc);
            var r = ui.renderer();
            var palette = Tokens.palette();
            if (canvas.dragging() || canvas.gridSnap()) canvas.drawZones(ui);
            if (!canvas.dragging() && overPanel(mouseX, mouseY)) canvas.mouseMoved(-1, -1);
            else canvas.mouseMoved(mouseX, mouseY);
            canvas.render(ui);

            if (!canvas.dragging()) {
                panel(r, panelX, panelTop, panelW, panelH);
                label(panelW - 2 * PAD < 156 ? "HUD" : "HUD · Preview",
                        panelX + PAD, panelTop + 6, Typography.PANEL_TITLE, palette.textHi());
                r.rect(panelX + PAD, tabsY - 4, panelW - 2 * PAD, 1, Tokens.border().defaultColor());
                for (int i = 0; i < elementButtons.length; i++) {
                    Button button = elementButtons[i];
                    Transition selection = tabSelection[i];
                    selection.target(elements.get(i) == canvas.selected() ? 1 : 0, ui.time());
                    float t = selection.value(ui.time());
                    if (t > 0) {
                        r.roundedRect(button.xLeft() + 1, button.yTop() + 1, button.width() - 2, 18, 4,
                                com.club.ui.Color.scaleAlpha(ClubSurfaces.MENU_SELECTED, t));
                        r.roundedRect(button.xLeft() + button.width() / 2 - 12 * t, button.yTop() + 18,
                                24 * t, 1.5f, .75f, ClubSurfaces.menuAccent());
                    }
                }
                float captionY = narrow ? -STACKED_LABEL : 4;
                label("HUD style", panelX + PAD, appearance.yTop() + captionY, Typography.CONTROL, palette.textMuted());
                float footer = grid.yTop() - 11;
                r.rect(panelX + PAD, footer, panelW - 2 * PAD, 1, Tokens.border().defaultColor());
                label("Grid", panelX + PAD, grid.yTop() + 1, Typography.CONTROL, palette.textMuted());
                var hint = TextStyle.of(Typography.NOTE.weight(), Typography.NOTE.size(), palette.textMuted());
                ui.text().drawWrapped(Words.text(ClubConfig.readOnlyReason() == null ? "Drag / arrows · Shift ×8 · Ctrl+Z undo" : "Read-only profile · editing disabled"),
                        panelX + PAD, reset.yTop() + reset.height() + 4, panelW - 2 * PAD, hint);
                toolbar.mouseMoved(mouseX, mouseY);
                toolbar.render(ui);
                HudElement selected = canvas.selected();
                if (selected != null) {
                    r.rect(panelX + PAD, settingsY, panelW - 2 * PAD, .5f, 0x20FFFFFF);
                    label(selected.displayName(), panelX + PAD, settingsY + 5, Typography.CONTROL, palette.textHi());
                    for (Label label : labels) label.render(ui);

                    if (selected.width() <= 0)
                        label("Reduce size to fit", panelX + 115, settingsY + 4, Typography.NOTE, palette.stateWarn());
                    settings.mouseMoved(mouseX, mouseY);
                    settings.render(ui);
                }
            }
            cursor.paint(dc, mx / scale, my / scale, false);
        } finally {
            try { Ui.endFrame(); }
            finally { com.club.compat.Mtx.pop(dc); }
        }
    }

    @Override public void renderBackground(DrawContext dc, int x, int y, float d) {}

    /** In-game instrumentation selects elements through the same editor state as the toolbar. */
    public void selectForHarness(String name) { canvas.selectByDisplayName(name); }

    //? if <1.21.9 {
    @Override public boolean mouseClicked(double mxMc, double myMc, int b) {
        return onMouseClicked(mxMc, myMc, b) || super.mouseClicked(mxMc, myMc, b);
    }
    @Override public boolean mouseReleased(double mxMc, double myMc, int b) {
        return onMouseReleased(mxMc, myMc, b) || super.mouseReleased(mxMc, myMc, b);
    }
    @Override public boolean mouseDragged(double mxMc, double myMc, int b, double dxMc, double dyMc) {
        return onMouseDragged(mxMc, myMc, b, dxMc, dyMc) || super.mouseDragged(mxMc, myMc, b, dxMc, dyMc);
    }
    @Override public boolean keyPressed(int k, int scan, int mods) {
        return onKeyPressed(k, scan, mods) || super.keyPressed(k, scan, mods);
    }
    //?} else {
    /*@Override public boolean mouseClicked(net.minecraft.client.gui.Click c, boolean doubled) {
        return onMouseClicked(c.x(), c.y(), c.button()) || super.mouseClicked(c, doubled);
    }
    @Override public boolean mouseReleased(net.minecraft.client.gui.Click c) {
        return onMouseReleased(c.x(), c.y(), c.button()) || super.mouseReleased(c);
    }
    @Override public boolean mouseDragged(net.minecraft.client.gui.Click c, double dxMc, double dyMc) {
        return onMouseDragged(c.x(), c.y(), c.button(), dxMc, dyMc) || super.mouseDragged(c, dxMc, dyMc);
    }
    @Override public boolean keyPressed(net.minecraft.client.input.KeyInput in) {
        // KeyInput.modifiers() is the same GLFW mask the old (key, scancode, mods) triple carried, so the
        // GLFW_MOD_* tests below read identically on both branches.
        return onKeyPressed(in.key(), in.scancode(), in.modifiers()) || super.keyPressed(in);
    }*/
    //?}

    private boolean overPanel(double x, double y) {
        return x >= panelX && x < panelX + panelW && y >= panelTop && y < panelTop + panelH;
    }

    private boolean onMouseClicked(double mx, double my, int button) {
        if (pressOwner != 0 || !Double.isFinite(mx) || !Double.isFinite(my)) return true;
        double x = mx / scale, y = my / scale;
        if (ClubConfig.readOnlyReason() != null) {
            if (x >= done.xLeft() && x <= done.xLeft() + done.width() && y >= done.yTop() && y <= done.yTop() + done.height()) close();
            return true;
        }
        if (confirmReset && !(x >= reset.xLeft() && x < reset.xLeft() + reset.width()
                && y >= reset.yTop() && y < reset.yTop() + reset.height())) cancelReset();
        if (button == 0) {
            checkpoint();
            focus.clickFocus(x, y);
        }
        if (overPanel(x, y)) {
            if (button != 0) return true;
            if (toolbar.mouseClicked(x, y, button)) pressOwner = 1;
            else if (settings.mouseClicked(x, y, button)) pressOwner = 2;
            return true;
        }
        if (canvas.mouseClicked(x, y, button)) { if (button == 0) pressOwner = 3; return true; }
        pressOwner = 0;
        return false;
    }

    private boolean onMouseReleased(double mx, double my, int button) {
        if (button != 0) return false;
        int owner = pressOwner;
        pressOwner = 0;
        return switch (owner) {
            case 1 -> toolbar.mouseReleased(mx / scale, my / scale, button);
            case 2 -> settings.mouseReleased(mx / scale, my / scale, button);
            case 3 -> canvas.mouseReleased(mx / scale, my / scale, button);
            default -> false;
        };
    }

    private boolean onMouseDragged(double mx, double my, int button, double dx, double dy) {
        if (button != 0 || !Double.isFinite(mx) || !Double.isFinite(my)) return false;
        double x = mx / scale, y = my / scale;
        return switch (pressOwner) {
            case 1 -> toolbar.mouseDragged(x, y, button, dx / scale, dy / scale);
            case 2 -> settings.mouseDragged(x, y, button, dx / scale, dy / scale);
            case 3 -> canvas.mouseDragged(x, y, button, dx / scale, dy / scale);
            default -> false;
        };
    }

    private boolean onKeyPressed(int key, int scan, int mods) {
        if (confirmReset && (focus.focused() != reset || (key != GLFW_KEY_ENTER && key != GLFW_KEY_SPACE))) {
            cancelReset();
            if (key == GLFW_KEY_ESCAPE) return true;
        }
        if (key == GLFW_KEY_ESCAPE) { finishInput(); close(); return true; }
        // A pressed slider owns the interaction until release, even if Tab or arrows arrive mid-drag.
        if (ClubConfig.readOnlyReason() != null || pressOwner != 0) return true;
        if (key == GLFW_KEY_TAB) {
            if ((mods & GLFW_MOD_SHIFT) == 0) focus.next(); else focus.previous();
            return true;
        }
        if (key == GLFW_KEY_Z && (mods & GLFW_MOD_CONTROL) != 0) {
            undoChange();
            return true;
        }
        checkpoint();
        if (focus.keyPressed(key, scan, mods)) return true;
        if ((focus.focused() instanceof Slider || focus.focused() instanceof Segmented)
                && (key == GLFW_KEY_UP || key == GLFW_KEY_DOWN)) return true;
        int dx = key == GLFW_KEY_LEFT ? -1 : key == GLFW_KEY_RIGHT ? 1 : 0;
        int dy = key == GLFW_KEY_UP ? -1 : key == GLFW_KEY_DOWN ? 1 : 0;
        if (dx == 0 && dy == 0 || canvas.dragging()) return false;
        HudElement selected = canvas.selected();
        if (selected == null && !overPanel(mouseX, mouseY)) selected = canvas.elementAt(mouseX, mouseY);
        if (selected == null || selected.width() <= 0) return false;
        int step = (mods & GLFW_MOD_SHIFT) != 0 ? HudCanvas.GRID_STEP : 1;
        int[] moved = canvas.keyNudge(selected, dx * step, dy * step, ui.time());
        if (moved[0] != 0 || moved[1] != 0) ClubConfig.save();
        return true;
    }

    private void setVisibility(HudElement element, boolean value) {
        var h = hud();
        switch (element.id) {
            case "effects" -> h.potions = value;
            case "target" -> h.target = value;
            case "armor" -> h.armor = value;
            case "sprint" -> h.sprint = value;
            case "info" -> h.info = value;
            case "hitDistance" -> {
                h.hitDistance = value;
                com.club.hud.HitDistanceTracker.clear();
            }
        }
    }

    private void setScale(HudElement element, float value) {
        var h = hud();
        switch (element.id) {
            case "effects" -> h.potionScale = value;
            case "target" -> h.targetScale = value;
            case "armor" -> h.armorScale = value;
            case "sprint" -> h.sprintScale = value;
            case "hitDistance" -> h.hitDistanceScale = value;
            case "info" -> h.infoScale = value;
        }
    }

    private void finishInput() {
        // Resize or close can interrupt a drag. Commit its slider and cancel any pressed button.
        if (pressOwner != 0) onMouseReleased(-1, -1, 0);
        canvas.finishDrag();
    }

    @Override public void removed() { cursor.release(); finishInput(); }
    @Override public void close() { if (client != null) client.setScreen(parent); }

    @Override public boolean shouldPause() { return false; }

    private static final class Pane extends Container {
        void add(Component c) { addChild(c); }
        void clear() { children.clear(); }
        @Override public Size measure(float w, float h) { return new Size(w, h); }
    }

    public double[] stylePoint(int index) {
        return new double[]{(appearance.xLeft() + appearance.width() * (index + .5) / 3) * scale,
                (appearance.yTop() + appearance.height() / 2) * scale};
    }

    public double[] tintPoint(int index) {
        if (tint == null || tint.width() == 0 || index < 0 || index >= 3) return null;
        return new double[]{(tint.xLeft() + tint.width() * (index + .5) / 3) * scale,
                (tint.yTop() + tint.height() / 2) * scale};
    }

    public double[] opacityPoint(float fraction) {
        if (opacityControl == null || opacityControl.width() == 0) return null;
        return new double[]{opacityControl.trackX(fraction) * scale,
                (opacityControl.yTop() + opacityControl.height() / 2) * scale};
    }

    private static final float SEG_H = 20f;

    /** Choose one layout or display mode. */
    private final class Segmented extends Component {
        private final String[] labels;
        private final java.util.function.IntConsumer onChange;
        private int index;
        private final Transition indicator;

        Segmented(String[] labels, int index, java.util.function.IntConsumer onChange) {
            this.labels = labels; this.index = index; this.onChange = onChange;
            indicator = new Transition(index, .21f, Curves.STANDARD);
        }

        @Override public Size measure(float aw, float ah) {
            var role = Typography.CONTROL;
            float m = 0;
            for (String l : labels) m = Math.max(m, Ui.text().width(Words.text(l), role.weight(), role.size()));
            return new Size(labels.length == 2 ? aw : Math.min(aw, labels.length * (m + 14)), SEG_H);
        }

        @Override public void render(UiContext ctx) {
            var r = ctx.renderer();
            var role = Typography.CONTROL;

            float segW = w / labels.length;
            int acc = ClubSurfaces.constellation()?ClubSurfaces.menuAccent():Tokens.accent().accent();
            indicator.target(index, ctx.time());
            float position = indicator.value(ctx.time());
            if (labels.length == 2) {
                DuoPaint.track(x, y, w, h, position);
                for (int i = 0; i < 2; i++)
                    DuoPaint.option(labels[i], x + (i + .5f) * segW, y + h/2, segW,
                            i == index ? Tokens.palette().textHi() : Tokens.palette().textMuted());
                if (isFocusVisible()) r.border(x, y, w, h, 5, .75f, acc);
                return;
            }
            r.roundedRect(x, y, w, h, 5, 0x80090B13);
            r.roundedRect(x + position * segW + 1, y + 1, segW - 2, h - 2, 4, 0x55FF90B6);
            if (isFocusVisible()) r.border(x, y, w, h, 5, .75f, acc);
            float lh = role.lineHeight();
            for (int i = 0; i < labels.length; i++)
                ctx.text().draw(Words.text(labels[i]), x + segW * i + segW / 2f, y + (h - lh) / 2f,
                        TextStyle.of(role.weight(), role.size(),
                                i == index ? Tokens.palette().textHi() : Tokens.palette().textMuted()).align(Align.CENTER));
        }

        @Override public boolean mouseClicked(double mx, double my, int b) {
            if (b != 0 || !contains(mx, my)) return false;
            int seg = Math.max(0, Math.min(labels.length - 1, (int) ((mx - x) / (w / labels.length))));
            select(seg);
            return true;
        }

        @Override public boolean keyPressed(int key, int scan, int mods) {
            if (key == GLFW_KEY_LEFT || key == GLFW_KEY_RIGHT) {
                select(Math.clamp(index + (key == GLFW_KEY_LEFT ? -1 : 1), 0, labels.length - 1));
                return true;
            }
            if (key == GLFW_KEY_SPACE || key == GLFW_KEY_ENTER) {
                select((index + 1) % labels.length);
                return true;
            }
            return false;
        }

        private void select(int next) {
            if (index == next) return;
            index = next;
            onChange.accept(next);
        }
    }
}
