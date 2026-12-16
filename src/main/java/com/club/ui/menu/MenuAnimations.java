package com.club.ui.menu;

import com.club.config.ClubConfig;
import com.club.modules.animations.AnimationModule;
import com.club.modules.animations.AnimationType;
import com.club.ui.Ui;
import com.club.ui.Color;
import com.club.ui.menu.MenuContent.DropdownSetting;
import com.club.ui.menu.MenuContent.Module;
import com.club.ui.menu.MenuContent.SliderSetting;
import com.club.ui.theme.ClubSurfaces;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.util.Arm;

import java.util.Locale;

import static com.club.ui.menu.ClubMenuScreen.*;
import static com.club.ui.text.Weight.*;

/** Presets and tuning at the left, a shared first-person comparison at the right. */
final class MenuAnimations {
    private static final float SAMPLE_PHASE = .25f;
    private static final float PLAY_SIZE = 8.8f;
    private static final String PLAY = "Play", REPLAY = "Replay";
    private static final int LOW = 0xFFB7A3AD;
    private final SwingPreview preview = new SwingPreview("swing-preview-frame");
    private Box well, view, choice;
    private Module module;
    private float phase = SAMPLE_PHASE;
    private long started;
    private boolean reference, resetFeedback;
    private boolean replayFits;

    boolean replayFits() { return replayFits; }

    void open() {
        replayFits = false;
        reference = resetFeedback = false;
        phase = SAMPLE_PHASE;
        started = 0;
    }

    void closePreview() { preview.close(); started = 0; }

    private boolean vanillaReference() { return reference || !module.enabled(); }

    private int duration() {
        return AnimationModule.swingTicks(6, vanillaReference() ? 1f : AnimationModule.speed()) * 50;
    }

    private void updatePhase() {
        if (started == 0) return;
        phase = Math.min(1f, (System.nanoTime() - started) / (duration() * 1_000_000f));
        if (phase >= 1) started = 0;
    }

    private void scrub(float fraction) {
        started = 0;
        phase = Math.clamp(fraction, 0, 1);
    }

    void play() {
        replayFits = false;
        phase = 0;
        started = System.nanoTime();
    }

    private void edited() {
        resetFeedback = false;
        started = 0;
        reference = false;
        if (phase < .02f || phase > .98f) phase = SAMPLE_PHASE;
    }

    void layout(MenuList list, Box f, Module module, float footerCenter) {
        this.module = module;
        float left = f.x() + 16, right = f.right() - 16;
        float bodyY = f.y() + 74, footerY = f.bottom() - 31;
        float previewX = f.x() + .336f * f.w();
        well = new Box(previewX, bodyY, right - previewX, footerY - bodyY - 7);
        float sceneWidth = well.w() - 14;
        float sceneHeight = Math.min(sceneWidth / 1.7f, well.h() - 62);
        view = new Box(well.x() + 7, well.y() + 31, sceneWidth, sceneHeight);
        choice = new Box(well.right() - 97, well.y() + 7, 90, 17);

        list.begin(new Box(f.x() + 10, f.y() + 25, f.w() - 20, f.h() - 25), true);
        var master = new Box(right - 47, f.y() + 43, 47, 21);
        list.add(toggleId(module.name()), master, (box, hover, focus) -> {
            MenuCards.paintSwitch(list, toggleId(module.name()), new Box(box.x() + 4, box.y(), box.w() - 8, box.h()),
                    module.enabled(), hover);
        }, () -> { module.setEnabled(!module.enabled()); edited(); });

        var presets = (DropdownSetting) module.settings().getFirst();
        float controlsW = previewX - left - 17;
        float cell = (controlsW - 4) / 2;
        for (int i = 0; i < presets.options().length; i++) {
            int index = i;
            String name = presets.options()[i];
            Box slot = new Box(left + (i % 2) * (cell + 4), bodyY + 18 + (i / 2) * 20, cell, 17);
            list.add("animation/preset/" + name, slot, (box, hover, focus) -> {
                boolean selected = presets.get().getAsInt() == index;
                var r = Ui.renderer();
                float hot = list.motion.hover(name, hover);
                float active = list.motion.position(name, selected ? 1 : 0);
                int fill = Color.lerp(0xFF1F1E2D, 0xFF792B55, active);
                r.roundedRect(box.x(), box.y(), box.w(), box.h(), 4, fill);
                r.border(box.x(), box.y(), box.w(), box.h(), 4, .55f, Color.lerp(LINE, ACCENT, Math.max(hot, active)));
                float size = box.w() < 74 ? 8.1f : 8.6f;
                drawMotion(name, box.x() + 10, box.cy(), module.enabled() ? ACCENT : LOW);
                text(fit(name, MEDIUM, size, box.w() - 26), box.x() + 16, box.cy(),
                        MEDIUM, size, module.enabled() ? TEXT : LOW);
                if (selected) {
                    float x = box.right() - 7, y = box.cy();
                    checkMark(x, y, ACCENT);
                }
            }, module.enabled() ? () -> {
                presets.set().accept(index);
                edited();
                play();
            } : null);
        }

        slider(list, (SliderSetting) module.settings().get(1), new Box(left, bodyY + 145, controlsW, 42));
        slider(list, (SliderSetting) module.settings().get(2), new Box(left, bodyY + 193, controlsW, 42));

        for (int i = 0; i < 2; i++) {
            boolean vanilla = i == 1;
            var target = new Box(choice.x() + i * choice.w() / 2, choice.y(), choice.w() / 2, choice.h());
            list.add(vanilla ? "animation/reference" : "animation/current", target,
                    (box, hover, focus) -> MenuCards.paintState(box, vanilla ? "Vanilla 1×" : "Current",
                            list.motion.position(vanilla ? "reference" : "current", reference == vanilla ? 1 : 0), hover), () -> {
                        updatePhase();
                        started = 0;
                        reference = vanilla;
                    });
        }
        list.add("animation/preview", view, (box, hover, focus) -> {
            if (hover) Ui.renderer().border(box.x(), box.y(), box.w(), box.h(), 5, .65f, ACCENT);
        }, this::play);
        float playbackY = view.bottom() + 7;
        float labelWidth = Math.max(Ui.text().width(com.club.ui.Words.text(PLAY), MEDIUM, PLAY_SIZE), Ui.text().width(com.club.ui.Words.text(REPLAY), MEDIUM, PLAY_SIZE));
        float timeWidth = Ui.text().width("888 / 888 ms", REGULAR, 8.3f) + 8;
        Box play = new Box(view.x(), playbackY, Math.max(50, labelWidth + 26), 19);
        list.add("animation/play", play, (box, hover, focus) -> {
            var r = Ui.renderer();
            float heat = list.motion.hover("play", hover);
            r.roundedRect(box.x(), box.y(), box.w(), box.h(), 5, Color.lerp(0xFF912B5B, 0xFFBA3972, heat));
            r.border(box.x(), box.y(), box.w(), box.h(), 5, .6f, 0xFFA8748C);
            String label = com.club.ui.Words.text(started == 0 ? PLAY : REPLAY);
            float labelW = Ui.text().width(label, MEDIUM, PLAY_SIZE);
            float x = box.cx() - (labelW + 9) / 2, y = box.cy();
            replayFits = started != 0 && x >= box.x() + 6 && x + 9 + labelW <= box.right() - 6;
            r.line(x, y - 2.4f, x + 4, y, 1.1f, TEXT);
            r.line(x + 4, y, x, y + 2.4f, 1.1f, TEXT);
            r.line(x, y - 2.4f, x, y + 2.4f, 1.1f, TEXT);
            text(label, x + 9, y, MEDIUM, PLAY_SIZE, TEXT);
        }, this::play);
        Box timeline = new Box(play.right() + 7, playbackY, view.right() - play.right() - 7 - timeWidth, 19);
        list.add("animation/phase", timeline, (box, hover, focus) -> {
            ClubSurfaces.menuSlider(Ui.renderer(), box.x() + 3, box.cy(), box.w() - 6, phase, 2.8f, 7, ACCENT, true);
            right(Math.round(phase * duration()) + " / " + duration() + " ms", view.right(), box.cy(), REGULAR, 8.3f, MUTED);
        }, null, x -> scrub((x - 3) / (timeline.w() - 6)), step -> scrub(phase + .01f * step));

        Box reset = new Box(left - 2, footerCenter - 11, 142, 22);
        list.add("details/reset", reset, (box, hover, focus) -> {
            text("Reset speed and amplitude", box.x() + 3, box.cy(), MEDIUM, 9.5f, hover ? ACCENT : MUTED);
            String readOnly = ClubConfig.saveWarning();
            String hint = readOnly != null ? readOnly : resetFeedback ? "Both sliders reset to 1×" : "Changes apply live";
            right(fit(hint, REGULAR, 8.8f, f.w() - 190), right, box.cy(), REGULAR, 8.8f, readOnly == null ? LOW : WARN);
        }, () -> {
            module.reset().run();
            edited();
            resetFeedback = true;
        });
        list.finish();
    }

    private static final float[] FLICK = {-4,3,-1,0,1,1,4,-4};
    private static final float[] HELIX = {-5,2,-4,-1,-2,-3,1,-3,3,-1,2,1,-1,1,-2,0,0,-1};
    private static final float[] ECHO = {-5,3,-2,-3,0,2,3,-3,5,1};
    private static final float[] GLIDE = {-5,1,-1,2,2,1,5,-3};
    private static final float[] BLOOM = {-4,1,-4,-2,-2,-3,2,3,4,2,4,-1,2,-2,-2,2,-4,1};
    private static final float[] VAULT = {-5,2,-3,-1,0,-4,2,-3,4,2};
    private static final float[] THRUST = {-4,4,4,-4,1,-4,4,-4,4,-1};
    private static final float[] OVERHEAD = {-4,-1,-2,-4,0,-4,2,-1,2,4,0,2,2,4,4,2};
    private static final float[] SLASH = {-5,-1,-2,1,1,1.5f,5,-1};
    private static final float[] CLASSIC = {4,-4,3,-1,0,2,-4,4};
    private static final float[] VANILLA = {-4,4,-3,1,0,-2,4,-3};

    private static void drawMotion(String name, float x, float y, int color) {
        var r = Ui.renderer();
        if ("Orbit".equals(name)) {
            float px = x + 4, py = y;
            for (int i = 1; i <= 16; i++) {
                double angle = .9 * Math.TAU * i / 16;
                float nx = x + 4 * (float) Math.cos(angle), ny = y + 4 * (float) Math.sin(angle);
                r.line(px, py, nx, ny, .9f, color);
                px = nx; py = ny;
            }
            r.line(px, py, px - 2.5f, py, 1, color);
            r.line(px, py, px, py - 2.5f, 1, color);
            return;
        }
        float[] line = switch (name) {
            case "Flick" -> FLICK;
            case "Helix" -> HELIX;
            case "Echo" -> ECHO;
            case "Glide" -> GLIDE;
            case "Bloom" -> BLOOM;
            case "Vault" -> VAULT;
            case "Pulse" -> THRUST;
            case "Rise" -> OVERHEAD;
            case "Sweep" -> SLASH;
            case "Arc" -> CLASSIC;
            default -> VANILLA;
        };
        for (int j = 2; j < line.length; j += 2)
            r.line(x + line[j-2], y + line[j-1], x + line[j], y + line[j+1], 1, color);
    }

    private void slider(MenuList list, SliderSetting setting, Box area) {
        float width = area.w() - 8;
        list.add(null, new Box(area.x(), area.y(), area.w(), 14), (box, hover, focus) -> {
            String caption = setting.label();
            text(fit(caption, MEDIUM, 9.7f, box.w() - 39), box.x(), box.cy(), MEDIUM, 9.7f, module.enabled() ? MUTED : LOW);
            right(String.format(Locale.ROOT, "%.2f×", setting.get().get()), box.right(), box.cy(),
                    SEMIBOLD, 9.7f, module.enabled() ? TEXT : LOW);
        }, null);
        Box track = new Box(area.x(), area.y() + 15, area.w(), 13);
        list.add("setting/" + setting.label(), track, (box, hover, focus) -> {
            float fraction = (setting.get().get() - setting.min()) / (setting.max() - setting.min());
            boolean enabled = module.enabled();
            ClubSurfaces.menuSlider(Ui.renderer(), box.x() + 4, box.cy(), width, fraction, 2.8f, 7,
                    enabled ? ACCENT : 0xFF856674, enabled);
        }, null, module.enabled() ? x -> {
            MenuDetails.sliderValue(setting, setting.min() + Math.clamp((x - 4) / width, 0, 1)
                    * (setting.max() - setting.min()));
            edited();
        } : null, module.enabled() ? step -> {
            float current = setting.get().get();
            float next = current + setting.step() * step;
            if (step != 0 && "Speed".equals(setting.label())) {
                int ticks = AnimationModule.swingTicks(6, current);
                while (next > setting.min() && next < setting.max() && AnimationModule.swingTicks(6, next) == ticks)
                    next += setting.step() * step;
            }
            MenuDetails.sliderValue(setting, next);
            edited();
            ClubConfig.save();
        } : null);
        list.add(null, new Box(track.x(), track.bottom(), track.w(), 12), (box, hover, focus) -> {
            float x = box.x() + 4 + width * (1 - setting.min()) / (setting.max() - setting.min());
            Ui.renderer().rect(x - .25f, box.y() - 1, .5f, 2.4f, LOW);
            text("0.5×", box.x() + 2, box.cy(), REGULAR, 8, LOW);
            center("1×", x, box.cy(), MEDIUM, 8, MUTED);
            right(setting.max() == 2 ? "2×" : "1.5×", box.right() - 2, box.cy(), REGULAR, 8, LOW);
        }, null);
    }

    void paint(DrawContext context, Box f) {
        updatePhase();
        float left = f.x() + 16;
        text("Animations", left, f.y() + 42, SEMIBOLD, 16.5f, TEXT);
        text("First-person swing", left, f.y() + 60, REGULAR, 9.6f, MUTED);
        text("Preset", left, well.y() + 8, SEMIBOLD, 10.5f, TEXT);
        Ui.renderer().rect(left, well.y() + 139, well.x() - left - 17, .55f, RULE);
        if (!module.enabled()) text("Settings are kept. Turn on to edit.", left, well.y() + 248, REGULAR, 8.8f, LOW);
        ClubSurfaces.well(Ui.renderer(), well.x(), well.y(), well.w(), well.h(), 6);
        text("Swing preview", view.x() + 1, well.y() + 15, SEMIBOLD, 10.5f, TEXT);
        Ui.renderer().border(choice.x() - 1, choice.y() - 1, choice.w() + 2, choice.h() + 2, 4, .55f, RULE);
        var player = MinecraftClient.getInstance().player;
        var type = vanillaReference() ? AnimationType.VANILLA : AnimationType.fromName(ClubConfig.get().animations.type);
        preview.paint(context, view, SwingPreview.Sample.swing(type, phase,
                vanillaReference() ? 1 : AnimationModule.amplitude(), player != null && player.getMainArm() == Arm.LEFT));
        var r = Ui.renderer();
        String label = vanillaReference() ? "Vanilla · 1×" : type.label();
        float labelW = Ui.text().width(label, MEDIUM, 8.2f) + 10;
        r.roundedRect(view.x() + 5, view.y() + 5, labelW, 13, 3, 0xEB211A24);
        text(label, view.x() + 10, view.y() + 11.5f, MEDIUM, 8.2f, TEXT);
        r.rect(view.cx() - 3, view.cy() - .28f, 6, .56f, 0xBFFFFFFF);
        r.rect(view.cx() - .28f, view.cy() - 3, .56f, 6, 0xBFFFFFFF);
    }
}
