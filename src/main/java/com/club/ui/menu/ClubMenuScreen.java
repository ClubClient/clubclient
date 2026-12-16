package com.club.ui.menu;

import com.club.ui.Words;

import com.club.ClubClient;
import com.club.compat.Kbd;
import com.club.compat.Mtx;
import com.club.config.ClubConfig;
import com.club.ui.Axis;
import com.club.ui.ClubCanvas;
import com.club.ui.ClubPointer;
import com.club.ui.Color;
import com.club.ui.IconGlyph;
import com.club.ui.motion.Curves;
import com.club.ui.Ui;
import com.club.ui.hud.HudEditorScreen;
import com.club.ui.menu.MenuCatalog.Filter;
import com.club.ui.menu.MenuCatalog.Layout;
import com.club.ui.menu.MenuContent.ActionSetting;
import com.club.ui.menu.MenuContent.Module;
import com.club.ui.text.Align;
import com.club.ui.text.TextStyle;
import com.club.ui.text.Weight;
import com.club.ui.theme.ClubSurfaces;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.util.InputUtil;
import net.minecraft.text.Text;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.Set;

import static com.club.ui.text.Weight.*;
import static org.lwjgl.glfw.GLFW.*;

/** The module overview. Controls share the live descriptors used by module key bindings. */
public final class ClubMenuScreen extends Screen {
    static final int FIELD = ClubSurfaces.FIELD, LINE = ClubSurfaces.EDGE, RULE = ClubSurfaces.RULE;
    static final int TEXT = 0xFFE9E5E9, MUTED = 0xFFB2AFBC, ACCENT = ClubSurfaces.MENU_ACCENT, HOVER = 0xFF50243D;
    static final int WARN = 0xFFF0C58C;
    static final float ROW = 24;
    private static final float FOOTER = 31, CATALOG_ROW = 31, COLUMN_GAP = 18;
    private final com.club.ui.component.UiContextImpl headerUi = new com.club.ui.component.UiContextImpl();
    private final ClubPointer cursor = new ClubPointer();
    private final MenuMotion motion = new MenuMotion();
    private static final long TRAVEL = 180_000_000L;
    private long enterAt, exitAt;
    private boolean closing;
    private static ClubMenuScreen departing;

    /** An outgoing menu is paint-only. Minecraft owns input from the first exit frame. */
    public static void paintDeparture(DrawContext context) {
        ClubMenuScreen old = departing;
        if (old == null) return;
        var mc = net.minecraft.client.MinecraftClient.getInstance();
        if (System.nanoTime() >= old.exitAt || mc.currentScreen != null || mc.world == null
                || mc.getOverlay() != null || mc.options.hudHidden) {
            departing = null;
            old.animations.closePreview();
            old.details.closeExample();
            return;
        }
        try {
            old.render(context, -1, -1, 0);
        } catch (RuntimeException error) {
            departing = null;
            old.animations.closePreview();
            old.details.closeExample();
            com.club.ClubMod.LOGGER.warn("[Club] Exit transition stopped", error);
        }
    }
    private float enterOffset;

    private final MenuSearch search = new MenuSearch(), particleSearch = new MenuSearch();
    private ClubConfig catalogConfig;
    private MenuCatalog catalog;
    private final MenuDetails details = new MenuDetails(() -> openHud("sprint"));
    private final MenuAnimations animations = new MenuAnimations();
    private final MenuList overview = new MenuList(), inspector = new MenuList();
    private final MenuCards cards = new MenuCards();
    private final MenuResult result = new MenuResult();
    private final Set<Integer> pressedKeys = new HashSet<>();
    private final Box[] filterBoxes = new Box[Filter.values().length];
    private Filter filter = Filter.ALL;
    private Module selected;
    private boolean particles, searchDrag, keyboardFocus, suppressSlash, dirty = true;
    private String focused;
    private Box frame, searchBox, backBox, exitBox, contextBox;
    private float padding, bodyTop, countY, footerY;
    private int resultCount, columns;
    private java.util.List<Module> visibleModules = java.util.List.of();
    private MenuList.Entry activeSlider;
    private float scale, canvasW;
    private boolean pointerMoved;
    private boolean returnByKeyboard;
    private float returnScroll;

    public ClubMenuScreen() { super(Text.literal("ClubClient")); }

    @Override protected void init() {
        if (closing) { dirty = true; return; }
        commitSlider();
        searchDrag = false;
        overview.releaseScrollbar();
        inspector.releaseScrollbar();
        ClubConfig cfg = ClubConfig.get();
        if (catalogConfig != cfg) {
            catalogConfig = cfg;
            catalog = new MenuCatalog(this::openParticles, this::openHud);
            if (selected != null) {
                String name = selected.name();
                selected = catalog.matching(Filter.ALL, name).stream()
                        .filter(module -> name.equals(module.name())).findFirst().orElse(null);
                details.select(selected);
            }
        }
        pressedKeys.clear();
        enter();
        if (departing != null) {
            long remaining = Math.max(0, departing.exitAt - System.nanoTime());
            departing.animations.closePreview();
            departing.details.closeExample();
            departing = null;
            if (remaining > 0) enterAt -= remaining;
        }
        if (matchesMenuKey(GLFW_KEY_RIGHT_SHIFT, 0, 0) && Kbd.pressed(GLFW_KEY_RIGHT_SHIFT))
            pressedKeys.add(GLFW_KEY_RIGHT_SHIFT);
        dirty = true;
        layout();
    }

    private void openHud(String id) { client.setScreen(new HudEditorScreen(this, id)); }

    private void openParticles() {
        returnByKeyboard = keyboardFocus;
        enter();
        returnScroll = overview.scrollOffset();
        particles = true;
        selected = null;
        details.select(null);
        focused = keyboardFocus ? "search" : null;
        particleSearch.clear();
        details.resetParticleGroup();
        overview.resetScroll();
        inspector.resetScroll();
        dirty = true;
    }

    private void showDetails(Module module) {
        if (selected == module) { goBack(); return; }
        returnByKeyboard = keyboardFocus;
        enter();
        if (catalogue()) {
            returnScroll = overview.scrollOffset();
            // Cancel pending wheel travel before attaching the inspector to this row.
            overview.restoreScroll(returnScroll);
        }
        selected = module;
        details.select(module);
        var match = search.value().isBlank() ? null : MenuCatalog.matchedSetting(module, search.value());
        if (match != null) details.prepareMatch(match.target());
        if (animationSelected()) animations.open();
        inspector.resetScroll();
        dirty = true;
        layout();
        if (keyboardFocus) focused = inspector.firstTarget();
        if (match != null) {
            String target = match.target();
            if (inspector.entry(target) == null && inspector.entry(target + "/0") != null) target += "/0";
            if (inspector.canActivate(target)) {
                focused = target;
                keyboardFocus = true;
                inspector.reveal(target);
            }
        }
    }

    private void goBack() {
        boolean local = popover();
        enter();
        if (local) enterOffset = 0;
        commitSlider();
        searchDrag = false;
        if (animationSelected()) animations.closePreview();
        if (selected != null && !"Background FPS".equals(selected.name())) ClubConfig.save();
        String previous = particles ? MenuCatalog.PARTICLES : selected != null ? selected.name() : null;
        particles = false;
        selected = null;
        details.select(null);
        keyboardFocus &= returnByKeyboard;
        focused = previous != null ? nameId(previous) : null;
        overview.restoreScroll(returnScroll);
        dirty = true;
    }

    private MenuSearch field() { return particles ? particleSearch : search; }

    private void enter() {
        inspector.motion.reset();
        enterAt = System.nanoTime();
        enterOffset = 1;
    }

    // One timeline in both directions. Reversing mid-entry retraces only the visible part.
    static float travel(float progress) { return 1f - Curves.DECELERATE.apply(progress); }

    @Override public void close() {
        if (closing) return;
        long now = System.nanoTime();
        long visible = enterOffset == 0 || popover() ? TRAVEL : Math.clamp(now - enterAt, 0L, TRAVEL);
        exitAt = now + visible;
        closing = true;
        pointerMoved = false;
        commitSlider();
        details.releaseTest();
        departing = this;
        super.close();
    }

    private void animateEntry() {
        if (!closing && enterOffset == 0) return;
        long now = System.nanoTime();
        float progress = (closing ? exitAt - now : now - enterAt) / (float) TRAVEL;
        float offset = travel(progress);
        if (offset != enterOffset) {
            enterOffset = offset;
            dirty = true;
        }
    }
    private boolean catalogue() { return selected == null && !particles; }
    private boolean animationSelected() { return selected != null && MenuCatalog.ANIMATIONS.equals(selected.name()); }
    private boolean horizon() { return selected != null && "No Hurt Cam".equals(selected.name()); }
    private boolean popover() { return selected != null && MenuCatalog.layout(selected) == Layout.POPOVER; }
    private boolean catalogVisible() { return catalogue() || popover(); }


    private void selectFilter(Filter next) {
        if (filter == next) return;

        // Animate the indicator and icons only. Rows stay at their final hit positions.
        cards.changedCategory();
        filter = next;
        overview.resetScroll();
        dirty = true;
    }

    private void layout() {
        if (!dirty) return;
        dirty = false;
        float actualW = ClubCanvas.width(client);
        scale = ClubCanvas.scale(client) * Math.min(1, actualW / (animationSelected() ? 513 : 300));
        float boost = Math.clamp(610f / Math.max(1, client.getWindow().getFramebufferHeight()), 1f, 1.24f);
        scale *= Math.min(boost, Math.max(1f, width / (scale * 620)));
        float availableW = width / scale, availableH = height / scale;
        float travel = popover() && !closing ? 0 : enterOffset;
        scale *= 1 - .055f * travel;
        canvasW = width / scale;
        float canvasH = height / scale;
        boolean catalogVisible = catalogVisible();
        float w = Math.min(catalogVisible || animationSelected() ? 560 : 548, availableW * .90f);
        float detailHeight = particles || w < 390 ? 360 : switch (selected != null ? selected.name() : "") {
            case "Hands" -> 374;
            case "Screen Stretch" -> 343;
            case "Armor" -> 254;
            case "Hitboxes" -> 324;
            case "Zoom" -> 298;
            default -> 340;
        };
        float h = Math.min(catalogVisible ? 365 : animationSelected() ? 374 : detailHeight, availableH * .86f);
        if (horizon()) { w = Math.min(w, 328); h = Math.min(h, 239); }
        float rise = 14 * travel;
        frame = new Box((canvasW - w) / 2, canvasH * .485f - h / 2 + rise, w, h);
        padding = w < 336 ? 12 : 16;
        float left = frame.x + padding, right = frame.right() - padding;
        float inner = right - left;
        backBox = new Box(left, frame.y + 7, 85, 19);
        boolean needsFooter = catalogVisible || animationSelected() || ClubConfig.saveWarning() != null;
        footerY = frame.bottom() - (needsFooter ? FOOTER : 10);
        exitBox = new Box(right - 96, frame.bottom() - FOOTER + 3, 96, FOOTER - 6);
        contextBox = null;

        if (catalogVisible) {
            inspector.clear();
            float searchW = Math.min(150, inner * .49f);
            boolean stacked = inner < 274;
            searchBox = new Box(stacked ? left : right - searchW, frame.y + (stacked ? 38 : 14), stacked ? inner : searchW, 20);
            layoutFilters(left, right, stacked ? searchBox.bottom() + 7 : frame.y + 41);
            float rowsHeight = Math.max(CATALOG_ROW, (float) Math.floor((footerY - bodyTop - 16) / CATALOG_ROW) * CATALOG_ROW);
            overview.begin(new Box(left + 7, bodyTop + 7, inner - 21, rowsHeight), true);
            buildOverview();
            if (popover()) layoutPopover();
            return;
        }

        if (animationSelected()) {
            overview.clear();
            searchBox = null;
            animations.layout(inspector, frame, selected, exitBox.cy());
            return;
        }
        bodyTop = frame.y + 61;
        searchBox = particles ? new Box(right - Math.min(145, inner * .52f), frame.y + 32, Math.min(145, inner * .52f), 20) : null;
        if (horizon()) {
            overview.clear();
            inspector.begin(new Box(left, frame.y + 32, inner, h - 40));
            details.buildHorizon(inspector);
        } else if (particles) {
            float rail = Math.min(143, inner * .30f);
            overview.begin(new Box(left + 6, bodyTop + 4, rail - 12, footerY - bodyTop - 15));
            inspector.begin(new Box(left + rail + 8, bodyTop + 5, inner - rail - 19, footerY - bodyTop - 16));
            details.buildParticles(overview, inspector, particleSearch.value(), inspector::resetScroll, this::clearSearch);
            overview.finish();
        } else {
            overview.clear();
            inspector.begin(new Box(left + 6, bodyTop + 5, inner - 17, footerY - bodyTop - 12));
            details.build(inspector, false);
        }
        inspector.finish();
    }

    private void layoutPopover() {
        Box anchor = overview.visibleBox(nameId(selected.name()));
        if (anchor == null) {
            overview.reveal(nameId(selected.name()));
            anchor = overview.visibleBox(nameId(selected.name()));
        }
        if (anchor == null) return;
        Box well = new Box(frame.x + padding + 4, bodyTop + 3, frame.w - 2 * padding - 8,
                footerY - bodyTop - 7);
        contextBox = MenuGeometry.settings(well, anchor, details.popoverHeight(), 250);
        inspector.begin(new Box(contextBox.x + 9, contextBox.y + 28, contextBox.w - 21, contextBox.h - 34));
        details.build(inspector, true);
        inspector.finish();
    }

    private void layoutFilters(float left, float right, float y) {
        float x = left;
        for (Filter tab : Filter.values()) {
            float w = Ui.text().width(Words.text(tab.label), MEDIUM, 9.5f) + 15;
            if (x + w > right - 64 && x > left) { x = left; y += 20; }
            filterBoxes[tab.ordinal()] = new Box(x, y, w, 18);
            x += w + 3;
        }
        countY = y + 9;
        bodyTop = y + 25;
    }

    private void buildOverview() {
        Box area = overview.bounds();
        columns = area.w >= 405 ? 2 : 1;
        float w = (area.w - COLUMN_GAP * (columns - 1)) / columns;
        var matches = catalog.matching(filter, search.value());
        visibleModules = matches;
        resultCount = matches.size();
        float y = area.y;
        for (int i = 0; i < matches.size(); i += columns) {

            for (int column = 0; column < columns && i + column < matches.size(); column++) {
                Module module = matches.get(i + column);
                Box row = new Box(area.x + column * (w + COLUMN_GAP), y, w, CATALOG_ROW);
                var match = search.value().isBlank() ? null : MenuCatalog.matchedSetting(module, search.value());
                String caption = match == null ? null : match.caption();
                String outside = search.value().isBlank() ? null : catalog.otherCategory(module, filter);
                if (outside != null) caption = Words.text(outside) + " · " + Words.text(caption == null ? MenuCatalog.summary(module) : caption);
                cards.add(overview, module, i / columns, row, caption, module == selected, () -> activateModule(module));
                if (matches.size() == 1 && columns == 2 && !search.value().isBlank()) {
                    result.build(overview, module, row, selected == module, () -> activateModule(module));
                }

            }
            y += CATALOG_ROW;

        }
        if (matches.isEmpty()) {
            float middle = area.cy();
            overview.add(null, new Box(area.x, middle - 43, area.w, 44), (b, hover, focus) -> {
                if (IconGlyph.available()) IconGlyph.SEARCH.draw(headerUi, b.cx() - 8, b.y(), 16, ACCENT);
                center("No matches", b.cx(), b.y() + 28, SEMIBOLD, 12, TEXT);
                center("Try a module name or setting", b.cx(), b.y() + 44, REGULAR, 9.5f, MUTED);
            }, null);
            overview.add("catalog/show-all", new Box(area.cx() - 54, middle + 14, 108, 22), (b, hover, focus) -> {
                Ui.renderer().roundedRect(b.x(), b.y(), b.w(), b.h(), 5, hover ? 0xFF815166 : 0xFF60394D);
                center("Show all modules", b.cx(), b.cy(), MEDIUM, 9.5f, TEXT);
            }, () -> { filter = Filter.ALL; clearSearch(); });
        }
        overview.finishRows(CATALOG_ROW, y);
    }

    private void activateModule(Module module) {
        if (MenuCatalog.direct(module) && module.settings().size() == 1
                && module.settings().getFirst() instanceof ActionSetting action) {
            action.action().run();
        } else {
            showDetails(module);
        }
    }

    @Override public void render(DrawContext context, int mouseX, int mouseY, float delta) {
        animateEntry();
        layout();
        Mtx.push(context);
        Mtx.scale(context, scale);
        Ui.beginFrame(context, scale);
        try {
            motion.begin();
            float px = mouseX / scale, py = mouseY / scale;
            var renderer = Ui.renderer();
            boolean fade = (catalogue() || closing) && enterOffset > 0;
            if (fade) renderer.pushOpacity(1 - enterOffset);
            try {
                paint(context, pointerMoved && !keyboardFocus ? px : -1, pointerMoved && !keyboardFocus ? py : -1);
            } finally {
                if (fade) renderer.popOpacity();
            }
            if (!closing) cursor.paint(context, px, py, !popover() && searchBox != null && searchBox.contains(px, py)
                    && (field().value().isEmpty() || !MenuSearch.clearBox(searchBox).contains(px, py)));
        } finally {
            Ui.endFrame();
            Mtx.pop(context);
            Ui.beginFrame(context);
        }
    }

    @Override public void renderBackground(DrawContext context, int mouseX, int mouseY, float delta) {}

    private void paint(DrawContext context, float mouseX, float mouseY) {
        var r = Ui.renderer();
        float dim = (popover()) && !closing ? 1 : 1 - enterOffset;
        r.gradient(0, 0, canvasW + 2, height / scale + 2, 0, Color.scaleAlpha(0x2E17131D, dim),
                Color.scaleAlpha(0x4A17131D, dim), Axis.VERTICAL);
        ClubSurfaces.panel(r, frame.x, frame.y, frame.w, frame.h, 8, true);
        float left = frame.x + padding, right = frame.right() - padding;
        String focus = keyboardFocus ? focused : null;

        if (catalogVisible()) {
            float wordX = left, titleY = frame.y + 25;
            if (IconGlyph.available()) {
                IconGlyph.LOGO.draw(headerUi, wordX, titleY - 11, 22, Color.scaleAlpha(ACCENT, r.currentOpacity()));
                wordX += 27;
            }
            text("Club", wordX, titleY, SEMIBOLD, 17.5f, TEXT);
            text("Client", wordX + Ui.text().width("Club", SEMIBOLD, 17.5f), titleY, SEMIBOLD, 17.5f, ACCENT);
            Box current = filterBoxes[filter.ordinal()];
            float indicator = motion.position("filterX", current.x - left);
            float baseline = motion.position("filterY", current.bottom() - frame.y);
            float length = motion.position("filterWidth", current.w - 14);
            r.roundedRect(left + indicator, frame.y + baseline - 18, length + 14, 18, 4, ClubSurfaces.MENU_SELECTED);
            for (Filter tab : Filter.values()) paintFilter(tab, popover() ? -1 : mouseX, popover() ? -1 : mouseY);
            r.roundedRect(left + indicator + 7, frame.y + baseline - 1.3f, length, 1.8f, .9f, ACCENT);
            String zoomKey = com.club.modules.binds.HoldKeys.label("Zoom");
            String caption = search.value().isBlank() ? Words.text("Zoom") + " · " + (zoomKey == null ? "—" : zoomKey)
                    : Words.ru() ? "Найдено " + resultCount : resultCount + (resultCount == 1 ? " match" : " matches");
            right(fit(caption, REGULAR, 8.5f, 62), right - 1, countY, REGULAR, 8.5f, MUTED);
            float wellHeight = overview.bounds().h + 14;
            r.roundedRect(left, bodyTop, right - left, wellHeight, 6, 0xDF10111B);
            r.border(left, bodyTop, right - left, wellHeight, 6, .7f, 0xAA625167);
            float px = popover() ? -1 : mouseX, py = popover() ? -1 : mouseY;
            if (columns == 2 && resultCount > 1 && !popover()) {
                r.rect(overview.bounds().cx(), bodyTop + 10, .55f, wellHeight - 20, 0x99605469);
            }
            cards.beginPaint();
            com.club.hud.PixelIcons.set(context);
            overview.paint(px, py, focus);
        } else if (animationSelected()) {
            animations.paint(context, frame);
            inspector.paint(mouseX, mouseY, focus);
            paintBack(mouseX, mouseY);
        } else {
            paintBack(mouseX, mouseY);
            String title = particles ? "Particles" : MenuCatalog.label(selected);
            if (horizon()) {
                text(title, left + 2, frame.y + 46, SEMIBOLD, 17, TEXT);
                inspector.paint(mouseX, mouseY, focus);
                String warning = ClubConfig.saveWarning();
                if (warning != null) right(fit(warning, REGULAR, 8, right - backBox.right() - 3),
                        right, backBox.cy(), REGULAR, 8, WARN);
                return;
            }
            float titleWidth = particles ? searchBox.x - left - 12 : right - left;
            text(fit(title, SEMIBOLD, 16.5f, titleWidth), left + 2, frame.y + 42, SEMIBOLD, 16.5f, TEXT);
            ClubSurfaces.well(r, left, bodyTop, right - left, footerY - bodyTop - 6, 6);
            if (particles) {
                r.rect(overview.bounds().right() + 6, bodyTop + 4, .55f, footerY - bodyTop - 15, RULE);
                overview.paint(mouseX, mouseY, focus);
            }
            inspector.paint(mouseX, mouseY, focus);
            if (!particles) details.paintItemExample(context, inspector, scale);
        }
        if (searchBox != null) field().paint(searchBox, particles ? "Find particle" : "Search modules",
                !popover() && "search".equals(focused), !popover() && searchBox.contains(mouseX, mouseY), motion);

        if (catalogVisible() || animationSelected() || ClubConfig.saveWarning() != null)
            r.rect(left, footerY, right - left, .75f, RULE);
        if (catalogue()) paintExit(mouseX, mouseY);
        String readOnly = ClubConfig.saveWarning();
        if (readOnly == null && catalogue() && resultCount > 0) {
            int first = Math.round(overview.scrollOffset() / CATALOG_ROW) * columns;
            int last = Math.min(resultCount, first + Math.round(overview.bounds().h / CATALOG_ROW) * columns);
            text((first + 1) + "–" + last + (Words.ru() ? " из " : " of ") + resultCount, left, exitBox.cy(), REGULAR, 8.8f, MUTED);
            String hints = "search".equals(focused) ? "Enter   Select result"
                    : focused == null ? "Tab   Navigate     /   Search"
                    : focused.startsWith("toggle/") ? "Space / Enter   Toggle"
                    : !focused.startsWith("name/") ? "Enter   Select"
                    : overview.entry(toggleId(focused.substring(5))) == null ? "Space / Enter   Open"
                    : "Arrows   Navigate     Space   Toggle     Enter   Open";
            float room = exitBox.x - left - 72;
            if (room >= Ui.text().width(Words.text(hints), REGULAR, 8.6f))
                right(hints, exitBox.x - 10, exitBox.cy(), REGULAR, 8.6f, MUTED);
        }
        if (readOnly != null && !animationSelected())
            text(fit(readOnly, REGULAR, 10.75f, exitBox.x - left - 7), left, exitBox.cy(), REGULAR, 10.75f, WARN);
        if (contextBox != null) {
            float reveal = closing ? 1 : 1 - enterOffset;
            r.roundedRect(frame.x, frame.y, frame.w, frame.h, 8,
                    Color.scaleAlpha(resultCount == 1 ? 0x18201620 : 0x48201620, reveal));
            paintExit(mouseX, mouseY);
            if (readOnly == null && exitBox.x - left > 126) {
                String hint = details.capturing() ? "Esc   Cancel key assignment" : "Tab   Next control";
                text(hint, left, exitBox.cy(), REGULAR, 8.8f, MUTED);
            }
            // Fade only the card. Neither its controls nor the underlying list move.
            r.pushOpacity(.28f + .72f * reveal);
            try {
                paintSettings(context, mouseX, mouseY, focus);
            } finally {
                r.popOpacity();
            }
        }
    }

    private void paintSettings(DrawContext context, float mouseX, float mouseY, String focus) {
        var r = Ui.renderer();
        ClubSurfaces.panel(r, contextBox.x, contextBox.y, contextBox.w, contextBox.h, 7, true);
        boolean icon = IconGlyph.available();
        if (icon) selected.icon().draw(headerUi, contextBox.x+12, contextBox.y+8, 14,
                Color.scaleAlpha(ACCENT, r.currentOpacity()));
        float titleX = contextBox.x + (icon ? 31 : 11);
        text(fit(MenuCatalog.label(selected), SEMIBOLD, 12, popupClose().x - titleX - 3),
                titleX, contextBox.y + 15, SEMIBOLD, 12, TEXT);
        Box close = popupClose();
        boolean closeFocus = "popup/close".equals(focus);
        float hot = motion.hover("popup/close", closeFocus || close.contains(mouseX, mouseY));
        r.roundedRect(close.cx() - 8, close.cy() - 8, 16, 16, 4, Color.lerp(0x16FFDBE7, HOVER, hot));
        if (closeFocus) r.border(close.x, close.y, close.w, close.h, 5, .8f, ACCENT);
        int ink = Color.lerp(MUTED, TEXT, hot);
        r.line(close.cx()-3, close.cy()-3, close.cx()+3, close.cy()+3, .95f, ink);
        r.line(close.cx()-3, close.cy()+3, close.cx()+3, close.cy()-3, .95f, ink);
        r.rect(contextBox.x+12, contextBox.y+28, contextBox.w-24, .6f, 0x456F5464);
        inspector.paint(mouseX, mouseY, focus);
        details.paintItemExample(context, inspector, scale);
    }

    private void paintBack(float mouseX, float mouseY) {
        button(backBox, "Modules · Esc", "back", mouseX, mouseY);
        chevronBack(backBox.x + 7, backBox.cy(), MUTED);
    }

    private Box popupClose() { return new Box(contextBox.right() - 28, contextBox.y() + 4, 22, 22); }

    private void paintFilter(Filter filter, float mouseX, float mouseY) {
        Box b = filterBoxes[filter.ordinal()];
        var r = Ui.renderer();
        boolean focus = keyboardFocus && filterId(filter).equals(focused);
        float hot = motion.hover(filterId(filter), b.contains(mouseX, mouseY));
        if (hot > 0) r.roundedRect(b.x, b.y, b.w, b.h, 4, Color.scaleAlpha(0x17FFD0E4, hot));
        if (focus) r.border(b.x, b.y, b.w, b.h, 4, 1, ACCENT);
        center(filter.label, b.cx(), b.cy(), MEDIUM, 9.5f, filter == this.filter ? TEXT : Color.lerp(MUTED, TEXT, hot));
    }

    private void paintExit(float mouseX, float mouseY) {
        String action = catalogue() ? ("search".equals(focused) ? "Exit search" : "Back to game") : details.capturing() ? "Cancel" : "Modules";
        float textWidth = Ui.text().width(Words.text(action), MEDIUM, 9.5f);
        Box key = new Box(exitBox.right() - textWidth - 30, exitBox.cy() - 7, 23, 14);
        boolean hot = exitBox.contains(mouseX, mouseY);
        var r = Ui.renderer();
        r.roundedRect(key.x, key.y, key.w, key.h, 5, hot ? HOVER : 0xFF322A2F);
        r.border(key.x, key.y, key.w, key.h, 5, .55f, RULE);
        if (keyboardFocus && "exit".equals(focused))
            r.border(exitBox.x, exitBox.y, exitBox.w, exitBox.h, 6, .75f, ACCENT);
        center("Esc", key.cx(), key.cy(), MEDIUM, 8.8f, TEXT);
        text(action, key.right() + 6, key.cy(), MEDIUM, 9.5f, hot ? ACCENT : TEXT);
    }

    private void button(Box b, String title, String id, float mx, float my) {
        boolean hover = b.contains(mx, my), focus = keyboardFocus && id.equals(focused);
        if (focus) Ui.renderer().border(b.x, b.y, b.w, b.h, 5, 1, ACCENT);
        center(title, b.cx() + 4, b.cy(), MEDIUM, 9.5f, hover || focus ? ACCENT : TEXT);
    }

    static void state(Box b, String label, boolean on) {
        var chip = new Box(b.right() - 42, b.cy() - 9, 33, 18);
        var r = Ui.renderer();
        r.roundedRect(chip.x, chip.y, chip.w, chip.h, 5, on ? ClubSurfaces.SELECTED : FIELD);
        if (!on) r.border(chip.x, chip.y, chip.w, chip.h, 5, .6f, RULE);
        center(label, chip.cx(), chip.cy(), MEDIUM, 11, on ? TEXT : MUTED);
    }

    static void chevron(float x, float y, int c) {
        Ui.renderer().line(x - 2, y - 3, x + 1, y, 1, c);
        Ui.renderer().line(x + 1, y, x - 2, y + 3, 1, c);
    }

    static void checkMark(float x, float y, int color) {
        Ui.renderer().line(x - 3, y, x - 1, y + 2, .8f, color);
        Ui.renderer().line(x - 1, y + 2, x + 2, y - 2, .8f, color);
    }

    private static void chevronBack(float x, float y, int color) {
        Ui.renderer().line(x + 2, y - 3, x - 1, y, 1, color);
        Ui.renderer().line(x - 1, y, x + 2, y + 3, 1, color);
    }

    static String fit(String value, Weight weight, float size, float width) {
        value = Words.text(value);
        if (width <= 0) return "";
        if (Ui.text().width(value, weight, size) <= width) return value;
        int end = value.length();
        while (end > 0) {
            end = value.offsetByCodePoints(end, -1);
            String candidate = value.substring(0, end) + "…";
            if (Ui.text().width(candidate, weight, size) <= width) return candidate;
        }
        return "";
    }

    static void text(String s, float x, float cy, Weight weight, float size, int color) {
        draw(s, x, cy, weight, size, color, Align.LEFT);
    }

    static void center(String s, float x, float cy, Weight weight, float size, int color) {
        draw(s, x, cy, weight, size, color, Align.CENTER);
    }

    static void right(String s, float x, float cy, Weight weight, float size, int color) {
        draw(s, x, cy, weight, size, color, Align.RIGHT);
    }

    private static void draw(String s, float x, float cy, Weight weight, float size, int color, Align align) {
        drawLiteral(Words.text(s), x, cy, weight, size, color, align);
    }

    static void drawLiteral(String s, float x, float cy, Weight weight, float size, int color, Align align) {
        float top = cy - Ui.text().lineHeight(weight, size) / 2;
        Ui.text().draw(s, x, top, TextStyle.of(weight, size, Color.scaleAlpha(color, Ui.renderer().currentOpacity())).align(align));
    }

    private boolean click(double mouseX, double mouseY, int button) {
        if (closing) return true;
        layout();
        pointerMoved = true;
        double x = mouseX / scale, y = mouseY / scale;
        keyboardFocus = false;
        if (popover() && (contextBox == null || !contextBox.contains(x, y))) {
            if (button == 0 && exitBox.contains(x, y) && details.capturing()) {
                details.cancelBinding();
                dirty = true;
            } else goBack();
            return true;
        }
        if (button == 0) {
            if (popover() && popupClose().contains(x, y)) { goBack(); return true; }
            if (catalogue() && exitBox.contains(x, y)) { exit(); return true; }
            if (!catalogVisible() && backBox.contains(x, y)) { goBack(); return true; }
            if (!popover() && searchBox != null && searchBox.contains(x, y)) {
                details.cancelBinding();
                focused = "search";
                if (!field().value().isEmpty() && MenuSearch.clearBox(searchBox).contains(x, y)) {
                    clearSearch();
                    return true;
                }
                field().click(searchBox, x, shiftDown());
                searchDrag = true;
                return true;
            }
            if (catalogVisible() && !popover()) for (Filter tab : Filter.values()) {
                if (!filterBoxes[tab.ordinal()].contains(x, y)) continue;
                selectFilter(tab);
                focused = null;
                return true;
            }
        }
        focused = null;
        if (button == 0 && (inspector.pressScrollbar(x, y) || !popover() && overview.pressScrollbar(x, y))) return true;
        var hit = inspector.at(x, y);
        if (hit == null && !popover()) hit = overview.at(x, y);
        if (details.capturing() && (hit == null || !hit.id().equals("details/key"))) {
            details.cancelBinding();
            dirty = true;
        }
        boolean opensSettings = button == 1 && hit != null && hit.id().startsWith("name/");
        if (hit != null && (button == 0 || opensSettings)) {
            if (hit.drag() != null) {
                activeSlider = hit;
                moveSlider(x);
            } else hit.action().run();
            dirty = true;
            return true;
        }
        return true;
    }

    private boolean drag(double mx, double my, int button) {
        if (closing) return true;
        if (button != 0) return false;
        if (overview.dragScrollbar(my / scale) || inspector.dragScrollbar(my / scale)) return true;
        if (searchDrag) {
            field().drag(searchBox, mx / scale);
            return true;
        }
        if (activeSlider == null) return false;
        moveSlider(mx / scale);
        return true;
    }

    private void moveSlider(double x) {
        Box b = activeSlider.box();
        activeSlider.drag().accept((float) x - b.x);
    }

    private boolean release(int button) {
        if (closing) return true;
        if (button != 0) return false;
        searchDrag = false;
        details.releaseTest();
        if (overview.releaseScrollbar() || inspector.releaseScrollbar()) return true;
        if (activeSlider == null) return false;
        commitSlider();
        return true;
    }

    private void commitSlider() {
        if (activeSlider == null) return;
        if (activeSlider.id().startsWith("setting/")) ClubConfig.save();
        activeSlider = null;
    }

    private void exit() {
        if (catalogue() && "search".equals(focused)) { focused = null; keyboardFocus = false; }
        else if (catalogue()) close();
        else goBack();
    }

    private boolean press(int key, int scan, int mods) {
        if (closing) return true;
        layout();
        boolean repeat = !pressedKeys.add(key);
        if (details.capturing()) {
            if (!repeat) {
                details.capture(key, matchesMenuKey(key, scan, mods), inputKey(key, scan, mods));
                dirty = true;
            }
            return true;
        }
        if (matchesMenuKey(key, scan, mods) && (key >= GLFW_KEY_F1 || !"search".equals(focused))) {
            if (!repeat) {
                ClubClient.consumeMenuKeyPress();
                close();
            }
            return true;
        }
        if (key == GLFW_KEY_ESCAPE) {
            if (repeat) return true;
            if ("search".equals(focused)) { focused = null; keyboardFocus = false; return true; }
            String dismissed = details.dismissChoice();
            if (dismissed != null) {
                if (keyboardFocus) focused = dismissed;
                dirty = true;
                revealFocus();
            }
            else exit();
            return true;
        }
        if (key == GLFW_KEY_TAB) {
            if (!repeat) cycle((mods & GLFW_MOD_SHIFT) != 0 ? -1 : 1);
            return true;
        }
        if (key == GLFW_KEY_SLASH && !popover() && !"search".equals(focused) && searchBox != null) {
            focused = "search";
            keyboardFocus = true;
            suppressSlash = true;
            return true;
        }
        if ("search".equals(focused)) {
            if ((key == GLFW_KEY_ENTER || key == GLFW_KEY_KP_ENTER || key == GLFW_KEY_DOWN) && !repeat) {
                String first = (particles ? inspector : overview).firstTarget();
                if (first != null) {
                    focused = first;
                    keyboardFocus = true;
                    revealFocus();
                }
                return true;
            }
            String before = field().value();
            boolean handled = field().key(key, mods, client.keyboard);
            if (!before.equals(field().value())) changedQuery();
            return handled;
        }
        if (focused == null) return false;
        boolean activate = key == GLFW_KEY_ENTER || key == GLFW_KEY_KP_ENTER || key == GLFW_KEY_SPACE;
        if (activate && repeat) return true;
        if (activate && focused.equals("back")) { goBack(); return true; }
        if (activate && focused.equals("popup/close")) { goBack(); return true; }
        if (activate && focused.equals("exit")) { exit(); return true; }
        layout();
        if (catalogVisible() && !popover() && activate) for (Filter tab : Filter.values()) {
            if (!filterId(tab).equals(focused)) continue;
            selectFilter(tab);
            return true;
        }
        var entry = focusedEntry();
        if (catalogue() && (focused.startsWith("name/") || focused.startsWith("toggle/"))) {
            if (key == GLFW_KEY_SPACE && focused.startsWith("name/")) {
                var toggle = overview.entry(toggleId(focused.substring(5)));
                if (toggle != null && toggle.action() != null) { toggle.action().run(); dirty = true; }
                else if (entry != null && entry.action() != null) entry.action().run();
                return true;
            }
            if (key == GLFW_KEY_UP || key == GLFW_KEY_DOWN || key == GLFW_KEY_LEFT || key == GLFW_KEY_RIGHT) {
                moveInGrid(key);
                return true;
            }
        }
        if ((key == GLFW_KEY_LEFT || key == GLFW_KEY_RIGHT) && entry != null && entry.step() != null) {
            entry.step().accept(key == GLFW_KEY_RIGHT ? 1 : -1);
            dirty = true;
            return true;
        }
        if ((key == GLFW_KEY_HOME || key == GLFW_KEY_END) && entry != null && entry.drag() != null) {
            entry.drag().accept(key == GLFW_KEY_HOME ? 0f : entry.box().w());
            if (entry.id().startsWith("setting/")) ClubConfig.save();
            dirty = true;
            return true;
        }
        if (key == GLFW_KEY_DOWN || key == GLFW_KEY_UP) {
            cycle(key == GLFW_KEY_DOWN ? 1 : -1);
            return true;
        }
        if (activate && entry != null && entry.action() != null) {
            entry.action().run();
            dirty = true;
            if (!catalogVisible() || !entry.id().startsWith("name/")) revealFocus();
            return true;
        }
        return false;
    }

    private void moveInGrid(int key) {
        String name = focused.substring(focused.indexOf('/') + 1);
        for (int i = 0; i < visibleModules.size(); i++) {
            if (!visibleModules.get(i).name().equals(name)) continue;
            int next = switch (key) {
                case GLFW_KEY_DOWN -> i + columns;
                case GLFW_KEY_UP -> i - columns;
                case GLFW_KEY_LEFT -> i % columns == 0 ? i : i - 1;
                default -> i % columns == columns - 1 ? i : i + 1;
            };
            if (next < 0) focused = "search";
            else if (next < visibleModules.size()) focused = nameId(visibleModules.get(next).name());
            keyboardFocus = true;
            revealFocus();
            return;
        }
    }

    private MenuList.Entry focusedEntry() {
        var hit = inspector.entry(focused);
        return hit != null || popover() ? hit : overview.entry(focused);
    }

    private void cycle(int direction) {
        layout();
        var ids = new ArrayList<String>();
        if (!popover() && searchBox != null) ids.add("search");
        if (!catalogVisible()) ids.add("back");
        if (catalogVisible() && !popover() && search.value().isBlank()) addFilters(ids);
        if (!popover()) overview.targets(ids);
        inspector.targets(ids);
        if (catalogVisible() && !popover() && !search.value().isBlank()) addFilters(ids);
        if (popover()) ids.add("popup/close");
        else if (catalogVisible()) {
            ids.add("exit");
        }
        if (ids.isEmpty()) return;
        int current = ids.indexOf(focused);
        focused = ids.get(current < 0 ? (direction > 0 ? 0 : ids.size() - 1)
                : Math.floorMod(current + direction, ids.size()));
        keyboardFocus = true;
        revealFocus();
    }

    private void revealFocus() {
        layout();
        if (inspector.entry(focused) != null) inspector.reveal(focused);
        else if (!popover()) overview.reveal(focused);
    }

    private static void addFilters(ArrayList<String> ids) {
        for (Filter tab : Filter.values()) ids.add(filterId(tab));
    }

    private void changedQuery() {
        if (particles) inspector.resetScroll();
        else {

            overview.resetScroll();
        }
        dirty = true;
    }

    private void clearSearch() {
        field().clear();
        focused = "search";
        changedQuery();
    }

    private boolean type(String s) {
        if (closing) return true;
        if (suppressSlash) {
            suppressSlash = false;
            if (s.equals("/")) return true;
        }
        if (details.capturing()) return true;
        if (!"search".equals(focused)) return false;
        if (field().typed(s)) changedQuery();
        return true;
    }

    private boolean releasedKey(int key) {
        pressedKeys.remove(key);
        if (key == GLFW_KEY_SLASH) suppressSlash = false;
        if (key == GLFW_KEY_SPACE || key == GLFW_KEY_ENTER || key == GLFW_KEY_KP_ENTER) details.releaseTest();
        return false;
    }

    @Override public boolean mouseScrolled(double x, double y, double horizontal, double vertical) {
        if (closing) return true;
        keyboardFocus = false;
        layout();
        if (activeSlider == null) {
            double px = x / scale, py = y / scale;
            if (!inspector.scroll(px, py, vertical) && !popover())
                overview.scroll(px, py, vertical);
        }
        return true;
    }

    @Override public void mouseMoved(double mouseX, double mouseY) {
        if (closing) return;
        pointerMoved = true;
        keyboardFocus = false;
    }

    @Override public void tick() {
        if (closing) return;
        if (details.tick()) dirty = true;
    }

    @Override public void removed() {
        cursor.release();
        commitSlider();
        details.releaseTest();
        details.closeExample();
        animations.closePreview();
        overview.releaseScrollbar();
        inspector.releaseScrollbar();
        pressedKeys.clear();
        suppressSlash = false;
        searchDrag = false;
    }

    @Override public boolean shouldCloseOnEsc() { return false; }
    @Override public boolean shouldPause() { return false; }

    // Harness coordinates go through the same targets as real input.
    public double[] controlPoint(String id) {
        layout();
        if ("search".equals(id)) return searchBox == null ? null : searchBox.toMc(scale);
        if ("popup/close".equals(id)) return contextBox == null ? null : popupClose().toMc(scale);
        if ("scrollbar".equals(id)) {
            var thumb = overview.scrollThumb();
            return thumb == null ? null : thumb.toMc(scale);
        }
        if (catalogVisible()) for (Filter tab : Filter.values())
            if (filterId(tab).equals(id)) return filterBoxes[tab.ordinal()].toMc(scale);
        var b = inspector.visibleBox(id);
        if (b == null) b = overview.visibleBox(id);
        if (b == null && id.startsWith("toggle/") && (id.endsWith("/on") || id.endsWith("/off"))) {
            String switchId = id.substring(0, id.lastIndexOf('/'));
            b = inspector.visibleBox(switchId);
            if (b == null) b = overview.visibleBox(switchId);
        }
        return b == null ? null : b.toMc(scale);
    }

    public String selectedModuleName() { return selected == null ? null : selected.name(); }
    public int displayedModuleCount() { layout(); return catalogue() ? resultCount : 0; }
    public java.util.Set<String> catalogKeys() {
        return catalog.matching(Filter.ALL, "").stream().map(Module::name).collect(java.util.stream.Collectors.toSet());
    }
    public boolean detailFits() { layout(); return inspector.scrollThumb() == null; }
    public float catalogScroll() { return overview.scrollOffset(); }
    public boolean showsFocusRing() { return keyboardFocus && focused != null; }
    public boolean visibleReplayFits() { return animationSelected() && animations.replayFits(); }
    public boolean canActivateControl(String id) { layout(); return inspector.canActivate(id) || overview.canActivate(id); }

    static String nameId(String module) { return "name/" + module; }
    static String toggleId(String module) { return "toggle/" + module; }
    static String toggleId(String module, boolean on) { return "toggle/" + module + (on ? "/on" : "/off"); }
    private static String filterId(Filter tab) { return "filter/" + tab.name(); }

    //? if <1.21.9 {
    @Override public boolean mouseClicked(double x, double y, int b) {
        return click(x, y, b) || super.mouseClicked(x, y, b);
    }
    @Override public boolean mouseReleased(double x, double y, int b) {
        return release(b) || super.mouseReleased(x, y, b);
    }
    @Override public boolean mouseDragged(double x, double y, int b, double dx, double dy) {
        return drag(x, y, b) || super.mouseDragged(x, y, b, dx, dy);
    }
    @Override public boolean keyPressed(int key, int scan, int mods) {
        return press(key, scan, mods) || super.keyPressed(key, scan, mods);
    }
    @Override public boolean keyReleased(int key, int scan, int mods) {
        return releasedKey(key) || super.keyReleased(key, scan, mods);
    }
    @Override public boolean charTyped(char c, int mods) {
        return type(String.valueOf(c)) || super.charTyped(c, mods);
    }
    private static boolean matchesMenuKey(int key, int scan, int mods) {
        return ClubClient.openMenuKey.matchesKey(key, scan);
    }
    private static InputUtil.Key inputKey(int key, int scan, int mods) { return InputUtil.fromKeyCode(key, scan); }
    private boolean shiftDown() { return hasShiftDown(); }
    //?} else {
    /*@Override public boolean mouseClicked(net.minecraft.client.gui.Click c, boolean doubled) {
        return click(c.x(), c.y(), c.button()) || super.mouseClicked(c, doubled);
    }
    @Override public boolean mouseReleased(net.minecraft.client.gui.Click c) {
        return release(c.button()) || super.mouseReleased(c);
    }
    @Override public boolean mouseDragged(net.minecraft.client.gui.Click c, double dx, double dy) {
        return drag(c.x(), c.y(), c.button()) || super.mouseDragged(c, dx, dy);
    }
    @Override public boolean keyPressed(net.minecraft.client.input.KeyInput input) {
        return press(input.key(), input.scancode(), input.modifiers()) || super.keyPressed(input);
    }
    @Override public boolean keyReleased(net.minecraft.client.input.KeyInput input) {
        return releasedKey(input.key()) || super.keyReleased(input);
    }
    @Override public boolean charTyped(net.minecraft.client.input.CharInput input) {
        return type(Character.toString(input.codepoint())) || super.charTyped(input);
    }
    private static boolean matchesMenuKey(int key, int scan, int mods) {
        return ClubClient.openMenuKey.matchesKey(new net.minecraft.client.input.KeyInput(key, scan, mods));
    }
    private static InputUtil.Key inputKey(int key, int scan, int mods) {
        return InputUtil.fromKeyCode(new net.minecraft.client.input.KeyInput(key, scan, mods));
    }
    private boolean shiftDown() {
        var window = client.getWindow();
        return InputUtil.isKeyPressed(window, GLFW_KEY_LEFT_SHIFT) || InputUtil.isKeyPressed(window, GLFW_KEY_RIGHT_SHIFT);
    }*/
    //?}

    record Box(float x, float y, float w, float h) {
        boolean contains(double px, double py) { return px >= x && px < right() && py >= y && py < bottom(); }
        float right() { return x + w; }
        float bottom() { return y + h; }
        float cx() { return x + w / 2; }
        float cy() { return y + h / 2; }
        Box shifted(float dy) { return new Box(x, y + dy, w, h); }
        double[] toMc(float scale) { return new double[]{cx() * scale, cy() * scale}; }
    }
}
