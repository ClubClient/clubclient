package com.club.ui.hud;

import com.club.config.ClubConfig;
import com.club.ui.Color;
import com.club.ui.UiContext;
import com.club.ui.UiRenderer;
import com.club.ui.component.Container;
import com.club.ui.layout.Size;
import com.club.ui.motion.Transition;
import com.club.ui.theme.Tokens;
import net.minecraft.client.MinecraftClient;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Hosts HUD elements and, in editor mode, owns selection + grab-offset drag + snap + guides + persistence
 * (centralized exactly like the legacy gui/HudEditorScreen, but on the V2 stack). Screen dims are injected
 * via setScreen() so the drag/snap math is Minecraft-free and unit-tested.
 */
public final class HudCanvas extends Container {
    public static final int GRID_STEP = 8;

    private final boolean editor;
    private final boolean selectOnPress;
    private final List<HudElement> elements = new ArrayList<>();
    private int screenW, screenH;
    private boolean gridSnap;
    private Runnable saver = ClubConfig::save;
    public Runnable onSelectionChanged = () -> {};

    private HudElement selected, pressed;
    private int grabX, grabY;
    private boolean moved;
    private int guideX = HudSnap.NO_GUIDE, guideY = HudSnap.NO_GUIDE;

    // Editor affordance easing (Stage 9.3, render-only — drag/snap logic is untouched). Outlines and guides
    // fade in/out instead of popping; last-position fields let a deselect/release play its fade-out.
    private final Map<HudElement, Transition> hoverAnim = new HashMap<>();
    private final Transition selAnim =
            new Transition(0f, Tokens.motion().durations().fast(), Tokens.motion().easings().standard());
    private final Transition guideXAnim =
            new Transition(0f, Tokens.motion().durations().fast(), Tokens.motion().easings().decelerate());
    private final Transition guideYAnim =
            new Transition(0f, Tokens.motion().durations().fast(), Tokens.motion().easings().decelerate());
    private HudElement lastSelected;
    private int lastGuideX = HudSnap.NO_GUIDE, lastGuideY = HudSnap.NO_GUIDE;

    public HudCanvas(boolean editor) { this(editor, false); }

    HudCanvas(boolean editor, boolean selectOnPress) {
        this.editor = editor;
        this.selectOnPress = selectOnPress;
    }

    public HudCanvas add(HudElement e) { elements.add(e); addChild(e); return this; }
    public void setScreen(int w, int h) { this.screenW = w; this.screenH = h; }
    public void setGridSnap(boolean on) { this.gridSnap = on; }
    public boolean gridSnap() { return gridSnap; }
    public void saver(Runnable r) { this.saver = r; }
    public HudElement selected() { return selected; }
    /** True while a left-drag gesture owns an element — the keyboard nudge must not fight it (Stage 38). */
    public boolean dragging() { return pressed != null; }
    public void clearSelection() { if (selected != null) { selected = null; onSelectionChanged.run(); } }
    /** Harness hook: select the element by its display name so the editor's selection affordance can be
     *  screenshotted and judged. No effect outside the editor. */
    public void selectByDisplayName(String name) {
        if (!editor) return;
        for (HudElement e : elements) if (e.displayName().equals(name)) { selected = e; onSelectionChanged.run(); return; }
    }
    public int guideX() { return guideX; }
    public int guideY() { return guideY; }

    private final List<HudElement> placed = new ArrayList<>();
    private HudElement statusFps, statusSprint;
    private int[][] exclusions = new int[16][];
    private int count;
    private static final java.util.Set<String> failed = new java.util.HashSet<>();

    public static boolean failed(String id) { return failed.contains(id); }

    private static void disable(HudElement element, Exception error, MinecraftClient mc) {
        element.hidden();
        element.layout(0, 0, 0, 0);
        if (!failed.add(element.id)) return;
        com.club.ClubMod.LOGGER.error("[Club] HUD widget {} disabled for this session", element.id, error);
        if (mc != null && mc.player != null)
            mc.player.sendMessage(net.minecraft.text.Text.literal("Club · " + element.displayName()
                    + " disabled after a display error. See latest.log."), false);
    }

    private void saveOrigin(HudElement element, int x, int y, int w, int h) {
        if (!selectOnPress) return;
        var origins = ClubConfig.get().hud.origins;
        saveAxis(origins, element.id, element.id + "W", x, w, screenW);
        saveAxis(origins, element.id + "Y", element.id + "H", y, h, screenH);
    }

    private static void saveAxis(Map<String,Integer> map, String key, String sizeKey, int start, int size, int screen) {
        int mid = start + size / 2;
        if (mid < screen / 3) {
            map.remove(key);
            map.remove(sizeKey);
        } else {
            map.put(key, mid > screen * 2 / 3 ? screen : -screen);
            map.put(sizeKey, size);
        }
    }

    /** Prepare the same geometry for rendering, mouse picking and keyboard nudges. */
    public void layoutFromConfig(MinecraftClient mc, boolean vanillaHudVisible) {
        placed.clear();
        statusFps = statusSprint = null;
        List<HudZones.Zone> zones = vanillaHudVisible ? HudZones.collect(mc) : List.of();
        if (editor) editorZones = zones;
        count = reserved.length + zones.size();
        if (exclusions.length < count + elements.size()) exclusions = new int[count + elements.size()][];
        int i = 0;
        for (HudZones.Zone zone : zones) {
            exclusions[i++] = zone.bounds();
        }
        for (int[] rect : reserved) exclusions[i++] = rect;
        // Disabled samples get the leftover space, never displacing a live widget.
        for (int pass = 0; pass < (editor ? 2 : 1); pass++) for (HudElement element : elements) {
            if (failed(element.id)) continue;
            try {
                if (editor && element.cfgEnabled() != (pass == 0)) continue;
                if (!editor && (!element.cfgEnabled() || !element.hasContent(mc))) { element.hidden(); continue; }
                if (editor) {
                    element.setForceSample(false);
                    element.setForceSample(!element.hasContent(mc));
                }
                int[] box = element.box(mc);
                // Only auto positions avoid vanilla controls. Authored layout never reflows
                // another widget, even while a timer disappears or an editor panel is open.
                int x = HudSnap.clampAxisInset(box[0], box[2], screenW, HudSnap.MARGIN);
                int y = HudSnap.clampAxisInset(box[1], box[3], screenH, HudSnap.MARGIN);
                if (element.cfgX() < 0 && element.cfgY() < 0 && !(element instanceof TargetElement)) {
                    int[] pos = HudSnap.nearestFree(x, y, box[2], box[3], screenW, screenH,
                            HudSnap.MARGIN, exclusions, zones.size());
                    if (pos != null) { x = pos[0]; y = pos[1]; }
                }
                element.layout(x, y, box[2], box[3]);
                placed.add(element);
            } catch (RuntimeException error) {
                disable(element, error, mc);
            }
        }
        // The two hit boxes stay independent, including while editing or dragging one out.
        var fps = visibleElement("info");
        var sprint = visibleElement("sprint");
        if (!(fps instanceof InfoElement) || !(sprint instanceof SprintElement) || !fps.clover()) return;
        if (CloverLayout.joinStatus(fps, sprint, screenW, placed, exclusions, count)) {
            statusFps = fps;
            statusSprint = sprint;
        } else if (sprint.cfgX() < 0 && sprint.cfgY() < 0 && fps.cfgEnabled()) {
            // Dragging FPS out of the strip can land it on the standalone sprint position.
            int x = (int) sprint.xLeft(), y = (int) sprint.yTop();
            int w = (int) sprint.width(), h = (int) sprint.height();
            if (fps.xLeft() < x + w && fps.xLeft() + fps.width() > x
                    && fps.yTop() < y + h && fps.yTop() + fps.height() > y) {
                int n = count;
                for (var widget : placed) {
                    if (widget != sprint && widget.cfgEnabled()) exclusions[n++] = paddedBounds(widget);
                }
                int[] pos = HudSnap.nearestFree(CloverLayout.CORNER, CloverLayout.CORNER, w, h,
                        screenW, screenH, HudSnap.MARGIN, exclusions, n);
                if (pos != null) sprint.layout(pos[0], pos[1], w, h);
            }
        }
    }

    public HudElement visibleElement(String id) {
        for (HudElement element : placed) if (element.id.equals(id) && !failed(id)) return element;
        return null;
    }

    /** Vanilla references are illustrated only while arranging the HUD. */
    public void drawZones(UiContext ctx) {
        var type = Tokens.type().caption();
        for (HudZones.Zone zone : editorZones) {
            int[] b = zone.bounds();
            ctx.renderer().border(b[0], b[1], b[2], b[3], 0, 1, 0x709CA5B2);
            if (!zone.name().equals("Crosshair")) {
                ctx.text().draw(zone.name(), Math.max(6, b[0] + 5), Math.max(6, b[1] + 4),
                        com.club.ui.text.TextStyle.of(type.weight(), type.size(), Tokens.palette().textMuted())
                                .effect(HudPaint.textShadow(1f)));
            }
        }
    }

    /** Top-most element under (mx,my) with the same 4px grace the click hit-test uses (package-private:
     *  the editor resolves its arrow-nudge target from the hover position, Stage 36). */
    HudElement elementAt(double mx, double my) {
        for (int i = elements.size() - 1; i >= 0; i--) {              // top-most first
            HudElement e = elements.get(i);
            if (e.width() <= 0 || e.height() <= 0) continue;
            int extra = selectOnPress ? 0 : 4;
            if (mx >= e.xLeft() - extra && mx < e.xLeft() + e.width() + extra
             && my >= e.yTop() - extra && my < e.yTop() + e.height() + extra) return e;
        }
        return null;
    }

    // Keyboard-nudge guides (Stage 36): a nudge has no "release" to clear the lines, so they hold
    // for a beat and fade out on their own; any drag takes over the guide state as before.
    private static final float GUIDE_HOLD = 0.6f;
    private float guideHold;

    /**
     * Keyboard nudge (Stage 36): move {@code e} by (dx,dy) GUI px with the drag's edge/centre
     * magnetism — a snapped axis shows its guide line for {@link #GUIDE_HOLD}. Only a MOVED axis
     * snaps, and only when the magnet pulls IN the nudge direction: stepping off a line the element
     * sits on escapes it (1px out), and a magnet behind the movement never yanks it backwards.
     * Mirrors the drag path (cfgX/cfgY + layout); returns the APPLIED delta {dx,dy} ({0,0} = clamped
     * into place, nothing moved). Grid snap is not applied — Shift already steps by the grid.
     */
    int[] keyNudge(HudElement e, int dx, int dy, float now) {
        int w = (int) e.width(), h = (int) e.height();
        int ox = (int) e.xLeft(), oy = (int) e.yTop();
        int nx = ox + dx, ny = oy + dy;
        int gx = HudSnap.NO_GUIDE, gy = HudSnap.NO_GUIDE;
        if (dx != 0) {
            HudSnap.Snap s = HudSnap.snapAxis(nx, w, screenW);
            if (s.guide() != HudSnap.NO_GUIDE && (s.pos() - ox) * dx > 0) { nx = s.pos(); gx = s.guide(); }
        }
        if (dy != 0) {
            HudSnap.Snap s = HudSnap.snapAxis(ny, h, screenH);
            if (s.guide() != HudSnap.NO_GUIDE && (s.pos() - oy) * dy > 0) { ny = s.pos(); gy = s.guide(); }
        }
        nx = HudSnap.clampAxisInset(nx, w, screenW, HudSnap.MARGIN);
        ny = HudSnap.clampAxisInset(ny, h, screenH, HudSnap.MARGIN);
        // No overlap (owner, v0.1.3): a nudge that would drive onto a neighbour is refused; one that lands
        // clear commits. A push off a snap line drops that line's guide.
        int desiredX = nx, desiredY = ny;
        int[][] others = otherBoxes(e);
        int[] res = HudSnap.nearestFree(nx, ny, w, h, screenW, screenH, HudSnap.MARGIN, others, others.length);
        if (res == null || res[0] == ox && res[1] == oy) return new int[]{0, 0};
        nx = res[0];
        ny = res[1];
        if (nx != desiredX) gx = HudSnap.NO_GUIDE;
        if (ny != desiredY) gy = HudSnap.NO_GUIDE;
        guideX = gx; guideY = gy;
        guideHold = (gx != HudSnap.NO_GUIDE || gy != HudSnap.NO_GUIDE) ? now + GUIDE_HOLD : 0f;
        e.cfgX(nx); e.cfgY(ny); saveOrigin(e, nx, ny, w, h);
        e.layout(nx, ny, w, h);
        return new int[]{nx - ox, ny - oy};
    }

    @Override public boolean mouseClicked(double mx, double my, int button) {
        if (!editor) return false;
        if (button == 1) {                        // RIGHT button → open/close the element's settings
            HudElement hit = elementAt(mx, my);
            if (hit != null) { selected = (selected == hit) ? null : hit; onSelectionChanged.run(); return true; }
            if (selected != null) { selected = null; onSelectionChanged.run(); return true; }   // RMB on empty closes the popover
            return false;
        }
        if (button != 0) return false;
        moved = false;                            // LEFT button → move only (drag); a tap does nothing
        pressed = elementAt(mx, my);
        if (pressed != null) {
            grabX = (int) mx - (int) pressed.xLeft();
            grabY = (int) my - (int) pressed.yTop();
            if (selectOnPress && selected != pressed) {
                selected = pressed;
                onSelectionChanged.run();
            }
            return true;
        }
        return false;
    }

    @Override public boolean mouseDragged(double mx, double my, int button, double dx, double dy) {
        if (!editor || pressed == null || button != 0) return false;
        int w = (int) pressed.width(), h = (int) pressed.height();
        int nx = (int) mx - grabX, ny = (int) my - grabY;

        // Grid mode (owner p.4): snap to the cell lattice ONLY — no magnet pull — but still show the
        // alignment line as reference (it tracks the grid-snapped edge). Non-grid: edge/center magnetism.
        if (gridSnap) {
            nx = HudSnap.snapToGrid(nx, GRID_STEP);
            ny = HudSnap.snapToGrid(ny, GRID_STEP);
            guideX = HudSnap.snapAxis(nx, w, screenW).guide();
            guideY = HudSnap.snapAxis(ny, h, screenH).guide();
        } else {
            HudSnap.Snap sx = HudSnap.snapAxis(nx, w, screenW);
            HudSnap.Snap sy = HudSnap.snapAxis(ny, h, screenH);
            guideX = sx.guide(); guideY = sy.guide();
            if (sx.guide() != HudSnap.NO_GUIDE) nx = sx.pos();
            if (sy.guide() != HudSnap.NO_GUIDE) ny = sy.pos();
        }
        // p.3: the outer box can't cross the margin frame (edge line) — inset clamp, editor-only.
        nx = HudSnap.clampAxisInset(nx, w, screenW, HudSnap.MARGIN);
        ny = HudSnap.clampAxisInset(ny, h, screenH, HudSnap.MARGIN);

        // No overlap (owner, v0.1.3: "чтобы худы не могли заехать друг на друга"): slide out of any neighbour,
        // then re-clamp. If the push corners it against a screen edge and it still overlaps, hold the last
        // good spot rather than force an overlap. A push off a snap line drops that line's guide.
        int desiredX = nx, desiredY = ny;
        int[][] others = otherBoxes(pressed);
        int[] res = HudSnap.nearestFree(nx, ny, w, h, screenW, screenH, HudSnap.MARGIN, others, others.length);
        if (res == null) { guideX = guideY = HudSnap.NO_GUIDE; return true; }
        nx = res[0];
        ny = res[1];
        if (nx != desiredX) guideX = HudSnap.NO_GUIDE;
        if (ny != desiredY) guideY = HudSnap.NO_GUIDE;

        if (nx != (int) pressed.xLeft() || ny != (int) pressed.yTop()) moved = true;
        if (moved) { pressed.cfgX(nx); pressed.cfgY(ny); saveOrigin(pressed, nx, ny, w, h); }
        pressed.layout(nx, ny, w, h);            // keep bounds in sync for continued hit-test
        return true;
    }

    /** Match live obstacles. Disabled samples cannot displace an enabled widget. */
    private static int[] paddedBounds(HudElement element) {
        int pad = Math.clamp(Math.round(element.cfgScale() * 3f), 2, 3);
        return new int[]{(int)element.xLeft() - pad, (int)element.yTop() - pad,
                (int)element.width() + 2 * pad, (int)element.height() + 2 * pad};
    }

    int[] sidebar() {
        for (var zone : editorZones) if ("Scoreboard".equals(zone.name())) return zone.bounds();
        return null;
    }

    private int[][] otherBoxes(HudElement self) {
        java.util.List<int[]> out = new java.util.ArrayList<>();
        for (HudElement e : elements)
            if (e != self && e.width() > 0 && e.height() > 0 && (!self.cfgEnabled() || e.cfgEnabled()))
                out.add(paddedBounds(e));
        out.addAll(java.util.Arrays.asList(reserved));
        for (HudZones.Zone zone : editorZones) out.add(zone.bounds());
        return out.toArray(new int[0][]);
    }

    private int[][] reserved = new int[0][];
    private List<HudZones.Zone> editorZones = List.of();
    void setReserved(int[][] areas) { reserved = areas; }

    /** End a captured drag before leaving or rebuilding the editor. */
    void finishDrag() { mouseReleased(0, 0, 0); }

    @Override public boolean mouseReleased(double mx, double my, int button) {
        if (!editor || button != 0) return false;
        guideX = guideY = HudSnap.NO_GUIDE;
        guideHold = 0f;
        boolean handled = pressed != null;
        if (pressed != null && moved) saver.run();   // commit a left-drag move; a tap (no move) does nothing
        pressed = null; moved = false;
        return handled;
    }

    @Override public Size measure(float aw, float ah) { return new Size(aw, ah); }

    @Override public void render(UiContext ctx) {
        var r = ctx.renderer();
        // faint "graph-paper" grid underlay while grid-snap is on (editor only)
        if (editor && gridSnap) {
            int gc = Color.withAlpha(Tokens.palette().textFaint(), 0x22);
            for (int gx = 0; gx <= screenW; gx += GRID_STEP) r.rect(gx, 0, 1, screenH, gc);
            for (int gy = 0; gy <= screenH; gy += GRID_STEP) r.rect(0, gy, screenW, 1, gc);
        }
        float now = ctx.time();
        // nudge guides expire after their hold (a drag owns the guide state while pressed)
        if (editor && guideHold > 0f && now >= guideHold && pressed == null) {
            guideX = guideY = HudSnap.NO_GUIDE;
            guideHold = 0f;
        }
        boolean statusPainted = false;
        for (HudElement element : placed) {
            try {
                com.club.modules.perf.DrawBoxes.current = element.getClass().getSimpleName();
                if (element == statusFps || element == statusSprint) {
                    if (!statusPainted) {
                        renderStatusSurface(ctx, now);
                        statusPainted = true;
                    }
                    element.renderReading(ctx);
                } else {
                    element.alpha = editor ? (element.cfgEnabled() ? 1f : .52f) : element.appearance(now);
                    if (!editor && HudZones.obscured(MinecraftClient.getInstance(), element)) element.alpha *= .32f;
                    element.render(ctx);
                }
            } catch (RuntimeException error) {
                disable(element, error, MinecraftClient.getInstance());
            }
            com.club.ui.Ui.flushIcons();
        }
        if (!editor) return;

        // hover affordance: a faint padded outline (clamped to the screen) that fades in/out — reads as clickable
        for (HudElement e : placed) {
            boolean hov = e != selected && e.isHovered();
            Transition ha = hoverAnim.computeIfAbsent(e,
                    k -> new Transition(0f, Tokens.motion().durations().fast(), Tokens.motion().easings().standard()));
            ha.target(hov ? 1f : 0f, now);
            float a = ha.value(now);
            if (a > 0.001f) outline(r, e, 4f, .75f, Color.scaleAlpha(Tokens.border().strong(), .65f * a));
        }
        // selection border (accent) — fades in on select, out on deselect (drawn around the last selection while fading)
        if (selected != null) lastSelected = selected;
        selAnim.target(selected != null ? 1f : 0f, now);
        float sa = selAnim.value(now);
        if (lastSelected != null && placed.contains(lastSelected) && sa > 0.001f)
            outline(r, lastSelected, 4f, .85f, Color.scaleAlpha(Tokens.accent().accent(), .72f * sa));

        // alignment guides (1px accent, ~0xAA alpha) — fade in while snapping, fade out on release
        if (guideX != HudSnap.NO_GUIDE) lastGuideX = guideX;
        if (guideY != HudSnap.NO_GUIDE) lastGuideY = guideY;
        guideXAnim.target(guideX != HudSnap.NO_GUIDE ? 1f : 0f, now);
        guideYAnim.target(guideY != HudSnap.NO_GUIDE ? 1f : 0f, now);
        int g = Color.withAlpha(Tokens.accent().accent(), 0xAA);
        float gxa = guideXAnim.value(now), gya = guideYAnim.value(now);
        if (gxa > 0.001f && lastGuideX != HudSnap.NO_GUIDE) r.rect(lastGuideX, 0, 1, screenH, Color.scaleAlpha(g, gxa));
        if (gya > 0.001f && lastGuideY != HudSnap.NO_GUIDE) r.rect(0, lastGuideY, screenW, 1, Color.scaleAlpha(g, gya));
    }

    private void renderStatusSurface(UiContext ctx, float now) {
        float alpha = editor ? 1f : statusFps.appearance(now);
        if (!editor) {
            // Detaching a running indicator must not restart its entrance fade.
            statusSprint.appearance(now);
            MinecraftClient mc = MinecraftClient.getInstance();
            if (HudZones.obscured(mc, statusFps) || HudZones.obscured(mc, statusSprint)) alpha *= .32f;
        }
        statusFps.alpha = statusSprint.alpha = alpha;
        float y = statusFps.yTop(), height = statusFps.height(), scale = statusFps.effectiveScale();
        HudPaint.glass(ctx.renderer(), ClubConfig.get().hud, statusFps.id, statusSprint.id,
                statusFps.xLeft(), y, statusFps.width() + statusSprint.width(), height,
                statusSprint.xLeft(), scale, alpha, true);
        HudPaint.separator(ctx, statusSprint.xLeft(), y + height * .5f, scale, alpha);
    }

    private void outline(UiRenderer r, HudElement e, float pad, float thick, int color) {
        float ex = e.xLeft(), ey = e.yTop(), ew = e.width(), eh = e.height();
        float radius = e.clover() ? CloverLayout.RADIUS : 6.5f;
        r.border(ex, ey, ew, eh, Math.min(Math.min(ew, eh) * .5f, radius * e.effectiveScale()), thick, color);
    }
}
