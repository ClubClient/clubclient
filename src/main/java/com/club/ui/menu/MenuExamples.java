package com.club.ui.menu;

import com.club.ui.Words;

import com.club.combat.HitboxColors;
import com.club.compat.Mtx;
import com.club.config.ClubConfig;
import com.club.hud.HitDistanceTracker;
import com.club.hud.TargetHud;
import com.club.modules.animations.AnimationType;
import com.club.modules.binds.HoldKeys;
import com.club.modules.hands.HandsModule;
import com.club.modules.saturation.FoodHelper;
import com.club.modules.saturation.FoodGlyph;
import com.club.modules.saturation.SaturationRender;
import com.club.modules.screenstretch.StretchPreset;
import com.club.modules.togglesprint.ToggleSprintModule;
import com.club.modules.totem.SmallTotem;
import com.club.tooltip.ShulkerTooltipComponent;
import com.club.ui.IconGlyph;
import com.club.ui.Ui;
import com.club.ui.component.UiContextImpl;
import com.club.ui.menu.MenuContent.Module;
import com.club.ui.theme.ClubSurfaces;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.util.Identifier;

import java.util.Locale;
import java.util.List;

import static com.club.ui.menu.ClubMenuScreen.*;
import static com.club.ui.text.Weight.*;

/** In-menu examples. Test inputs only change the example, and all tuning is read from the live module. */
final class MenuExamples {
    private static final String SCENE_ID = "sample/scene";
    private static final Identifier SNOW = Identifier.of("club", "ui/swing-snow.png");
    private static final int GRID = 0xFF493743, INK = 0xFF221A21;
    private static final ItemStack[] FOODS = {
            new ItemStack(Items.APPLE), new ItemStack(Items.COOKED_BEEF), new ItemStack(Items.CARROT)
    };
    private static final String[] FOOD_NAMES = {"Apple", "Steak", "Carrot"};
    private static final ShulkerTooltipComponent SHULKER = new ShulkerTooltipComponent(List.of(
            new ItemStack(Items.IRON_INGOT), new ItemStack(Items.BREAD), new ItemStack(Items.TORCH)));
    private static final ItemStack EMPTY_SHULKER = new ItemStack(Items.SHULKER_BOX);
    private static final ItemStack SHIELD = new ItemStack(Items.SHIELD);
    private static final ItemStack TOTEM = new ItemStack(Items.TOTEM_OF_UNDYING);

    private final com.club.ui.hud.EffectsElement timerPreview = new com.club.ui.hud.EffectsElement();
    private final SwingPreview hands = new SwingPreview("hands-preview-frame");
    private final UiContextImpl ui = new UiContextImpl();
    private String moduleName = "";
    private long began;
    private boolean alternate, held, background, previewed;
    private float zoomFrom, scrubbed;
    private int food, handTab;

    void select(Module module) {
        close();
        moduleName = module == null ? "" : module.name();
        began = 0;
        alternate = held = background = previewed = false;
        zoomFrom = scrubbed = 0;
        food = 0;
        if ("No Hurt Cam".equals(moduleName)) scrubbed = .5f;
        if ("Hitboxes".equals(moduleName)) alternate = true;
        handTab = 0;
    }

    void close() { hands.close(); }

    boolean available() {
        return switch (moduleName) {
            case "Hands", "Zoom", "Screen Stretch", "Hitboxes", "Status Effects", "Target Info",
                    "Toggle Sprint", "Saturation", "Shulker Tooltip", "No Hurt Cam",
                    "Small Totem", "Low Shield", "Background FPS" -> true;
            default -> false;
        };
    }

    int compactHeight() {
        return switch (moduleName) {
            case "Target Info", "Toggle Sprint" -> 44;
            case "Status Effects" -> 65;
            case "No Hurt Cam" -> 110;
            case "Saturation", "Shulker Tooltip" -> 65;
            default -> 86;
        };
    }

    void build(MenuList list, Box area, boolean compact, int selectedHand) {
        handTab = selectedHand;
        float height = compact ? compactHeight() : "Hands".equals(moduleName) ? Math.min(203, area.h() - 55) : Math.clamp(area.w() * .49f, 104, 143);
        Box scene = new Box(area.x(), area.y() + 21, area.w(), height);
        list.add(null, new Box(area.x(), area.y(), area.w(), 19),
                (box, hover, focus) -> text(fit(title(), MEDIUM, 10.1f, box.w() - 10), box.x() + 5, box.cy(), MEDIUM, 10.1f, TEXT), null);
        list.add(SCENE_ID, scene, (box, hover, focus) -> paintScene(box), null);
        Box actions = new Box(area.x(), scene.bottom() + 6, area.w(), 22);
        switch (moduleName) {
            case "Hands" -> button(list, actions, "sample/bare", alternate ? "Show held item" : "Show empty hand", () -> alternate = !alternate);
            case "Zoom" -> button(list, actions, "sample/hold", "Hold to try zoom",
                    HoldKeys.boundKey("Zoom") == null ? null : () -> {
                        zoomFrom = zoomAmount();
                        held = true;
                        began = System.nanoTime();
                    });
            case "Hitboxes" -> {
                for (int i = 0; i < 2; i++) {
                    boolean clean = i == 1;
                    Box side = new Box(scene.x() + i * scene.w() / 2, scene.y() + 5, scene.w() / 2, scene.h() - 21);
                    list.add("sample/outline/" + i, side, null, () -> {
                        ClubConfig.get().hitboxes.cleanLines = clean;
                        ClubConfig.save();
                    });
                }
                button(list, actions, "sample/target", alternate ? "Preview: player" : "Preview: other",
                        () -> alternate = !alternate);
            }
            case "Status Effects" -> button(list, actions, "sample/effects", "Replay sample timers", this::start);
            case "Target Info" -> button(list, actions, "sample/target", alternate ? "Show current target" : "Try an example target",
                    () -> alternate = !alternate);
            case "Toggle Sprint" -> button(list, actions, "sample/sprint", alternate ? "Example: Toggle" : "Example: Hold",
                    () -> alternate = !alternate);
            case "Saturation" -> {
                for (int i = 0; i < FOODS.length; i++) {
                    int option = i;
                    Box cell = new Box(actions.x() + i * actions.w() / 3, actions.y(), actions.w() / 3 - 3, actions.h());
                    button(list, cell, "sample/food/" + i, FOOD_NAMES[i], food == i, () -> food = option);
                }
            }
            case "Shulker Tooltip" -> button(list, actions, "sample/shulker", alternate ? "Try a filled shulker" : "Try an empty shulker",
                    () -> alternate = !alternate);
            case "No Hurt Cam" -> {
                var test = new Box(actions.x(), actions.y(), 47, actions.h());
                button(list, test, "sample/hurt", "Test", () -> {
                    start();
                });
                var track = new Box(test.right() + 6, actions.y(), actions.right() - test.right() - 75, actions.h());
                list.add("sample/phase", track, (b, h, f) -> {
                    ClubSurfaces.menuSlider(Ui.renderer(), b.x() + 5, b.cy(),
                            b.w() - 10, phase(.8f), 3, 7, ACCENT, true);
                    right(Math.round(phase(.8f) * 800) + " / 800 ms", b.right() + 67, b.cy(), MEDIUM, 8.8f, MUTED);
                }, null,
                        x -> scrub((x - 5) / (track.w() - 10)), delta -> scrub(phase(.8f) + .025f * delta));
            }
            case "Small Totem" -> button(list, actions, "sample/totem", "Play totem activation", this::start);
            case "Low Shield" -> button(list, actions, "sample/hold", "Hold to block", () -> held = true);
            case "Background FPS" -> button(list, actions, "sample/background", background ? "Return to game" : "Switch test window",
                    () -> { background = !background; start(); });
        }
    }

    private String title() {
        return switch (moduleName) {
            case "Hands" -> "First person · maps keep their original pose";
            case "Zoom" -> "Viewfinder";
            case "Screen Stretch" -> "Window and picture";
            case "Hitboxes" -> "Compare outlines";
            case "Status Effects" -> "Example timers";
            case "Target Info" -> "Target HP · rounded up";
            case "Toggle Sprint" -> "Sprint conditions";
            case "Saturation" -> MinecraftClient.getInstance().getServer() == null
                    ? "Food · server healing unknown" : "Food · healing is estimated";
            case "Shulker Tooltip" -> "Example shulker";
            case "No Hurt Cam" -> "Horizon";
            case "Small Totem", "Low Shield" -> "First-person preview";
            case "Background FPS" -> "Frame limit by window state";
            default -> "";
        };
    }

    private void start() { began = System.nanoTime(); scrubbed = 0; previewed = true; }

    private float phase(float seconds) {
        return began == 0 ? scrubbed : Math.min(1, (System.nanoTime() - began) / (seconds * 1_000_000_000f));
    }

    private void scrub(float value) { began = 0; scrubbed = Math.clamp(value, 0, 1); previewed = true; }

    void release() {
        if (!held) return;
        zoomFrom = zoomAmount();
        held = false;
        began = System.nanoTime();
    }

    private float zoomAmount() {
        float duration = ClubConfig.get().zoom.smoothness * .45f;
        if (duration <= 0) return held ? 1f : 0f;
        float t = phase(duration);
        float ease = com.club.ui.motion.Curves.DECELERATE.apply(t);
        return zoomFrom + ((held ? 1 : 0) - zoomFrom) * ease;
    }

    void previewPlayer(boolean player) { alternate = player; }
    boolean previewingPlayer() { return alternate; }

    private void paintScene(Box b) {
        ClubSurfaces.well(Ui.renderer(), b.x(), b.y(), b.w(), b.h(), 5);
        switch (moduleName) {
            case "Screen Stretch" -> stretch(b);
            case "Hitboxes" -> hitboxes(b);
            case "Status Effects" -> effects(b);
            case "Target Info" -> target(b);
            case "Toggle Sprint" -> sprint(b);
            case "Saturation" -> food(b);
            case "Shulker Tooltip" -> shulker(b);
            case "No Hurt Cam" -> hurt(b);
            case "Small Totem", "Low Shield" -> builtIn(b);
            case "Background FPS" -> backgroundFps(b);
        }
    }

    private static void stretch(Box b) {
        var client = MinecraftClient.getInstance();
        var cfg = ClubConfig.get().screenStretch;
        var preset = StretchPreset.fromName(cfg.preset);
        float real = client.getWindow().getFramebufferWidth() / (float) Math.max(1, client.getWindow().getFramebufferHeight());
        float view = preset.isAuto() || !cfg.enabled ? real : preset.aspect();
        Box outer = centeredRatio(b.cx(), b.cy() - 3, b.w() - 26, b.h() - 46, real);
        var r = Ui.renderer();
        r.roundedRect(outer.x(), outer.y(), outer.w(), outer.h(), 2, 0xFF151018);
        boolean matches = Math.abs(real / view - 1) < .001f;
        Box picture = outer;
        r.gradient(picture.x(), picture.y(), picture.w(), picture.h(), 2, 0xFF68546A, 0xFF433247, com.club.ui.Axis.VERTICAL);
        r.border(picture.x(), picture.y(), picture.w(), picture.h(), 2, .75f, ACCENT);
        float distortion = real / view;
        float ry = Math.min(picture.h() * .29f, picture.w() / (5.6f * distortion));
        float rx = ry * distortion;
        float cx = picture.cx() - 1.28f * rx, cy = picture.cy();
        for (int i = 1; i <= 36; i++) {
            double a = Math.TAU * (i - 1) / 36, next = Math.TAU * i / 36;
            r.line(cx + rx * (float)Math.cos(a), cy + ry * (float)Math.sin(a),
                    cx + rx * (float)Math.cos(next), cy + ry * (float)Math.sin(next), .95f, TEXT);
        }
        r.border(picture.cx() + .28f * rx, cy - ry, 2 * rx, 2 * ry, 0, 1, TEXT);
        center(preset.isAuto() ? String.format(Locale.ROOT, Words.ru() ? "Авто · окно %.2f:1" : "Auto · window %.2f:1", real)
                : preset.label() + " · " + Words.text(!cfg.enabled ? "Off" : matches ? "Window ratio"
                        : "Stretched picture"),
                b.cx(), b.bottom() - 12, MEDIUM, 9.5f, TEXT);
    }

    private static Box centeredRatio(float x, float y, float width, float height, float aspect) {
        float h = Math.min(height, width / aspect), w = h * aspect;
        return new Box(x - w / 2, y - h / 2, w, h);
    }

    private void hitboxes(Box b) {
        var h = ClubConfig.get().hitboxes;
        int index = Math.clamp(alternate ? h.colorA : h.colorB, 0, HitboxColors.ARGB.length - 1);
        int shade = HitboxColors.ARGB[index];
        float side = Math.min(b.w() * .23f, b.h() * .34f);
        float y = b.cy() - 3;
        wire(b.x() + b.w() * .25f, y, side, shade, alternate ? h.lineWidth : 1f, false);
        wire(b.x() + b.w() * .75f, y, side, shade, alternate ? h.lineWidth : 1f, true);
        center("Full lines", b.x() + b.w() * .25f, b.bottom() - 26, MEDIUM, 9, TEXT);
        center("Clean lines", b.x() + b.w() * .75f, b.bottom() - 26, MEDIUM, 9, TEXT);
        checkMark(b.x() + b.w() * (h.cleanLines ? .75f : .25f) - 31, b.bottom() - 26, ACCENT);
        center(h.enabled ? "F3+B shows the outlines in game" : "Turn on, then use F3+B in game",
                b.cx(), b.bottom() - 11, REGULAR, 8.3f, MUTED);
    }

    private static void wire(float x, float y, float w, int shade, float thickness, boolean clean) {
        var r = Ui.renderer();
        var front = new Box(x - w / 2 - 3, y - w / 2 + 3, w, w);
        float dx = w * .26f, dy = -dx;
        float line = Math.max(.7f, thickness * .74f);
        r.border(front.x(), front.y(), w, w, 0, line, shade);
        r.border(front.x() + dx, front.y() + dy, w, w, 0, line, shade);
        for (int i = 0; i < 4; i++) {
            float px = i % 2 == 0 ? front.x() : front.right();
            float py = i < 2 ? front.y() : front.bottom();
            r.line(px, py, px + dx, py + dy, line, shade);
        }
        if (!clean) {
            r.line(front.x(), y - w * .26f, front.right(), y - w * .26f, line, 0xFFC86471);
            r.line(x, y - w * .26f, x + w * .71f, y - w * .41f, line, 0xFF87A4EA);
        }
    }

    private void effects(Box b) {
        long elapsed = began == 0 ? 0 : (System.nanoTime() - began) / 1_000_000_000L;
        if (!timerPreview.previewTimers(ui, b.cx(), b.cy(), b.w() - 12, b.h() - 12, elapsed))
            center("No active effects", b.cx(), b.cy(), REGULAR, 9, MUTED);
    }

    private void target(Box b) {
        var target = TargetHud.current();
        if (target == null && !alternate) {
            center("No target", b.cx(), b.cy(), MEDIUM, 10, MUTED);
            return;
        }
        float max = alternate ? 20 : target.getMaxHealth();
        float health = alternate ? 13 : target.getHealth();
        var hp = com.club.hud.HealthLabel.of(health, max);
        crosshair(b.cx(), b.cy() - 9, TEXT);
        if (hp != null) com.club.ui.hud.TargetElement.drawHealth(ui, hp, b.cx(), b.cy() + 6, 1, 1);
    }

    private void sprint(Box b) {
        var mc = MinecraftClient.getInstance();
        text(Words.ru() ? "Спринт · " + (mc.options.getSprintToggled().getValue() ? "переключение" : "удержание")
                : "In game · Sprint " + (mc.options.getSprintToggled().getValue() ? "Toggle" : "Hold"),
                b.x() + 8, b.y() + 12, MEDIUM, 9, TEXT);
        String state = !ClubConfig.get().toggleSprint.enabled ? "Module is off"
                : alternate ? "Example: idle in Toggle" : "Example: auto sprint";
        text(state, b.x() + 8, b.y() + 29, REGULAR, 9, MUTED);
    }

    private void food(Box b) {
        var player = MinecraftClient.getInstance().player;
        int now = player == null ? 12 : player.getHungerManager().getFoodLevel();
        float sat = player == null ? 3f : player.getHungerManager().getSaturationLevel();
        int after = Math.min(20, now + FoodHelper.nutrition(FOODS[food]));
        var r = Ui.renderer();
        text(now + " → " + after + " / 20", b.x() + 8, b.y() + 11, MEDIUM, 9.5f, TEXT);
        right("+" + (after - now) + (Words.ru() ? " к сытости" : " hunger"), b.right() - 8, b.y() + 11, SEMIBOLD, 9.5f, ACCENT);
        float pair = Math.min(18, (b.w() - 14) / 10);
        float pixel = pair / 10;
        float reserve = Math.min(after, sat + FoodHelper.saturationIncrement(FOODS[food]));
        for (int i = 0; i < 10; i++) {
            float x = b.cx() + pair * (4 - i) + .5f * pixel, y = b.y() + 22;
            FoodGlyph.paint((dx, dy, width, color) -> r.rect(x + dx*pixel, y + dy*pixel, width*pixel, pixel, color),
                    true, Math.clamp(now - i*2, 0, 2), Math.clamp(after - i*2, 0, 2),
                    SaturationRender.reserveWidth(sat, i), SaturationRender.reserveWidth(reserve, i), 138);
        }
        text(String.format(Locale.ROOT, "Saturation %.1f → %.1f", sat,
                reserve), b.x() + 8, b.y() + 50, REGULAR, 9, MUTED);
    }

    private void shulker(Box b) {
        boolean visible = ClubConfig.get().shulkerTooltip;
        text(!visible ? "Contents preview is off" : alternate ? "No visible contents" : "Shulker contents", b.x() + 9, b.y() + 12,
                MEDIUM, 9, TEXT);
    }

    private void hurt(Box b) {
        float p = phase(.8f);
        double wave = Math.sin(Math.PI * p);
        float vanilla = (float) (wave * wave * 12);
        float angle = ClubConfig.get().noHurtCam ? 0 : vanilla;
        float x = b.cx(), y = b.cy() - 5, half = b.w() * .36f;
        var r = Ui.renderer();
        float guide = (float) (Math.tan(Math.toRadians(vanilla)) * half);
        for (int i = 0; i < 8; i++) {
            float a = i / 8f, d = (i + .58f) / 8f;
            r.line(x - half + a * 2 * half, y - guide + a * 2 * guide,
                    x - half + d * 2 * half, y - guide + d * 2 * guide, .65f, LOW_TONE);
        }
        float dy = (float) (Math.tan(Math.toRadians(angle)) * half);
        r.line(x - half, y - dy, x + half, y + dy, 1.2f, ACCENT);
        crosshair(x, y, TEXT);
        center(String.format(Locale.ROOT, Words.ru() ? "Камера %.1f° · в игре %.1f°" : "Camera %.1f° · Vanilla example %.1f°", angle, vanilla),
                b.cx(), b.bottom() - 12, MEDIUM, 9, MUTED);
    }

    private void builtIn(Box b) {
        float x = b.cx(), y = b.cy() - 3;
        crosshair(x, y, MUTED);
        if ("Small Totem".equals(moduleName)) {
            Ui.renderer().border(x - 16, y - 16, 32, 32, 4, .55f, GRID);
            center(ClubConfig.get().smallTotem ? "Smaller and above the crosshair" : "Original size", x, b.bottom() - 10, REGULAR, 8.5f, MUTED);
        } else {
            Ui.renderer().border(x + 18, y - 13, 28, 29, 4, .55f, GRID);
            center(held ? (ClubConfig.get().lowShield ? "Blocking · lowered" : "Blocking") : "Resting", x, b.bottom() - 10, REGULAR, 8.5f, MUTED);
        }
    }

    private void backgroundFps(Box b) {
        var client = MinecraftClient.getInstance();
        int game = client.options.getMaxFps().getValue();
        var p = ClubConfig.get().perf;
        int cap = p.throttleWhenUnfocused ? Math.min(game, p.backgroundFps) : game;
        boolean capReached = background && phase(.5f) >= 1;
        int now = capReached ? cap : game;
        text(Words.ru() ? "Лимит " + now + " FPS" : now + " FPS limit", b.x() + 10, b.y() + 14, SEMIBOLD, 13, TEXT);
        right(background ? capReached ? "Background" : "First 500 ms" : "In game",
                b.right() - 10, b.y() + 14, MEDIUM, 9, MUTED);
        float x = b.x() + 10, w = (b.w() - 20) / 4, top = b.y() + 34, bottom = b.bottom() - 28;
        float y = top + (bottom - top) * (1 - cap / (float) Math.max(1, game));
        String[] phases = {"Game", "500 ms", "Background", "Return"};
        var r = Ui.renderer();
        for (int i = 0; i < 4; i++) {
            float from = x + w * i;
            r.rect(from, top, .55f, bottom - top + 8, GRID);
            boolean selected = i == (!background ? 0 : capReached ? 2 : 1);
            r.line(from, i == 2 ? y : top, from + w, i == 2 ? y : top, selected ? 1.5f : .85f,
                    selected ? ACCENT : MUTED);
            center(phases[i], from + w / 2, bottom + 12, MEDIUM, 8.4f, selected ? TEXT : MUTED);
        }
        r.line(x + 2 * w, top, x + 2 * w, y, 1, ACCENT);
        r.line(x + 3 * w, y, x + 3 * w, top, 1, ACCENT);
    }

    private static final int LOW_TONE = 0xFF867582;

    void buildInline(MenuList list, Box b, Module module) {
        list.add(null, new Box(b.x(), b.y(), b.w(), 44), (rect, hover, focus) -> {
            ClubSurfaces.well(Ui.renderer(), rect.x(), rect.y(), rect.w(), rect.h(), 5);
            if ("No Bobbing".equals(moduleName)) {
                boolean bob = MinecraftClient.getInstance().options.getBobView().getValue();
                float phase = previewed ? phase(.75f) : 1;
                cameraLine(rect, bob ? "Vanilla" : "Game off", rect.cy() - 10, bob, phase, MUTED);
                cameraLine(rect, "Current", rect.cy() + 10, bob && !module.enabled(), phase, ACCENT);
                return;
            }
            text(labelForInline(module), rect.x() + 9, rect.cy() - 7, SEMIBOLD, 10, TEXT);
            String detail = "Hit Distance".equals(moduleName) ? "Local attack · nearest edge · 1.5 s" : MenuCatalog.summary(module);
            text(fit(detail, REGULAR, 8.5f, rect.w() - 18), rect.x() + 9, rect.cy() + 8, REGULAR, 8.5f, MUTED);
            if ("No Fire Overlay".equals(moduleName)) paintCameraTest(rect);
        }, null);
        Runnable command = module.settings().isEmpty() ? this::start
                : ((MenuContent.ActionSetting) module.settings().getFirst()).action();
        String label = switch (moduleName) {
            case "No Bobbing" -> previewed ? "Replay step" : "Test a step";
            case "No Fire Overlay" -> "Test burning";
            default -> "Position & size";
        };
        button(list, new Box(b.cx() - 58, b.y() + 49, 116, 22), "inline/action", label, command);
    }

    private String labelForInline(Module module) {
        var mc = MinecraftClient.getInstance();
        return switch (moduleName) {
            case "FPS" -> mc.getCurrentFps() + " FPS" + (module.enabled() ? "" : " · " + Words.text("HUD hidden"));
            case "Hit Distance" -> !module.enabled() ? "HUD hidden" : HitDistanceTracker.hasHit(System.currentTimeMillis())
                    ? String.format(Locale.ROOT, Words.ru() ? "%.2f бл." : "%.2f blocks", HitDistanceTracker.distance()) : "Awaiting attack";
            case "Sprint Indicator" -> !module.enabled() ? "HUD hidden" : !ToggleSprintModule.active(mc)
                    ? "Idle · waiting for Club Toggle Sprint" : mc.player.isSprinting() ? "Sprinting" : "Auto sprint";
            case "No Bobbing" -> !mc.options.getBobView().getValue() ? "View Bobbing off in Minecraft"
                    : module.enabled() ? "Steady · Club" : "Camera bobs";
            case "No Fire Overlay" -> module.enabled() ? "First-person flames hidden" : "First-person flames visible";
            default -> module.name();
        };
    }

    private static void cameraLine(Box b, String name, float y, boolean moving, float phase, int color) {
        text(name, b.x() + 8, y, MEDIUM, 8.7f, MUTED);
        float left = b.x() + 49, width = b.w() - 60;
        var r = Ui.renderer();
        float last = y;
        for (int i = 1; i <= 32; i++) {
            float t = i / 32f;
            float next = y + (moving ? (float) Math.sin(t * Math.TAU * 1.5) * 5 : 0);
            r.line(left + width * (i - 1) / 32, last, left + width * t, next, 1, color);
            last = next;
        }
        if (phase < 1) r.circle(left + width * phase,
                y + (moving ? (float) Math.sin(phase * Math.TAU * 1.5) * 5 : 0), 2.4f, TEXT);
    }

    private void paintCameraTest(Box b) {
        if (!previewed || b.w() < 175) return;
        float x = b.right() - 30, y = b.cy() - 2;
        crosshair(x, y - 3, MUTED);
        if (ClubConfig.get().noFireOverlay) center("Burning", x, y + 10, MEDIUM, 8, 0xFFFFB477);
        else
            for (int i = 0; i < 5; i++)
                Ui.renderer().roundedRect(x - 22 + i * 8, y + 5 - (i % 2) * 2, 6, 8 + (i % 2) * 2, 2, 0xFFE59B66);
    }

    void paintItems(DrawContext context, MenuList list, float scale) {
        Box scene = list.paintedBox(SCENE_ID);
        if (scene == null) return;
        var bounds = list.bounds();
        if (scene.y() < bounds.y() || scene.bottom() > bounds.bottom()) return;
        switch (moduleName) {
            case "Hands" -> {
                boolean right = handTab == 0, on = HandsModule.enabled();
                var view = centeredRatio(scene.cx(), scene.cy() - 7, scene.w() - 8, scene.h() - 22,
                        com.club.modules.screenstretch.ScreenStretchModule.windowAspect());
                hands.paint(context, view,
                        new SwingPreview.Sample(AnimationType.VANILLA, 0, 1, !right, on ? HandsModule.scale(right) : 1,
                                on ? HandsModule.offsetX(right) : 0, on ? HandsModule.offsetY(right) : 0,
                                on ? HandsModule.offsetZ(right) : 0, alternate));
                crosshair(scene.cx(), scene.cy() - 7, ACCENT);
                text(Words.text(right ? "Right" : "Left") + " · " + Words.text(alternate ? "Empty" : "Item")
                                + " · " + Words.text(ClubConfig.get().screenStretch.enabled
                                ? StretchPreset.fromName(ClubConfig.get().screenStretch.preset).label() : "Auto"), scene.x() + 8, scene.bottom() - 9,
                        REGULAR, 9.2f, MUTED);
            }
            case "Zoom" -> {
                float magnification = com.club.modules.zoom.ZoomModule.divisorFor(ClubConfig.get().zoom.factor, zoomAmount());
                paintViewfinder(context, scene, magnification);
            }
            case "Shulker Tooltip" -> {
                if (alternate || !ClubConfig.get().shulkerTooltip) {
                    drawItem(context, EMPTY_SHULKER, scene.cx() - 8, scene.y() + 27, 1);
                } else {
                    Ui.endFrame();
                    var font = MinecraftClient.getInstance().textRenderer;
                    int width = SHULKER.getWidth(font);
                    int x = Math.round(scene.cx() - width / 2f), y = Math.round(scene.y() + 28);
                    //? if <1.21.2 {
                    SHULKER.drawItems(font, x, y, context);
                    //?} else {
                    /*SHULKER.drawItems(font, x, y, width, SHULKER.getHeight(font), context);*/
                    //?}
                }
            }
            case "Small Totem" -> {
                float p = phase(.9f);
                if (previewed && p < 1)
                    drawItem(context, TOTEM, scene.cx() - (ClubConfig.get().smallTotem ? 7 : 17), scene.cy() - (ClubConfig.get().smallTotem ? 27 : 17) - 7 * (1 - p),
                            ClubConfig.get().smallTotem ? SmallTotem.shrink(2.1f) : 2.1f);
            }
            case "Low Shield" -> drawItem(context, SHIELD, scene.cx() + 24, scene.cy() - (held && ClubConfig.get().lowShield ? 4 : 15), 1.3f);
        }
        Ui.beginFrame(context, scale);
    }

    private void paintViewfinder(DrawContext context, Box b, float factor) {
        int dstW = Math.max(1, Math.round(b.w() - 8)), dstH = Math.max(1, Math.round(b.h() - 23));
        float ratio = Math.min(320f / dstW, 200f / dstH) / factor;
        int sw = Math.max(1, Math.round(dstW * ratio)), sh = Math.max(1, Math.round(dstH * ratio));
        float u = (320f - sw) / 2, v = (200f - sh) / 2;
        Ui.endFrame();
        Mtx.push(context);
        try {
            Mtx.translate(context, b.x() + 4, b.y() + 4);
            //? if <1.21.5 {
            context.drawTexture(SNOW, 0, 0, dstW, dstH, u, v, sw, sh, 320, 200);
            //?} else {
            /*context.drawTexture(net.minecraft.client.gl.RenderPipelines.GUI_TEXTURED, SNOW,
                    0, 0, u, v, dstW, dstH, sw, sh, 320, 200);*/
            //?}
        } finally { Mtx.pop(context); }
        crosshair(b.cx(), b.cy() - 7, TEXT);
        center(String.format(Locale.ROOT, "%.2f× · %s", factor,
                Words.text(HoldKeys.boundKey("Zoom") == null ? "Assign a hold key" : held ? "Release to return" : "Normal view")),
                b.cx(), b.bottom() - 9, MEDIUM, 9, MUTED);
    }

    private static void drawItem(DrawContext context, ItemStack stack, float x, float y, float scale) {
        Ui.endFrame();
        Mtx.push(context);
        try {
            Mtx.translate(context, x, y);
            Mtx.scale(context, scale);
            context.drawItem(stack, 0, 0);
        } finally { Mtx.pop(context); }
    }

    private static void button(MenuList list, Box b, String id, String label, Runnable action) {
        button(list, b, id, label, false, action);
    }

    private static void button(MenuList list, Box b, String id, String label, boolean selected, Runnable action) {
        float w = Math.min(b.w() - 6, Math.max(50, Ui.text().width(Words.text(label), MEDIUM, 9) + 22));
        Box target = new Box(b.cx() - w / 2 - 2, b.y(), w + 4, b.h());
        list.add(id, target, (rect, hover, focus) -> {
            var r = Ui.renderer();
            float hot = list.motion.hover(id, hover && action != null);
            float h = Math.min(rect.h() - 3, 18);
            float x = rect.cx() - w / 2, y = rect.cy() - h / 2;
            if (action != null) {
                int fill = com.club.ui.Color.lerp(selected ? 0xFF583947 : 0xFF3B2A34, HOVER, hot);
                r.roundedRect(x, y, w, h, h / 2, fill);
                if (selected || focus) r.border(x, y, w, h, h / 2, .65f, ACCENT);
            }
            center(fit(Words.text(label), MEDIUM, 9, w - 8), rect.cx(), rect.cy(), MEDIUM, 9, action == null ? MUTED : TEXT);
        }, action);
    }

    private static void bar(float x, float y, float w, float fraction, int color) {
        var r = Ui.renderer();
        r.roundedRect(x, y, w, 3, 1.5f, GRID);
        if (fraction > 0) r.roundedRect(x, y, w * Math.min(fraction, 1), 3, 1.5f, color);
    }

    private static void crosshair(float x, float y, int color) {
        Ui.renderer().rect(x - 3f, y - .3f, 6, .6f, color);
        Ui.renderer().rect(x - .3f, y - 3f, .6f, 6, color);
    }
}
