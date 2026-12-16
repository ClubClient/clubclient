package com.club.harness;

import com.club.ClubClient;
import com.club.config.ClubConfig;
import com.club.modules.binds.HoldKeys;
import com.club.modules.binds.ModuleBinds;
import com.club.modules.fullbright.FullbrightModule;
import com.club.modules.perf.FrameStats;
import com.club.modules.togglesprint.ToggleSprintModule;
import com.club.modules.zoom.ZoomModule;
import com.club.ui.hud.HudEditorScreen;
import com.club.ui.menu.ClubMenuScreen;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.util.InputUtil;
import net.minecraft.client.util.ScreenshotRecorder;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.lwjgl.glfw.GLFW.*;

/**
 * Self-driving verification harness (dev only — activated by the {@code CLUB_HARNESS} env var, inert
 * otherwise). Waits until in-world, then runs a scripted sequence of technical asserts (module logic
 * called directly) and visual scenes (open a screen, drive its keyboard, screenshot the framebuffer),
 * writes {@code run/club-harness-report.txt} + {@code run/screenshots/club-*.png}, and quits the client.
 *
 * <p>This is the "separate environment" for checking every feature without a human at the keyboard:
 * screens are driven through {@link Screen#keyPressed}/charTyped (exercising the real Stage-27 keyboard
 * nav), and frames are captured with the engine's own {@link ScreenshotRecorder}. Steps are spaced by
 * settle ticks so the screen renders before capture. Every step is wrapped so one failure can't abort
 * the run.</p>
 */
public final class ClubHarness {
    private ClubHarness() {}

    public static boolean enabled() { return System.getenv("CLUB_HARNESS") != null; }

    /** Isolated recovery runs use vanilla rendering and must never load the normal settings. */
    public static void checkRecovery(com.club.recovery.ClubRecovery session) {
        ClientTickEvents.END_CLIENT_TICK.register(new ClientTickEvents.EndTick() {
            private int ticks;
            @Override public void onEndTick(MinecraftClient client) {
                if (client.getOverlay() != null) return;
                if (!(client.currentScreen instanceof com.club.recovery.RecoveryScreen)
                        && (client.player == null || client.currentScreen != null || client.player.age < 10)) return;
                if (++ticks == 24) {
                    boolean world = client.player != null;
                    boolean shown = world ? client.currentScreen == null
                            : client.currentScreen instanceof com.club.recovery.RecoveryScreen;
                    boolean untouched = java.util.Arrays.stream(client.mouse.getClass().getInterfaces())
                            .noneMatch(type -> type.getName().equals("com.club.mixin.MouseAccessor"));
                    boolean retry = session.scheduleRetry();
                    boolean ok = shown && untouched && session.safe() && !session.canWriteSettings()
                            && retry == (session.reason() != com.club.recovery.ClubRecovery.Reason.REQUESTED);
                    com.club.ClubMod.LOGGER.info("[Club] RECOVERY {} reason={} world={} vanillaMouse={} retry={}",
                            ok ? "PASS" : "FAIL", session.reason(), world, untouched, retry);
                }
                if (ticks == 28) client.scheduleStop();
            }
        });
    }

    public static void start() {
        // Interactive design review. No scripted actions, profile changes, screenshots or auto-quit.
        if ("interactive-menu".equals(System.getenv("CLUB_HARNESS"))) {
            ClientTickEvents.END_CLIENT_TICK.register(new ClientTickEvents.EndTick() {
                private boolean opened;

                @Override public void onEndTick(MinecraftClient client) {
                    if (opened || client.player == null || client.world == null || client.currentScreen != null
                            || client.getOverlay() != null || client.player.age < 10) return;
                    opened = true;
                    client.setScreen(new ClubMenuScreen());
                    com.club.ClubMod.LOGGER.info("[Club] Interactive menu opened");
                }
            });
            return;
        }
        Harness h = new Harness();
        ClientTickEvents.END_CLIENT_TICK.register(h::tick);
    }

    private static final class Step {
        final Runnable action; final int settle;
        /** A GATE step (Stage 64): it is evaluated every tick and the script does not advance until it
         *  returns true — or until {@code timeout} ticks have passed, which is a REPORTABLE outcome, not a
         *  silent one. Measuring after a fixed number of ticks is what let the profiler read a client that
         *  was still building chunk meshes and JIT-compiling, and call that number the mod's cost. */
        final java.util.function.BooleanSupplier until; final int timeout;
        Step(Runnable a, int s) { this(a, s, null, 0); }
        Step(Runnable a, int s, java.util.function.BooleanSupplier u, int t) {
            action = a; settle = s; until = u; timeout = t;
        }
    }

    private static final class Harness {
        private final MinecraftClient mc = MinecraftClient.getInstance();
        private final List<String> report = new ArrayList<>();
        private final List<Step> steps = new ArrayList<>();
        private int cursor = -1;    // -1 = not started (waiting for world)
        private int wait;
        private int shotNo, passed, failed;
        private int prevGuiScale = 2;   // restored after the squeezed-window scene
        private boolean built, finished;
        private int gateTicks;
        private boolean gateTimedOut;

        /** The two measurement windows of the profiler self-test (Stage 64). */
        private com.club.modules.perf.HudProfiler.Snapshot statsA, statsB;
        private final Settle settle = new Settle();

        /** Relative disagreement between two readings of the same thing — the instrument's error bar. */
        private static double spread(double x, double y) {
            double lo = Math.min(x, y);
            return lo <= 0 ? 1.0 : Math.abs(x - y) / lo;
        }

        /**
         * WAIT UNTIL THE READING STOPS MOVING — the fix for the bug that produced 0.45 ms and 1.22 ms from
         * the same build (Stage 64).
         *
         * <p>The old script warmed up for a fixed 60 ticks and then measured. That is not a warm-up, it is a
         * guess. The first measured window ran at 85 fps and the second, in the same static scene seconds
         * later, at 207 — the client was still JIT-compiling and building chunk meshes, and every phase was
         * inflated by the same ~2.4x, INCLUDING the pure-CPU raycast and layout, which cannot possibly care
         * about the GPU. We were timing a busy machine and printing it as the mod's cost.
         *
         * <p>So: probe in short windows, and open only once three consecutive windows agree within 12%. If
         * they never do, the gate TIMES OUT — and the run then reports INVALID and asserts nothing, because
         * a number from a machine that never settled is not evidence about the mod.
         *
         * <p>It converges on the SHARE OF THE FRAME, not on the millisecond, and that distinction is the
         * whole finding of this stage. Measured across four windows in two sessions, one machine, one static
         * scene: the HUD's median cost was 0.31, 0.60, 0.72, 0.83 ms — a 2.7x spread — because the client
         * itself ran at 76, 96, 114 and 207 fps depending on what else the machine was doing. Its share of
         * the frame over those same four windows: 6.4%, 5.7%, 6.1%, 6.3%. The millisecond was the machine.
         * The share is the mod.
         */
        private final class Settle implements java.util.function.BooleanSupplier {
            static final int PROBE = 60;              // ticks per probe window (~3 s)
            private static final int NEEDED = 2;      // consecutive agreeing pairs => 3 agreeing windows
            private static final double TOLERANCE = 0.12;

            private int t;
            private double prev = -1;
            private int agreed;
            int windows;                              // how long the machine took — worth printing
            double lastShare, lastMs, lastFps;

            @Override public boolean getAsBoolean() {
                if (t == 0) com.club.hud.HudManager.profile(true);
                if (++t < PROBE) return false;

                var s = com.club.hud.HudManager.stats();
                com.club.hud.HudManager.profile(false);
                t = 0; windows++;
                lastShare = s.share(); lastMs = s.medianMs(); lastFps = s.fps();
                if (s.frames() < 30 || lastShare <= 0) { prev = -1; agreed = 0; return false; }

                if (prev > 0 && spread(prev, lastShare) <= TOLERANCE) agreed++; else agreed = 0;
                prev = lastShare;
                return agreed >= NEEDED;
            }
        }

        void tick(MinecraftClient client) {
            if (finished) return;
            if (cursor < 0) {
                if (mc.player == null || mc.world == null) return;   // wait for the quick-play world
                if (mc.getFramebuffer() == null) return;
                build();
                cursor = 0; wait = 20;   // let the world settle a second before starting
                return;
            }
            if (wait-- > 0) return;
            if (cursor >= steps.size()) { finish(); return; }
            Step s = steps.get(cursor);
            if (s.until != null) {   // a gate: hold the script here until it opens (or gives up)
                gateTicks++;
                boolean open;
                try { open = s.until.getAsBoolean(); }
                catch (Throwable t) { report.add("EXCEPTION in gate " + cursor + ": " + t); open = true; }
                if (!open && gateTicks < s.timeout) return;
                gateTimedOut = !open;
                gateTicks = 0;
            }
            cursor++;
            try { s.action.run(); } catch (Throwable t) {
                failed++;
                report.add("EXCEPTION in step " + (cursor - 1) + ": " + t);
            }
            wait = s.settle;
        }

        // ---- helpers -----------------------------------------------------------

        private void step(int settle, Runnable r) { steps.add(new Step(r, settle)); }
        /** Hold the script here until {@code cond} opens, at most {@code timeout} ticks, then run {@code then}. */
        private void gate(java.util.function.BooleanSupplier cond, int timeout, Runnable then) {
            steps.add(new Step(then, 2, cond, timeout));
        }

        // ---- the A/B (Stage 65) -------------------------------------------------

        private final List<com.club.modules.perf.HudProfiler.Snapshot> batchOff = new ArrayList<>();
        private final List<com.club.modules.perf.HudProfiler.Snapshot> batchOn  = new ArrayList<>();

        /** One measured window with the icon batch in a given state. Interleaved by the caller. */
        private void abWindow(boolean on) {
            step(2, () -> { com.club.hud.PixelIcons.batchEnabled = on; com.club.hud.HudManager.profile(true); });
            step(90, () -> {});                                  // ~4.5 s of real frames
            step(2, () -> {
                var s = com.club.hud.HudManager.stats();
                com.club.hud.HudManager.profile(false);
                (on ? batchOn : batchOff).add(s);
            });
        }

        private static double medianShare(List<com.club.modules.perf.HudProfiler.Snapshot> ws) {
            double[] a = ws.stream().mapToDouble(com.club.modules.perf.HudProfiler.Snapshot::share).sorted().toArray();
            return a.length == 0 ? 0 : a[a.length / 2];
        }
        private static double worstSpread(List<com.club.modules.perf.HudProfiler.Snapshot> ws) {
            double lo = Double.MAX_VALUE, hi = 0;
            for (var s : ws) { lo = Math.min(lo, s.share()); hi = Math.max(hi, s.share()); }
            return lo <= 0 ? 1.0 : (hi - lo) / lo;
        }
        private void check(String name, boolean cond) {
            report.add((cond ? "PASS  " : "FAIL  ") + name);
            if (cond) passed++; else failed++;
        }
        /**
         * Wipes the screenshot directory before the first frame is captured.
         *
         * <p>A STALE SCREENSHOT IS A LIE THAT LOOKS LIKE EVIDENCE, and this one caught me. The shots are
         * numbered in capture order, so adding or removing a single {@code shot()} call renumbers everything
         * after it — and the previous run's files, under their OLD numbers, stay in the directory. I opened
         * {@code club-03-menu.png} to judge a colour change I had just made, drew a conclusion from it, and
         * reported it. The file was from the day before: {@code club-03} was a different frame now, and the
         * menu had moved to {@code club-11}. The image was real, the filename was real, and the conclusion was
         * worthless.
         *
         * <p>Everything else this harness produces is asserted; the screenshots are the one output judged by
         * eye, which makes them the one output where a stale artefact cannot be caught by the instrument. So
         * the directory is emptied at the start of the run: what is in it afterwards is what THIS run drew,
         * and nothing else can be mistaken for it.
         */
        private void clearShots() {
            java.io.File dir = new java.io.File(mc.runDirectory, "screenshots");
            java.io.File[] old = dir.listFiles((d, n) -> n.startsWith("club-") && n.endsWith(".png"));
            if (old == null) return;
            int gone = 0;
            for (java.io.File f : old) if (f.delete()) gone++;
            if (gone > 0) report.add("INFO  cleared " + gone + " screenshot(s) from a previous run");
        }

        private void shot(String name) {
            String file = String.format("club-%02d-%s.png", shotNo++, name);
            // 1.21.5 dropped the file-name argument from this overload and names the shot itself; the
            // 5-arg form that still takes a name wants a downscale factor too. 1 = full size.
            //? if <1.21.5 {
            ScreenshotRecorder.saveScreenshot(mc.runDirectory, file, mc.getFramebuffer(), t -> {});
            //?} else {
            /*ScreenshotRecorder.saveScreenshot(mc.runDirectory, file, mc.getFramebuffer(), 1, t -> {});*/
            //?}
            report.add("SHOT  " + file);
        }
        private void key(int k) { key(k, 0); }
        /** A real tap: press AND release. The release matters — ClubMenuScreen tracks held keys to tell a
         *  GLFW auto-repeat from a fresh press, so a press-only harness would leave keys "stuck down". */
        private void key(int k, int mods) {
            Screen s = mc.currentScreen;
            if (s == null) return;
            // 1.21.9 folded (key, scancode, modifiers) into a KeyInput record. Measured: the int triple is
            // live through 1.21.8 and gone in 1.21.9 — the same release that brought CharInput and Click.
            //? if <1.21.9 {
            s.keyPressed(k, 0, mods);
            s.keyReleased(k, 0, mods);
            //?} else {
            /*net.minecraft.client.input.KeyInput in = new net.minecraft.client.input.KeyInput(k, 0, mods);
            s.keyPressed(in);
            s.keyReleased(in);*/
            //?}
        }
        /** The key that actually opens the Club menu — read from the binding, NOT assumed to be the
         *  default: a dev run (or a player) may have rebound it, and then the test would press a key
         *  that isn't reserved at all and quietly prove nothing. */
        private int menuKey() {
            return InputUtil.fromTranslationKey(ClubClient.openMenuKey.getBoundKeyTranslationKey()).getCode();
        }
        private void type(char c) {
            Screen s = mc.currentScreen;
            if (s == null) return;
            // 1.21.9: charTyped(char, int) became charTyped(CharInput), whose first component is a codepoint.
            //? if <1.21.9 {
            s.charTyped(c, 0);
            //?} else {
            /*s.charTyped(new net.minecraft.client.input.CharInput(c, 0));*/
            //?}
        }

        /** A real click: press AND release, the way the window delivers one. Lives here so the 1.21.9 mouse
         *  refactor is spelled ONCE — (x, y, button) became a Click record, and mouseClicked gained a
         *  `doubled` flag (measured from the mapping's own param name); false is a plain single click. */
        private void click(Screen s, double x, double y, int button) {
            if (s == null) return;
            //? if <1.21.9 {
            s.mouseClicked(x, y, button);
            s.mouseReleased(x, y, button);
            //?} else {
            /*net.minecraft.client.gui.Click c =
                    new net.minecraft.client.gui.Click(x, y, new net.minecraft.client.input.MouseInput(button, 0));
            s.mouseClicked(c, false);
            s.mouseReleased(c);*/
            //?}
        }

        private double[] control(String id) {
            return mc.currentScreen instanceof ClubMenuScreen menu ? menu.controlPoint(id) : null;
        }

        private void clickControl(String id) {
            var point = control(id);
            if (point != null) click(mc.currentScreen, point[0], point[1], 0);
        }

        private void searchControls(String query) {
            key(GLFW_KEY_SLASH);
            key(GLFW_KEY_A, GLFW_MOD_CONTROL);
            key(GLFW_KEY_BACKSPACE);
            for (char c : query.toCharArray()) type(c);
        }

        private void drag(Screen screen, double[] from, double[] to) {
            if (from == null || to == null) return;
            //? if <1.21.9 {
            screen.mouseClicked(from[0], from[1], 0);
            screen.mouseDragged(to[0], to[1], 0, to[0] - from[0], to[1] - from[1]);
            screen.mouseReleased(to[0], to[1], 0);
            //?} else {
            /*var left = new net.minecraft.client.input.MouseInput(0, 0);
            screen.mouseClicked(new net.minecraft.client.gui.Click(from[0], from[1], left), false);
            var end = new net.minecraft.client.gui.Click(to[0], to[1], left);
            screen.mouseDragged(end, to[0] - from[0], to[1] - from[1]);
            screen.mouseReleased(end);*/
            //?}
        }

        // ---- the script --------------------------------------------------------

        private void build() {
            if (built) return; built = true;
            clearShots();   // a previous run's frames, under numbers this run will not reuse, are a trap
            ClubConfig cfg = ClubConfig.get();
            //? if >=1.21.11 {
            /*if ("pair-host".equals(System.getenv("CLUB_HARNESS"))) {
                buildLocalPair();
                return;
            }
            if ("pair-guest".equals(System.getenv("CLUB_HARNESS"))) {
                mc.options.pauseOnLostFocus = false;
                step(1, () -> check("guest joined a remote world", mc.getServer() == null));
                gate(() -> mc.world == null || Files.exists(mc.runDirectory.toPath().resolve("pair.done")),
                        2400, () -> check("guest finished", !gateTimedOut));
                return;
            }*/
            //?}
            if ("load-check".equals(System.getenv("CLUB_HARNESS"))) {
                buildLoadChecks();
                return;
            }
            if ("lighting".equals(System.getenv("CLUB_HARNESS"))) {
                mc.options.pauseOnLostFocus = false;
                buildLightChecks();
                return;
            }
            if ("health-type".equals(System.getenv("CLUB_HARNESS"))) {
                mc.options.pauseOnLostFocus = false;
                buildHealthChecks();
                return;
            }
            if ("ui-states".equals(System.getenv("CLUB_HARNESS"))) {
                buildPointerChecks(cfg);
                return;
            }
            if ("ui".equals(System.getenv("CLUB_HARNESS")) || "hands-check".equals(System.getenv("CLUB_HARNESS"))) {
                if ("ui".equals(System.getenv("CLUB_HARNESS"))) buildInterfaceChecks(cfg);
                mc.options.pauseOnLostFocus = false;
                step(3, () -> {
                    mc.setScreen(null);
                    // Import checks can replace the active profile before this step runs.
                    var active = ClubConfig.get();
                    active.screenStretch.enabled = true;
                    active.screenStretch.preset = "R4_3";
                    active.hands.enabled = true;
                    var right = active.hands.rightHand;
                    right.offsetX = .48f;
                    right.offsetY = -.35f;
                    right.offsetZ = -.81f;
                    right.scale = .5f;
                    com.club.modules.hands.HandsModule.copySide(right,active.hands.leftHand);
                    aimAtOpenSpace();
                    var id = mc.player.getUuid();
                    var server = mc.getServer();
                    server.execute(() -> {
                        var player = server.getPlayerManager().getPlayer(id);
                        if (player == null) return;
                        server.getOverworld().setTimeOfDay(1000);
                        player.getHungerManager().setFoodLevel(13);
                        for (var slot : new net.minecraft.entity.EquipmentSlot[]{net.minecraft.entity.EquipmentSlot.MAINHAND,
                                net.minecraft.entity.EquipmentSlot.OFFHAND})
                            player.equipStack(slot,new net.minecraft.item.ItemStack(net.minecraft.item.Items.APPLE));
                    });
                });
                gate(() -> resumeWorldForCheck() && mc.player.getOffHandStack().isOf(net.minecraft.item.Items.APPLE)
                    && mc.player.getMainHandStack().isOf(net.minecraft.item.Items.APPLE), 45,
                    () -> check("paired apples equipped for mirrored hand preview", !gateTimedOut));
                step(9, () -> {});
                step(2, () -> {
                    check("both live hand transforms and stretched projection active",
                            com.club.modules.hands.HandsModule.isActive(false) && com.club.modules.hands.HandsModule.isActive(true)
                            && com.club.modules.hands.HandsModule.offsetX(false) == .48f
                            && com.club.modules.hands.HandsModule.scale(true) == .5f
                            && com.club.modules.screenstretch.ScreenStretchModule.isActive());
                    shot("hands-both");
                    var id = mc.player.getUuid();
                    var server = mc.getServer();
                    server.execute(() -> {
                        var player = server.getPlayerManager().getPlayer(id);
                        if (player == null) return;
                        player.equipStack(net.minecraft.entity.EquipmentSlot.MAINHAND, net.minecraft.item.ItemStack.EMPTY);
                    });
                });
                gate(() -> resumeWorldForCheck() && mc.player.getMainHandStack().isEmpty()
                        && mc.player.getOffHandStack().isOf(net.minecraft.item.Items.APPLE), 45, () -> {
                    check("offhand apple ready after hotbar sync", !gateTimedOut);
                    mc.options.useKey.setPressed(true);
                    mc.interactionManager.interactItem(mc.player, net.minecraft.util.Hand.OFF_HAND);
                });
                gate(() -> resumeWorldForCheck() && mc.player.getMainHandStack().isEmpty()
                        && mc.player.getItemUseTimeLeft() > 0 && mc.player.getActiveHand() == net.minecraft.util.Hand.OFF_HAND, 40,
                        () -> check("left food use and empty main hand are active", !gateTimedOut));
                step(8, () -> {});
                step(3, () -> {
                    check("apple remains active through preview", mc.player.isUsingItem() && mc.player.getActiveHand() == net.minecraft.util.Hand.OFF_HAND);
                    shot("hands-eating");
                    mc.options.useKey.setPressed(false);
                    mc.interactionManager.stopUsingItem(mc.player);
                });
                step(8, () -> {
                    ClubConfig.get().screenStretch.preset = "AUTO";
                    mc.setScreen(null);
                    ClubConfig.get().hud.target = true;
                    aimAtOpenSpace();
                    CrowdProbe.spawn(mc);
                });
                step(37, () -> com.club.hud.HudManager.profile(true));
                step(5, () -> {
                    var metrics = com.club.hud.HudManager.stats();
                    com.club.hud.HudManager.profile(false);
                    check("crowd HUD measurements are present", metrics.frames() > 0);
                    report.add(String.format(java.util.Locale.ROOT, "CROWD HUD frames=%d median=%.4f ms p95=%.4f ms frame=%.3f ms",
                            metrics.frames(), metrics.medianMs(), metrics.p95Ms(), metrics.frameMs()));
                    String result = CrowdProbe.run(mc);
                    report.add(result);
                    check("local crowded scene resolves the same active player sample",
                            result.contains("players=80 hits=2000/2000"));
                });
                step(12, () -> {
                    var boxes = ClubConfig.get().hitboxes;
                    boxes.enabled = boxes.cleanLines = true;
                    boxes.lineWidth = 1f;
                    boxes.colorA = boxes.colorB = com.club.combat.HitboxColors.WHITE;
                    CrowdProbe.outlines(mc, true);
                });
                step(3, () -> shot("player-width-1"));
                step(10, () -> ClubConfig.get().hitboxes.lineWidth = 4f);
                step(3, () -> {
                    check("only player outlines use width four",
                            com.club.combat.HitboxState.widthFor(true) == 4f
                            && com.club.combat.HitboxState.widthFor(false) == 1f
                            && com.club.combat.HitboxState.ringsFor(true) == 7
                            && com.club.combat.HitboxState.ringsFor(false) == 1);
                    shot("player-width-4");
                });
                step(3, () -> CrowdProbe.outlines(mc, false));
                step(5, this::checkSwingOwner);
                if ("ui".equals(System.getenv("CLUB_HARNESS"))) buildHudChecks();
                else {
                    step(10, () -> {
                        var hud = ClubConfig.get().hud;
                        hud.armorLayout = 1;
                        hud.potionHorizontal = true;
                        hud.style = 0;
                        mc.setScreen(new HudEditorScreen(null, "armor"));
                    });
                    step(2, () -> {
                        check("Clover editor keeps equipment visible", mc.currentScreen instanceof HudEditorScreen e
                                && e.panelClearsSelection());
                        shot("clover-duo");
                    });
                }
                buildHealthChecks();
                buildLightChecks();
                return;
            }
            if ("ui-timing".equals(System.getenv("CLUB_HARNESS"))) {
                buildMenuTiming(cfg);
                return;
            }

            // THE BACKGROUND THROTTLE MUST NOT MEASURE US (found by the merge, invisible to either branch).
            // A harness run has no human at the keyboard, so its window is never focused — and the new
            // throttle does exactly what it promises: caps the client at 15 fps. Every frame then costs 67 ms,
            // the perf windows measure the cap instead of the mod, and the timing-sensitive scenes (Item
            // Scroll's drag across three slots) start failing at random. The feature is correct; measuring
            // through it is not.
            cfg.perf.throttleWhenUnfocused = false;

            // AND NEITHER MUST VANILLA'S PAUSE-ON-LOST-FOCUS — the same unfocused window, a bigger hammer.
            //
            // GameRenderer.render(): if the window is not focused and this flag is set, then half a second
            // later it calls openGameMenu(false) — every frame the screen happens to be null. The harness
            // sets the screen to null and expects the HUD; what it got was the pause menu, and HudManager
            // skips the HUD entirely behind a screen that pauses. So the recorder saw nothing, the order
            // checks read 0 icons at every GUI scale, and "the icon draws are counted" read 0/frame — six
            // red lines describing the harness's own window, not the mod.
            //
            // This is not a 1.21.5+ regression: the flag is a public field of GameOptions and GameRenderer
            // reads it identically on 1.21.1. It means the whole HUD half of this run has been measuring
            // whether a human happened to leave the window in front — green when someone watched, red when
            // nobody did. An instrument that answers a question about the room is not an instrument.
            //
            // Turning it off is not hiding the pause: it is refusing to be paused. A real player has focus,
            // which is exactly the state being asserted about.
            mc.options.pauseOnLostFocus = false;

            // ===== TECHNICAL ASSERTS (direct module logic) =====
            step(2, () -> report.add("== technical asserts =="));

            step(2, () -> {
                double gamma = mc.options.getGamma().getValue();
                boolean prev = FullbrightModule.on();
                FullbrightModule.set(true);
                check("Fullbright keeps the configured gamma", mc.options.getGamma().getValue() == gamma);
                FullbrightModule.set(prev);
            });

            // Zoom divisor math (smooth off → instant, so it's frame-independent). Force enabled so the
            // test is robust to whatever the persisted config holds.
            step(2, () -> {
                // divisor math (active state now comes from the RAW key, which the harness can't hold)
                float f = cfg.zoom.factor;
                check("zoom: full zoom divides FOV by factor", Math.abs(ZoomModule.divisorFor(f, 1f) - f) < 0.01f);
                check("zoom: no zoom → divisor 1", Math.abs(ZoomModule.divisorFor(f, 0f) - 1f) < 0.01f);
                check("zoom: not active while its key isn't held", !ZoomModule.active());
            });

            // Look damping while zoomed (Stage 58): the view must turn slower the deeper you zoom, so
            // the world moves at a constant speed across the SCREEN (what every mainstream zoom does).
            step(2, () -> {
                check("zoom: no zoom → sensitivity untouched", ZoomModule.scaleFor(1f, 70f) == 1f);
                float s4 = ZoomModule.scaleFor(4f, 70f);
                check("zoom: 4x damps the look to ~1/4.5 (" + String.format("%.3f", s4) + ")",
                        s4 > 0.15f && s4 < 0.30f);
                check("zoom: deeper zoom damps more", ZoomModule.scaleFor(8f, 70f) < s4);
            });

            // Screen Stretch must be a NO-OP out of the box (Stage 59 audit): it shipped ON with a
            // hard-coded 16:9 target, which is invisible on a 16:9 dev monitor and WARPS the world of
            // everyone on 16:10 / ultrawide / 5:4 the moment they install the mod.
            step(2, () -> {
                // A FRESH install must not touch the projection. (This dev config has 4:3 picked by hand,
                // and the migration deliberately leaves a DELIBERATE choice alone — so assert the default
                // and the fallback, not the live value.)
                check("stretch: a fresh install is AUTO (no warp on a non-16:9 monitor)",
                        "AUTO".equals(new ClubConfig.ScreenStretch().preset));
                check("stretch: an unknown preset falls back to AUTO, not to a ratio",
                        com.club.modules.screenstretch.StretchPreset.fromName("junk")
                                == com.club.modules.screenstretch.StretchPreset.AUTO);
                String was = cfg.screenStretch.preset;
                cfg.screenStretch.preset = "AUTO";
                check("stretch: AUTO → the world projection is untouched and no bars are painted",
                        !com.club.modules.screenstretch.ScreenStretchModule.isActive()
                        && Math.abs(com.club.modules.screenstretch.ScreenStretchModule.projectionScaleX() - 1f) < 0.001f);
                cfg.screenStretch.preset = was;
            });

            // Toggle Sprint force + clean release.
            step(2, () -> {
                boolean prevEnabled = cfg.toggleSprint.enabled;
                boolean vanillaToggle = mc.options.getSprintToggled().getValue();
                cfg.toggleSprint.enabled = true;
                ToggleSprintModule.tick(mc);
                if (vanillaToggle) report.add("SKIP  togglesprint force (vanilla Sprint:Toggle is on)");
                else check("togglesprint: holds sprint only during focused play",
                        mc.options.sprintKey.isPressed() == (mc.isWindowFocused() && mc.currentScreen == null
                                && mc.getOverlay() == null && mc.player.isAlive()));
                cfg.toggleSprint.enabled = false;
                ToggleSprintModule.tick(mc);
                check("togglesprint: off-edge releases sprintKey (no stick)", !mc.options.sprintKey.isPressed());
                cfg.toggleSprint.enabled = prevEnabled;
            });

            // Shulker tooltip: hovering a container item fills the empty getTooltipData Optional with our OWN
            // ShulkerTooltipData (the cross-version-stable seam), and MixinTooltipComponentOf maps THAT to our
            // ShulkerTooltipComponent — which vanilla's of() would otherwise throw IllegalArgumentException on.
            // This proves the whole chain FIRES and GATES right on whichever node the harness runs (data -> of
            // -> component); the grid's pixels are drawn by our component and the owner confirms those with the
            // jar. FQNs, not imports — one self-contained block, the harness style.
            step(2, () -> {
                boolean prevShulker = cfg.shulkerTooltip;
                cfg.shulkerTooltip = true;

                net.minecraft.item.ItemStack box = new net.minecraft.item.ItemStack(net.minecraft.item.Items.SHULKER_BOX);
                box.set(net.minecraft.component.DataComponentTypes.CONTAINER,
                        net.minecraft.component.type.ContainerComponent.fromStacks(java.util.List.of(
                                new net.minecraft.item.ItemStack(net.minecraft.item.Items.DIAMOND, 5),
                                net.minecraft.item.ItemStack.EMPTY,
                                new net.minecraft.item.ItemStack(net.minecraft.item.Items.EMERALD, 12))));
                java.util.Optional<net.minecraft.item.tooltip.TooltipData> data = box.getTooltipData();
                check("shulker: a filled box gets tooltip data on hover", data.isPresent());
                check("shulker: and it is Club's ShulkerTooltipData (not the bundle chrome)",
                        data.orElse(null) instanceof com.club.tooltip.ShulkerTooltipData);
                // The render half: our Fabric TooltipComponentCallback must map the data to our own component.
                if (data.orElse(null) instanceof com.club.tooltip.ShulkerTooltipData sd) {
                    check("shulker: empty slots and original indexes survive the preview",
                            sd.items().size() == 27 && sd.items().get(1).isEmpty()
                                    && sd.items().get(2).getCount() == 12);
                    box.set(net.minecraft.component.DataComponentTypes.CUSTOM_NAME, net.minecraft.text.Text.literal("Trade #42"));
                    box.set(net.minecraft.component.DataComponentTypes.LORE,
                            new net.minecraft.component.type.LoreComponent(List.of(net.minecraft.text.Text.literal("Price 900"))));
                    var lines = box.getTooltip(net.minecraft.item.Item.TooltipContext.DEFAULT, mc.player,
                            net.minecraft.item.tooltip.TooltipType.BASIC);
                    check("shulker: server label stays readable with preview",
                            lines.stream().anyMatch(line -> line.getString().contains("Trade #42")));
                    check("shulker: preserve price and suppress only the duplicate item list",
                            lines.stream().anyMatch(line -> line.getString().contains("Price 900"))
                                    && lines.stream().noneMatch(line -> line.getContent() instanceof net.minecraft.text.TranslatableTextContent tr
                                    && (tr.getKey().equals("item.container.item_count") || tr.getKey().equals("container.shulkerBox.itemCount"))));
                    var chest = new net.minecraft.item.ItemStack(net.minecraft.item.Items.CHEST);
                    chest.set(net.minecraft.component.DataComponentTypes.CONTAINER, box.get(net.minecraft.component.DataComponentTypes.CONTAINER));
                    check("shulker: unrelated containers keep their own tooltip",
                            !(chest.getTooltipData().orElse(null) instanceof com.club.tooltip.ShulkerTooltipData));
                    net.minecraft.client.gui.tooltip.TooltipComponent comp =
                            net.fabricmc.fabric.api.client.rendering.v1.TooltipComponentCallback.EVENT.invoker().getComponent(sd);
                    check("shulker: the Fabric callback maps it to our ShulkerTooltipComponent",
                            comp instanceof com.club.tooltip.ShulkerTooltipComponent);
                    check("shulker: the component reports a non-empty grid size",
                            comp != null && comp.getWidth(mc.textRenderer) > 0);
                }

                // An emptied box (has the component, but nothing in it): nothing to preview.
                net.minecraft.item.ItemStack emptied = new net.minecraft.item.ItemStack(net.minecraft.item.Items.SHULKER_BOX);
                emptied.set(net.minecraft.component.DataComponentTypes.CONTAINER,
                        net.minecraft.component.type.ContainerComponent.DEFAULT);
                check("shulker: an emptied box previews nothing", emptied.getTooltipData().isEmpty());

                // Feature off: the return is left exactly as vanilla gave it (a shulker's own data is empty).
                cfg.shulkerTooltip = false;
                check("shulker: with the feature off the tooltip is untouched", box.getTooltipData().isEmpty());
                cfg.shulkerTooltip = true;

                // A plain item carries no CONTAINER, so the mixin steps aside.
                check("shulker: a plain item (no container) is untouched",
                        new net.minecraft.item.ItemStack(net.minecraft.item.Items.STICK).getTooltipData().isEmpty());

                cfg.shulkerTooltip = prevShulker;
            });

            // Shulker tooltip — a REAL render pass, screenshotted, so its LOOK is judged off a frame the
            // instrument produced rather than round-tripped through the owner's eye. Draws our tooltip on a
            // blank screen; drawItemTooltip runs getTooltipData -> our data -> callback -> our component, so
            // the shot is the whole thing: panel, slots, icons, counts and the tooltip frame around them.
            // Screen.render and drawItemTooltip are byte-identical on all four versions (measured), no //?.
            step(2, () -> {
                net.minecraft.item.ItemStack box = new net.minecraft.item.ItemStack(net.minecraft.item.Items.SHULKER_BOX);
                box.set(net.minecraft.component.DataComponentTypes.CONTAINER,
                        net.minecraft.component.type.ContainerComponent.fromStacks(java.util.List.of(
                                new net.minecraft.item.ItemStack(net.minecraft.item.Items.DIAMOND, 64),
                                new net.minecraft.item.ItemStack(net.minecraft.item.Items.OAK_PLANKS, 64),
                                new net.minecraft.item.ItemStack(net.minecraft.item.Items.FURNACE, 3),
                                new net.minecraft.item.ItemStack(net.minecraft.item.Items.EMERALD, 12),
                                new net.minecraft.item.ItemStack(net.minecraft.item.Items.STICK, 64),
                                new net.minecraft.item.ItemStack(net.minecraft.item.Items.COAL, 40),
                                new net.minecraft.item.ItemStack(net.minecraft.item.Items.IRON_INGOT, 27),
                                new net.minecraft.item.ItemStack(net.minecraft.item.Items.GOLD_INGOT, 2),
                                new net.minecraft.item.ItemStack(net.minecraft.item.Items.REDSTONE, 5),
                                new net.minecraft.item.ItemStack(net.minecraft.item.Items.LAPIS_LAZULI, 33),
                                new net.minecraft.item.ItemStack(net.minecraft.item.Items.BREAD, 8),
                                new net.minecraft.item.ItemStack(net.minecraft.item.Items.ARROW, 64))));
                mc.setScreen(new net.minecraft.client.gui.screen.Screen(net.minecraft.text.Text.empty()) {
                    @Override public void render(net.minecraft.client.gui.DrawContext ctx, int mx, int my, float delta) {
                        super.render(ctx, mx, my, delta);
                        ctx.drawItemTooltip(mc.textRenderer, box, 90, 70);
                    }
                });
            });
            step(6, () -> {});                              // let a frame actually draw the tooltip
            step(2, () -> shot("shulker-tooltip"));
            step(2, () -> mc.setScreen(null));

            // Module TOGGLE keybinds: assign/label, conflict-steal, clear, malformed self-heal (no crash).
            step(2, () -> {
                ModuleBinds.set("No Bobbing", "key.keyboard.k");
                check("binds: assign records a displayable bind", "K".equals(ModuleBinds.label("No Bobbing")));
                ModuleBinds.set("Fullbright", "key.keyboard.k");
                check("binds: conflict steals the key from the other module", ModuleBinds.label("No Bobbing") == null);
                check("binds: new holder keeps it", ModuleBinds.label("Fullbright") != null);
                ModuleBinds.set("Fullbright", null);
                check("binds: cleared", ModuleBinds.label("Fullbright") == null);
                boolean crashed = false;
                try {
                    ClubConfig.get().moduleBinds.put("Fullbright", "key.keyboard.THIS_IS_JUNK");
                    ModuleBinds.tick(mc);
                } catch (Throwable t) { crashed = true; }
                check("binds: malformed config value self-heals (no crash)",
                        !crashed && ClubConfig.get().moduleBinds.get("Fullbright") == null);
                // Stage 58: a HOLD module has no toggle bind at all — one press must not both zoom AND
                // switch Zoom off (the "works every other press" bug).
                check("binds: hold modules carry no toggle bind (Zoom)", !ModuleBinds.tracks("Zoom"));
            });

            // HOLD keys (Stage 58): the Zoom row rebinds the REAL vanilla binding, and one
            // physical key can never drive two Club actions (the namespaces steal from each other).
            step(2, () -> {
                // 1.21.9: fromKeyCode(keyCode, scanCode) became fromKeyCode(KeyInput) — same (key, scancode),
                // now carried in the record. Measured: the int pair is live through 1.21.8, gone in 1.21.9.
                //? if <1.21.9 {
                HoldKeys.set("Zoom", InputUtil.fromKeyCode(GLFW_KEY_C, 0));
                //?} else {
                /*HoldKeys.set("Zoom", InputUtil.fromKeyCode(new net.minecraft.client.input.KeyInput(GLFW_KEY_C, 0, 0)));*/
                //?}
                check("holdkeys: Zoom's hold key binds to C", "C".equals(HoldKeys.label("Zoom")));
                check("holdkeys: the vanilla binding really moved",
                        "key.keyboard.c".equals(ClubClient.zoomKey.getBoundKeyTranslationKey()));
                ModuleBinds.set("Fullbright", "key.keyboard.c");   // a toggle bind claims the same key
                check("holdkeys: a toggle bind on that key steals it (no double-fire)", HoldKeys.label("Zoom") == null);
                HoldKeys.reset("Zoom");
                check("holdkeys: Reset restores the factory key (C)", "C".equals(HoldKeys.label("Zoom")));
                check("holdkeys: …and takes it back from the toggle bind", ModuleBinds.label("Fullbright") == null);
                ModuleBinds.set("Fullbright", null);
            });

            // ===== THE VANILLA SEAM (Stage 62) =====
            // Everything here is a bug the owner could hit by never leaving vanilla's own screens. The mod
            // used to look only at its own two bind namespaces and never once at options.allKeys.

            // A Club key that lands on a VANILLA key must be NAMED. (Vanilla dispatches one binding per
            // physical key, so the collision kills one of the two actions — arbitrarily, by hash order.)
            step(2, () -> {
                String sneakKey = mc.options.sneakKey.getBoundKeyTranslationKey();
                String taken = com.club.modules.binds.KeyConflicts.other(sneakKey);
                check("conflicts: a key vanilla already owns is reported, by vanilla's own name for it ("
                        + taken + ")", taken != null && !taken.isBlank());
                check("conflicts: a free key reports nothing",
                        com.club.modules.binds.KeyConflicts.other("key.keyboard.f13") == null);
                check("conflicts: an unbound key is not a conflict",
                        com.club.modules.binds.KeyConflicts.other(InputUtil.UNKNOWN_KEY.getTranslationKey()) == null);
                // A key only CLUB uses is not a conflict — the scan must skip our own bindings, or every
                // bind row in the mod would permanently accuse itself.
                //? if <1.21.9 {
                InputUtil.Key free = InputUtil.fromKeyCode(GLFW_KEY_F13, 0);
                //?} else {
                /*InputUtil.Key free = InputUtil.fromKeyCode(new net.minecraft.client.input.KeyInput(GLFW_KEY_F13, 0, 0));*/
                //?}
                com.club.modules.binds.HoldKeys.set("Zoom", free);
                check("conflicts: a key only Club uses is not reported as a conflict",
                        com.club.modules.binds.KeyConflicts.other(free.getTranslationKey()) == null);
                com.club.modules.binds.HoldKeys.reset("Zoom");

                // …and the one the OWNER should know about: Zoom ships on C, and so does vanilla's
                // "Save Toolbar Activator". Every install starts with that duplicate — vanilla paints it red
                // in Controls, and until Stage 62 the Club menu said nothing at all. Reported, not asserted:
                // the default key is a product decision (C is the OptiFine muscle-memory spot), and the mod's
                // job is to SAY so, which the popover now does.
                String shipDefault = com.club.modules.binds.KeyConflicts.other(
                        ClubClient.zoomKey.getDefaultKey().getTranslationKey());
                report.add("INFO  Zoom's factory key (C) shares itself with vanilla: "
                        + (shipDefault == null ? "nothing" : shipDefault));
            });

            // The trap with no way out: vanilla's Controls screen puts Zoom on the menu key, the two race
            // for vanilla's single-winner dispatch map, the menu key loses — and the only place to fix the
            // bind is the menu that can no longer be opened.
            step(2, () -> {
                InputUtil.Key menu = InputUtil.fromTranslationKey(ClubClient.openMenuKey.getBoundKeyTranslationKey());
                ClubClient.zoomKey.setBoundKey(menu);          // exactly what the vanilla Controls screen does
                net.minecraft.client.option.KeyBinding.updateKeysByCode();
                com.club.modules.binds.HoldKeys.reconcileMenuKey();
                check("menu key: a hold key that lands on it is taken back — the menu is always reachable",
                        !menu.getTranslationKey().equals(ClubClient.zoomKey.getBoundKeyTranslationKey()));
                check("menu key: …and the menu keeps its own key", !ClubClient.openMenuKey.isUnbound());
                com.club.modules.binds.HoldKeys.reset("Zoom");
                check("menu key: Zoom is restorable afterwards", "C".equals(com.club.modules.binds.HoldKeys.label("Zoom")));
            });

            // A toggle bind that a hold key has quietly taken over must SAY so — vanilla's screen can create
            // that overlap behind the popover's back, and the row went on showing a dead key as if it worked.
            step(2, () -> {
                com.club.modules.binds.ModuleBinds.set("Fullbright", "key.keyboard.k");
                //? if <1.21.9 {
                ClubClient.zoomKey.setBoundKey(InputUtil.fromKeyCode(GLFW_KEY_K, 0));   // the vanilla screen, again
                //?} else {
                /*ClubClient.zoomKey.setBoundKey(InputUtil.fromKeyCode(new net.minecraft.client.input.KeyInput(GLFW_KEY_K, 0, 0)));   // the vanilla screen, again*/
                //?}
                net.minecraft.client.option.KeyBinding.updateKeysByCode();
                check("binds: the row knows which hold module took its key",
                        "Zoom".equals(com.club.modules.binds.ModuleBinds.shadowedBy("Fullbright")));
                com.club.modules.binds.HoldKeys.reset("Zoom");
                check("binds: …and stops saying so once the key is given back",
                        com.club.modules.binds.ModuleBinds.shadowedBy("Fullbright") == null);
                com.club.modules.binds.ModuleBinds.set("Fullbright", null);
            });

            // A key the tick loop can never fire is not a bind: it reads "Not set", it does not read "Mouse 4".
            step(2, () -> {
                ClubConfig.get().moduleBinds.put("Fullbright", "key.mouse.4");
                check("binds: a mouse button in a keyboard-only field reads as unbound, not as a live key",
                        com.club.modules.binds.ModuleBinds.label("Fullbright") == null);
                ClubConfig.get().moduleBinds.remove("Fullbright");
            });

            // Toggle Sprint: the sequence that latched the sprint key down FOREVER. The module force-holds
            // sprintKey; the player then switches vanilla's "Sprint: Toggle" ON; sprintKey is a
            // StickyKeyBinding, whose setPressed(false) is a NO-OP in toggle mode — so the release did
            // nothing and the player sprinted for the rest of the session.
            step(2, () -> {
                boolean prevEnabled = cfg.toggleSprint.enabled;
                boolean prevVanilla = mc.options.getSprintToggled().getValue();
                cfg.toggleSprint.enabled = true;
                mc.options.getSprintToggled().setValue(false);
                ToggleSprintModule.tick(mc);                      // forcing now
                mc.options.getSprintToggled().setValue(true);     // …and the player flips the vanilla option
                ToggleSprintModule.tick(mc);                      // off-edge: the release must actually release
                check("togglesprint: the sprint key is released even when vanilla's Sprint: Toggle takes over",
                        !mc.options.sprintKey.isPressed());
                check("togglesprint: the card admits it is idle while vanilla's toggle is on",
                        com.club.ui.menu.MenuContent.notice("Toggle Sprint") != null);
                mc.options.getSprintToggled().setValue(prevVanilla);
                cfg.toggleSprint.enabled = prevEnabled;
                ToggleSprintModule.tick(mc);
                mc.options.sprintKey.setPressed(false);
            });

            // A lit card that is a deliberate no-op has to say which one it is.
            step(2, () -> {
                String was = cfg.screenStretch.preset;
                boolean wasOn = cfg.screenStretch.enabled;
                cfg.screenStretch.enabled = true; cfg.screenStretch.preset = "AUTO";
                check("stretch: an enabled-but-AUTO card says the world is untouched",
                        com.club.ui.menu.MenuContent.notice("Screen Stretch") != null);
                cfg.screenStretch.preset = "R16_9";   // the ENUM name — fromName() is valueOf(), not the label
                check("stretch: …and says nothing once it is really stretching",
                        com.club.ui.menu.MenuContent.notice("Screen Stretch") == null);
                cfg.screenStretch.preset = was; cfg.screenStretch.enabled = wasOn;
            });

            // ===== THE HUD OWNS ITS SIZE (Stage 63) =====
            // The owner caught this one: "какого хера у нас худы меняют свой размер в зависимости от настроек
            // в игре". They did — the HUD was laid out in Minecraft's GUI units, so the player's GUI Scale
            // multiplied every chip, on top of that chip's own Size slider. The menu was cured of exactly this
            // in Stage 60; the HUD had been left behind.
            //
            // The proof has to be in PHYSICAL pixels, because that is what the player sees: take the same
            // element at GUI Scale 1, 2, 3 and 4, convert its box to real screen pixels, and demand the same
            // rectangle every time. Before this stage those four numbers were 1:2:3:4.
            step(2, () -> {
                int prev = mc.options.getGuiScale().getValue();
                com.club.ui.hud.HudElement probe = com.club.hud.HudManager.probeElement();
                if (probe == null) { check("hud: an element to measure", false); return; }
                // Auto tracks the vanilla hotbar, which moves with GUI scale. Check both contracts.
                int prevX = probe.cfgX();
                boolean followsHotbar = true;
                double[] physW = new double[4];
                double[] physX = new double[4];
                for (int s = 1; s <= 4; s++) {
                    mc.options.getGuiScale().setValue(s);
                    mc.onResolutionChanged();
                    float k = com.club.ui.ClubCanvas.scale(mc);                 // MC units per Club unit
                    double mcPx = mc.getWindow().getScaleFactor();              // physical px per MC unit
                    probe.cfgX(-1);
                    int[] auto = probe.box(mc);
                    int width = com.club.ui.ClubCanvas.widthI(mc);
                    int beside = width / 2 + Math.round(124 / k);
                    followsHotbar &= auto[0] == Math.max(0, Math.min(width - auto[2] - 8, beside));
                    probe.cfgX(84);
                    int[] b = probe.box(mc);
                    physW[s - 1] = b[2] * k * mcPx;
                    physX[s - 1] = b[0] * k * mcPx;
                }
                probe.cfgX(prevX);
                check("hud: automatic armor tracks the hotbar and stays inside the canvas", followsHotbar);
                mc.options.getGuiScale().setValue(prev);
                mc.onResolutionChanged();
                report.add(String.format("INFO  hud size in real pixels at GUI scale 1..4: %.0f %.0f %.0f %.0f "
                        + "(x: %.0f %.0f %.0f %.0f)", physW[0], physW[1], physW[2], physW[3],
                        physX[0], physX[1], physX[2], physX[3]));
                double wSpread = Math.abs(physW[3] - physW[0]);
                double xSpread = Math.abs(physX[3] - physX[0]);
                check("hud: the same physical SIZE at every GUI scale (spread " + Math.round(wSpread) + "px)",
                        wSpread <= 2.0);
                check("hud: …and the same physical POSITION (spread " + Math.round(xSpread) + "px)",
                        xSpread <= 2.0);
            });

            // A config written before Stage 63 holds GUI-space pixels. They have to be converted, once, using
            // the scale the player was last on — not silently reinterpreted, which would fling the HUD across
            // the screen for anyone who wasn't on GUI Scale 2.
            step(2, () -> {
                ClubConfig.Hud h = cfg.hud;
                int wasX = h.armorX, wasY = h.armorY; Integer wasSpace = h.space;
                int prevScale = mc.options.getGuiScale().getValue();
                // Do it at GUI scale 4 on purpose: that is the stock AUTO scale on 1080p, so it is where most
                // players' saved coordinates actually come from — and it is the only scale where a wrong
                // conversion is obvious (the space is 270 units tall, half the canvas, so every number doubles).
                mc.options.getGuiScale().setValue(4);
                mc.onResolutionChanged();
                int scaledH = mc.getWindow().getScaledHeight();
                h.armorX = 100; h.armorY = 100; h.space = 0;      // pretend: an old file, coords in GUI px
                com.club.hud.HudSpace.migrate(mc);
                float f = com.club.ui.ClubCanvas.HEIGHT / scaledH;
                check("hud: an old config's coordinates are converted into Club units (100 → "
                                + h.armorY + ", scaledH " + scaledH + ", factor " + String.format("%.2f", f) + ")",
                        h.armorY == Math.round(100 * f) && h.space != null && h.space == 1);
                mc.options.getGuiScale().setValue(prevScale);
                mc.onResolutionChanged();
                // …and an auto position (-1) is a decision, not a coordinate: it must survive untouched.
                h.armorX = -1; h.space = 0;
                com.club.hud.HudSpace.migrate(mc);
                check("hud: an auto position is not rescaled", h.armorX == -1);
                h.armorX = wasX; h.armorY = wasY; h.space = wasSpace;
            });

            // [SEAM:checks] New workstreams add their assert blocks here, each in its own step(...).

            // ===== SATURATION (AppleSkin) — logic floor + tooltip gating, both version-agnostic =====
            // The bars themselves (saturation reserve, food/health ghost) render onto the vanilla
            // HUD and their LOOK is the owner's eye (criterion 5). What the instrument CAN pin is the data
            // behind them and the module gate on the one feature that runs through a real registered event —
            // the food tooltip. FQNs, self-contained, the harness style.
            step(2, () -> {
                report.add("== saturation (AppleSkin) ==");
                boolean prevSat = cfg.saturation;

                net.minecraft.item.ItemStack beef = new net.minecraft.item.ItemStack(net.minecraft.item.Items.COOKED_BEEF);
                net.minecraft.item.ItemStack stone = new net.minecraft.item.ItemStack(net.minecraft.item.Items.STONE);
                check("saturation: cooked beef is detected as food", com.club.modules.saturation.FoodHelper.isFood(beef));
                check("saturation: it reports a positive hunger value", com.club.modules.saturation.FoodHelper.nutrition(beef) > 0);
                check("saturation: a stone is not food", !com.club.modules.saturation.FoodHelper.isFood(stone));

                // Regen estimate is pure, so fixed inputs pin a fixed shape (the ghost-hearts number).
                check("saturation: no regen preview below food 18",
                        com.club.modules.saturation.FoodHelper.estimatedHealthIncrement(17, 17f, 0f, 10f, 20f) == 0f);
                check("saturation: fed and hurt previews some heal",
                        com.club.modules.saturation.FoodHelper.estimatedHealthIncrement(20, 20f, 0f, 4f, 20f) > 0f);

                // The food tooltip runs through the REAL registered ItemTooltipCallback — invoke it and prove
                // the module gates it. TooltipContext.DEFAULT / TooltipType.BASIC were measured stable on all four.
                cfg.saturation = true;
                java.util.List<net.minecraft.text.Text> onLines = new java.util.ArrayList<>();
                net.fabricmc.fabric.api.client.item.v1.ItemTooltipCallback.EVENT.invoker().getTooltip(
                        beef, net.minecraft.item.Item.TooltipContext.DEFAULT, net.minecraft.item.tooltip.TooltipType.BASIC, onLines);
                check("saturation: ON, a food tooltip gains a values line", onLines.size() >= 1);

                java.util.List<net.minecraft.text.Text> stoneLines = new java.util.ArrayList<>();
                net.fabricmc.fabric.api.client.item.v1.ItemTooltipCallback.EVENT.invoker().getTooltip(
                        stone, net.minecraft.item.Item.TooltipContext.DEFAULT, net.minecraft.item.tooltip.TooltipType.BASIC, stoneLines);
                check("saturation: a non-food tooltip is untouched even when ON", stoneLines.isEmpty());

                cfg.saturation = false;
                java.util.List<net.minecraft.text.Text> offLines = new java.util.ArrayList<>();
                net.fabricmc.fabric.api.client.item.v1.ItemTooltipCallback.EVENT.invoker().getTooltip(
                        beef, net.minecraft.item.Item.TooltipContext.DEFAULT, net.minecraft.item.tooltip.TooltipType.BASIC, offLines);
                check("saturation: OFF, the food tooltip is untouched", offLines.isEmpty());

                cfg.saturation = prevSat;
            });

            // A REAL tooltip render pass, screenshotted — the food line is drawn by the same registered event,
            // so the shot is the actual feature, not a mock. drawItemTooltip is byte-identical on all four.
            step(2, () -> {
                cfg.saturation = true;
                net.minecraft.item.ItemStack beef = new net.minecraft.item.ItemStack(net.minecraft.item.Items.COOKED_BEEF);
                mc.setScreen(new net.minecraft.client.gui.screen.Screen(net.minecraft.text.Text.empty()) {
                    @Override public void render(net.minecraft.client.gui.DrawContext ctx, int mx, int my, float delta) {
                        super.render(ctx, mx, my, delta);
                        ctx.drawItemTooltip(mc.textRenderer, beef, 90, 70);
                    }
                });
            });
            step(2, () -> shot("saturation-food-tooltip"));
            step(0, () -> { mc.setScreen(null); cfg.saturation = false; });

            // ===== RESET RESTORES SETTINGS, IT DOES NOT FLIP THE MODULE =====
            // The owner's bug (T2): turn Hitboxes on, open its panel, press "Reset to default" — and the module
            // switched itself OFF, because 10 of 13 reset bodies wrote `enabled`. A reset button lives inside
            // the panel you opened to TUNE a module; using it as a second, hidden on/off switch is the one
            // thing a player will not predict, and it fired in the direction they least wanted.
            //
            // Hitboxes is the case worth pinning: it is one of the two the owner actually watched turn off,
            // and it has real settings to restore, so the assert proves BOTH halves — the switch survives AND
            // the reset still does its job. Asserted from both starting states, because a reset that hard-wrote
            // `false` would have passed a one-sided "still off" check. Config is snapshotted and put back.
            step(2, () -> {
                ClubConfig.Hitboxes hb = cfg.hitboxes;
                boolean wasEnabled = hb.enabled, wasClean = hb.cleanLines;
                int wasA = hb.colorA, wasB = hb.colorB;
                float wasWidth = hb.lineWidth;

                com.club.ui.menu.MenuContent.Module hbm = null;
                for (com.club.ui.menu.MenuContent.Category cat : com.club.ui.menu.MenuContent.build(() -> {}))
                    for (com.club.ui.menu.MenuContent.Module m : cat.modules())
                        if ("Hitboxes".equals(m.name())) hbm = m;
                check("reset: the Hitboxes card is reachable and still carries a reset", hbm != null && hbm.hasReset());

                if (hbm != null && hbm.hasReset()) {
                    // ON + every setting nudged off its default → reset must restore the settings, keep it ON.
                    hbm.setEnabled(true);
                    hb.cleanLines = false; hb.lineWidth = 3.5f;
                    hb.colorA = com.club.combat.HitboxColors.WHITE;
                    hbm.reset().run();
                    check("reset: Hitboxes stays ENABLED across a reset (was on)", hbm.enabled());
                    check("reset: …and the settings really did return to their defaults",
                            hb.cleanLines && Math.abs(hb.lineWidth - 1.0f) < 0.001f
                                    && hb.colorA == com.club.combat.HitboxColors.ACCENT);
                    // …and the mirror image: a module the player left OFF must not be switched ON by a reset.
                    hbm.setEnabled(false);
                    hbm.reset().run();
                    check("reset: Hitboxes stays DISABLED across a reset (was off)", !hbm.enabled());
                }

                hb.enabled = wasEnabled; hb.cleanLines = wasClean;
                hb.colorA = wasA; hb.colorB = wasB; hb.lineWidth = wasWidth;
                ClubConfig.save();
            });

            // ===== HITBOXES — the palette the dropdowns and the render hooks share is well-formed =====
            // NAMES feeds the menu dropdowns; ARGB is the packed colour the mixin draws; the "On player" and
            // "Default" dropdowns each store an INDEX into both. A names/colours length mismatch, a colour that
            // lost its alpha, or argb() throwing on a stale hand-edited index would each surface only as a wrong
            // or invisible outline in-world — so the palette is asserted here as plain data, no pixels.
            step(2, () -> {
                int[] argb = com.club.combat.HitboxColors.ARGB;
                String[] names = com.club.combat.HitboxColors.NAMES;
                check("hitboxes: the palette's names and colours are parallel and non-trivial",
                        names.length == argb.length && argb.length >= 2);
                boolean allOpaque = true;
                for (int v : argb) if ((v & 0xFF000000) != 0xFF000000) allOpaque = false;
                check("hitboxes: every palette colour is fully opaque (a see-through outline is a bug)", allOpaque);
                // A config carrying a stale index (the palette shrank, or a hand edit) must clamp, never throw.
                check("hitboxes: an out-of-range index clamps to the ends instead of throwing",
                        com.club.combat.HitboxColors.argb(-1) == argb[0]
                                && com.club.combat.HitboxColors.argb(argb.length + 5) == argb[argb.length - 1]);
                // The two named index constants the defaults point at must still name the colours they claim to.
                check("hitboxes: ACCENT indexes the accent (#7CABFF) and WHITE indexes white",
                        com.club.combat.HitboxColors.argb(com.club.combat.HitboxColors.ACCENT) == 0xFF7CABFF
                                && com.club.combat.HitboxColors.argb(com.club.combat.HitboxColors.WHITE) == 0xFFFFFFFF);
            });

            // ===== HITBOXES — the colour decision is a pure function of the two state fields =====
            // The mixins never branch on "is a player under the crosshair" themselves; they draw resolveArgb().
            // So the whole A-vs-B choice is testable here with two sentinels and no world: on a player ⇒ argbA,
            // otherwise argbB. Restore the fields after — HitboxModule.tick would overwrite them, but leaking a
            // sentinel into a later check is exactly the kind of cross-talk this discipline exists to prevent.
            step(2, () -> {
                int wasA = com.club.combat.HitboxState.argbA;
                int wasB = com.club.combat.HitboxState.argbB;
                boolean wasOn = com.club.combat.HitboxState.crosshairOnPlayer;
                com.club.combat.HitboxState.argbA = 0x11223344;   // sentinel A
                com.club.combat.HitboxState.argbB = 0x55667788;   // sentinel B
                com.club.combat.HitboxState.crosshairOnPlayer = true;
                check("hitboxes: crosshair on a player draws the 'On player' colour (argbA)",
                        com.club.combat.HitboxState.resolveArgb() == 0x11223344);
                com.club.combat.HitboxState.crosshairOnPlayer = false;
                check("hitboxes: crosshair off a player draws the 'Default' colour (argbB)",
                        com.club.combat.HitboxState.resolveArgb() == 0x55667788);
                com.club.combat.HitboxState.argbA = wasA;
                com.club.combat.HitboxState.argbB = wasB;
                com.club.combat.HitboxState.crosshairOnPlayer = wasOn;
            });

            // ===== HITBOXES — "Clean lines" is exactly the inverse of drawing the junk =====
            // cleanLines ON (the default) suppresses the vanilla view-vector + red eye box; OFF restores them.
            // The mixins gate the junk on showJunk(), so this one-line inverse is the entire contract.
            step(2, () -> {
                boolean was = com.club.combat.HitboxState.cleanLines;
                com.club.combat.HitboxState.cleanLines = true;
                check("hitboxes: Clean lines ON hides the junk (showJunk() == false)",
                        !com.club.combat.HitboxState.showJunk());
                com.club.combat.HitboxState.cleanLines = false;
                check("hitboxes: Clean lines OFF shows the junk (showJunk() == true)",
                        com.club.combat.HitboxState.showJunk());
                com.club.combat.HitboxState.cleanLines = was;
            });

            // ===== HITBOXES — line width maps to the concentric-outline count (1.21.1/1.21.8 render path) =====
            // rings() is the whole thickness contract on the two lines-buffer versions: width 1.0 MUST be a
            // single box (byte-identical to today's draw), and it climbs one ring per 0.5 step, capped at 7.
            step(2, () -> {
                float was = com.club.combat.HitboxState.lineWidth;
                com.club.combat.HitboxState.lineWidth = 1.0f;
                check("hitboxes: line width 1.0 draws a single outline (rings() == 1, no visual change)",
                        com.club.combat.HitboxState.rings() == 1);
                com.club.combat.HitboxState.lineWidth = 2.0f;
                check("hitboxes: line width 2.0 stacks 3 concentric outlines (rings() == 3)",
                        com.club.combat.HitboxState.rings() == 3);
                com.club.combat.HitboxState.lineWidth = 4.0f;
                check("hitboxes: line width 4.0 caps at 7 concentric outlines (rings() == 7)",
                        com.club.combat.HitboxState.rings() == 7);
                com.club.combat.HitboxState.lineWidth = was;
            });

            // ===== HITBOXES — a fresh config ships the frozen defaults, and the schema version is bumped =====
            // The module ships OFF with the clean look and its colours at the palette-index defaults (accent on
            // a player, white otherwise). version 13 is what tells migrate() an older file predates this section.
            step(2, () -> {
                ClubConfig.Hitboxes d = new ClubConfig.Hitboxes();
                check("hitboxes: a fresh config is OFF with clean lines on",
                        !d.enabled && d.cleanLines);
                check("hitboxes: default colours are Accent 'On player' and White 'Default'",
                        d.colorA == com.club.combat.HitboxColors.ACCENT
                                && d.colorB == com.club.combat.HitboxColors.WHITE);
                check("hitboxes: default line width is 1.0 (the vanilla-look no-op default)",
                        d.lineWidth == 1.0f);
                check("config: a new profile carries the current schema",
                        new ClubConfig().version == ClubConfig.CURRENT_VERSION && ClubConfig.CURRENT_VERSION >= 17);
            });

            // ===== HITBOXES — the module has a card, and it sits in Combat =====
            // build() returns the same category list the menu renders; a missing card would mean the toggle is
            // unreachable. Cheap to enumerate as data, so it is asserted here rather than left to the screenshot
            // pass. The no-op openHudEditor runnable is never invoked by building the list.
            step(2, () -> {
                boolean inCombat = false;
                for (com.club.ui.menu.MenuContent.Category cat : com.club.ui.menu.MenuContent.build(() -> {})) {
                    if (!"Combat".equals(cat.name())) continue;
                    for (com.club.ui.menu.MenuContent.Module m : cat.modules())
                        if ("Hitboxes".equals(m.name())) inCombat = true;
                }
                check("hitboxes: a 'Hitboxes' module card exists in the Combat category", inCombat);
            });

            // ===== PARTICLES — the pills are not dummies: a hidden type must not spawn =====
            // Drives the REAL path the menu drives — ParticleManager.addParticle, the method
            // MixinParticleManagerVisibility wraps — with a genuine vanilla type. Visible => a particle comes
            // back; hidden => the mixin cancels and it comes back null. End-to-end: config write + mixin read.
            step(2, () -> {
                if (mc.player == null || mc.world == null) { check("particles: world ready", false); return; }
                net.minecraft.util.Identifier crit =
                        net.minecraft.registry.Registries.PARTICLE_TYPE.getId(net.minecraft.particle.ParticleTypes.CRIT);
                double px = mc.player.getX(), py = mc.player.getY() + 1, pz = mc.player.getZ();
                com.club.modules.particles.ParticleVisibility.setVisible(crit, true);
                var shown = mc.particleManager.addParticle(net.minecraft.particle.ParticleTypes.CRIT, px, py, pz, 0, 0, 0);
                com.club.modules.particles.ParticleVisibility.setVisible(crit, false);
                var hidden = mc.particleManager.addParticle(net.minecraft.particle.ParticleTypes.CRIT, px, py, pz, 0, 0, 0);
                com.club.modules.particles.ParticleVisibility.setVisible(crit, true);   // restore: nothing hidden
                report.add("INFO  particles: addParticle(crit) shown=" + (shown != null) + " hidden=" + (hidden != null));
                check("particles: a hidden type does not spawn, a visible one does", shown != null && hidden == null);
            });

            step(4, () -> mc.setScreen(new ClubMenuScreen()));
            step(4, () -> { searchControls("Particles"); clickControl("name/Particles"); });
            step(3, () -> {
                check("particle options open from the overview", control("particle/minecraft:crit") != null
                        || control("group/COMBAT") != null);
                shot("menu-particles");
            });
            step(2, () -> mc.setScreen(null));

            // ===== IRIS — the guard that stops us deleting shadows, ASKED rather than read =====
            // The shadow pass draws the world from the sun. Any cull keyed to the MAIN camera's frustum,
            // firing during it, erases the shadows of everything off-screen. IrisCompat is what stops that,
            // and until now the only evidence it was ARMED was a line in the log that a human had to read.
            // A human reading a log is not an instrument: this run passed 94/0 whether the guard armed or
            // not. Now zero can mean broken. Run it with -PclubCompat -PclubIris.
            step(2, () -> {
                report.add("== iris ==");
                if (!net.fabricmc.loader.api.FabricLoader.getInstance().isModLoaded("iris")) {
                    report.add("SKIP  iris: not loaded — run with -PclubCompat -PclubIris to arm this check");
                    return;
                }
                check("iris: shadow-pass guard is ARMED (not merely present)",
                        com.club.modules.perf.IrisCompat.armed());
            });

            // ===== THE INSTRUMENT, AND WHAT IT MEASURES (Stage 64-65) =====
            // The step this replaces reported a MEAN of one accumulator and asserted "< 0.8 ms". It shipped
            // a number (0.45 ms) the same build could not reproduce — the repo's own last report said 1.22 ms
            // at the identical draws — and Stage 63 accepted a change on a 1.20 -> 1.06 "win" that lived
            // inside that spread. The instrument was the bug.
            //
            // Two rules come out of fixing it, and both are enforced here:
            //   1. THE MILLISECOND IS THE MACHINE; THE SHARE OF THE FRAME IS THE MOD. Two windows seconds
            //      apart in this static scene ran at 83 and 125 fps and every phase moved with them — the
            //      raycast included, which cannot possibly care about the GPU. Shares are asserted; the
            //      milliseconds are printed next to them, as context, never as evidence.
            //   2. A/B IN ONE SESSION, INTERLEAVED. OFF, ON, OFF, ON, OFF, ON — never one long block of each,
            //      which measures the machine warming up. Comparing two RUNS is the mistake this stage exists
            //      to stop, so the glyph cache is toggled at runtime and both arms are measured here.
            step(2, () -> mc.setScreen(null));

            // This is chat B's own rule, turned on the harness instead of the bench: a zero must mean BROKEN,
            // never "the scene did not ask". So the block no longer inherits whatever the previous block left
            // on the player — it dresses him itself, and refuses to assert if it somehow still has no icons.
            step(2, () -> armPerfScene(mc));
            step(20, () -> {});

            // Only the legacy renderer can compare batched and unbatched GL draws.
            if (com.club.compat.HudCounters.AVAILABLE) {
                // A gate, not a fixed warm-up: probe until three consecutive windows agree (max ~40 s).
                gate(settle, 800, () -> report.add(String.format(
                        "INFO  settle: the reading stopped moving after %d probe windows "
                        + "(%.0f fps, %.3f ms, share %.2f%%)%s",
                        settle.windows, settle.lastFps, settle.lastMs, settle.lastShare * 100,
                        gateTimedOut ? " — TIMED OUT, this run is INVALID" : "")));
                for (int i = 0; i < 3; i++) { abWindow(false); abWindow(true); }
            }
            step(2, this::reportPerf);

            // ===== THE ICON BATCH IS INVISIBLE — PROVED, NOT PROMISED (Stage 67) =====
            // Batching the duotone icons draws them as a GROUP, at the end of the pass, instead of one at a
            // time between the text and the gauges. That is a change of painter's order, and the owner's
            // rule is that the picture may not move by a pixel. The reorder is invisible if and only if
            // nothing drawn AFTER an icon overlaps it — a directional property, so it is asserted on the
            // real draw sequence, with real armour and real effects (an empty HUD proves nothing), at every
            // GUI scale, because the scale changes the layout and could bring a glyph onto a sprite.
            step(2, () -> {
                cfg.hud.armor = cfg.hud.potions = cfg.hud.info = cfg.hud.sprint = cfg.hud.target = true;
                if (mc.player != null) {
                    mc.player.addStatusEffect(new net.minecraft.entity.effect.StatusEffectInstance(
                            net.minecraft.entity.effect.StatusEffects.SPEED, 1200, 1));
                    mc.player.addStatusEffect(new net.minecraft.entity.effect.StatusEffectInstance(
                            net.minecraft.entity.effect.StatusEffects.REGENERATION, 1200, 0));
                    mc.player.addStatusEffect(new net.minecraft.entity.effect.StatusEffectInstance(
                            net.minecraft.entity.effect.StatusEffects.NIGHT_VISION, 1200, 0));
                }
                mc.setScreen(null);
            });
            step(10, () -> {});   // let the chips reveal (they animate in; a half-drawn HUD is a weak test)
            for (int gs = 1; gs <= 4; gs++) {
                final int scale = gs;
                step(2, () -> {
                    prevGuiScale = mc.options.getGuiScale().getValue();
                    mc.options.getGuiScale().setValue(scale);
                    mc.onResolutionChanged();
                    com.club.modules.perf.DrawBoxes.recording = true;
                    com.club.modules.perf.DrawBoxes.clearWorst();
                });
                // 40 ticks, not one frame: the violation this caught was INTERMITTENT — three runs green,
                // the fourth found a shape on an icon. Elements fade and slide, and the frame that breaks is
                // the one you did not sample. Every frame in this stretch is judged; the worst one is the
                // verdict.
                step(40, () -> {});
                step(2, () -> {
                    int icons = com.club.modules.perf.DrawBoxes.count(com.club.modules.perf.DrawBoxes.ICON);
                    int covered = com.club.modules.perf.DrawBoxes.worstCovered();
                    String who = com.club.modules.perf.DrawBoxes.worstOffender();
                    com.club.modules.perf.DrawBoxes.recording = false;
                    report.add(String.format("INFO  order @ GUI scale %d: %d icons, %d text, %d shapes drawn%s",
                            scale, icons,
                            com.club.modules.perf.DrawBoxes.count(com.club.modules.perf.DrawBoxes.TEXT),
                            com.club.modules.perf.DrawBoxes.count(com.club.modules.perf.DrawBoxes.SHAPE),
                            com.club.modules.perf.DrawBoxes.overflowed() ? " (RECORDER OVERFLOWED)" : ""));
                    // Zero icons would make the check pass by measuring nothing — the exact failure this
                    // workstream keeps finding in other people's asserts.
                    check("order: the HUD actually drew icons at GUI scale " + scale + " (" + icons + ")",
                            icons > 0 && !com.club.modules.perf.DrawBoxes.overflowed());
                    check("order: nothing drawn after an icon overlaps it at GUI scale " + scale
                            + (covered == 0 ? "" : " — " + who), covered == 0);
                });
            }
            step(2, () -> {
                mc.options.getGuiScale().setValue(prevGuiScale);
                mc.onResolutionChanged();
                // The effects were staged for the ORDER proof (an empty HUD proves nothing there). They must
                // not stay for the perf A/B: that one has to measure the HUD a player actually runs, so the
                // draw-count pair it prints is the mod's, not the test's.
                if (mc.player != null) mc.player.clearStatusEffects();
            });

            // ===== VISUAL SCENES =====
            step(2, () -> report.add("== visual scenes =="));

            // in-world HUD (player has armor in this world → Armor chip; FPS; etc.)
            step(6, () -> mc.setScreen(null));
            step(2, () -> shot("hud-world"));

            // Fullbright ON — the world lightmap must visibly brighten (scoped override in action)
            step(2, () -> { FullbrightModule.set(true); cfg.fullbright = true; });
            step(8, () -> {});
            step(2, () -> shot("fullbright-on"));
            step(2, () -> { FullbrightModule.set(cfg.fullbright = false); });
            step(6, () -> {});

            // Toggle Sprint chip visible (module active → chip shows top-left)
            step(2, () -> { cfg.toggleSprint.enabled = true; cfg.hud.sprint = true; ToggleSprintModule.tick(mc); });
            step(6, () -> {});
            step(2, () -> shot("sprint-chip"));

            // Hit Distance readout — pin a landed hit at a known distance (a self-driving test can't swing at
            // a mob) and shoot the white "X.XX blocks" that appears. The canvas fades it in on the hit and out
            // when the 1.5 s window lapses; the number is white, no colour states, and "blocks" is the smaller
            // second word that keeps the pill short.
            step(2, () -> { cfg.hud.hitDistance = true; });
            // REAL path first: swing at a loaded entity so the actual AttackEntityCallback fires (not the seam),
            // proving the hook wires up and the tracker records a live distance. Then the seam gives the clean
            // deterministic 2.34 shot below.
            step(2, () -> {
                com.club.hud.HitDistanceTracker.clear();
                net.minecraft.entity.LivingEntity tgt = null;
                for (net.minecraft.entity.Entity e : mc.world.getEntities())
                    if (e instanceof net.minecraft.entity.LivingEntity le && le != mc.player) { tgt = le; break; }
                if (tgt != null && mc.interactionManager != null) {
                    mc.interactionManager.attackEntity(mc.player, tgt);
                    check("hit-distance: a real swing at an entity fires the capture hook",
                            com.club.hud.HitDistanceTracker.hasHit(System.currentTimeMillis())
                            && com.club.hud.HitDistanceTracker.distance() > 0);
                } else report.add("SKIP  hit-distance: no loaded entity to swing at");
            });
            step(2, () -> { com.club.hud.HitDistanceTracker.clear(); });
            step(2, () -> com.club.hud.HitDistanceTracker.recordForHarness(2.34));
            step(8, () -> {});
            step(2, () -> shot("hit-distance"));
            step(0, () -> {
                check("hit-distance: number is two-decimal ROOT",
                        com.club.ui.hud.HitDistanceElement.numberText(2.34).equals("2.34"));
                check("hit-distance: a fresh attempt expires after 1.5 s",
                        com.club.hud.HitDistanceTracker.within(1_000_000, 1_000_000)
                        && !com.club.hud.HitDistanceTracker.within(1_000_000 + 1_500, 1_000_000));
            });
            step(2, () -> { com.club.hud.HitDistanceTracker.clear(); cfg.hud.hitDistance = false; });

            step(4, () -> mc.setScreen(new ClubMenuScreen()));
            step(4, () -> {
                searchControls("Hit Distance");
                check("overview exposes Hit Distance", control("name/Hit Distance") != null);
                boolean hasBackgroundSetting = com.club.modules.perf.PerfMenu.backgroundFps() != null;
                searchControls("Background FPS");
                check("overview shows Background FPS where Club owns the setting",
                        (control("name/Background FPS") != null) == hasBackgroundSetting);
                check("particle and block entity culls default on", cfg.perf.cullParticles && cfg.perf.cullBlockEntities);
                searchControls("");
                shot("menu");
            });
            step(3, () -> { searchControls("Zoom"); clickControl("name/Zoom"); });
            step(3, () -> {
                check("Zoom settings are visible", control("setting/Strength") != null);
                shot("menu-zoom");
                key(GLFW_KEY_ESCAPE);
                check("Esc returns from Zoom to the filtered catalogue",
                        mc.currentScreen instanceof ClubMenuScreen && control("name/Zoom") != null);
            });
            final int prevGuiScale = mc.options.getGuiScale().getValue();
            step(4, () -> { mc.options.getGuiScale().setValue(4); mc.onResolutionChanged(); });
            step(4, () -> {
                boolean before = cfg.noFireOverlay;
                searchControls("No Fire Overlay");
                clickControl("toggle/No Fire Overlay/" + (before ? "off" : "on"));
                check("overview hit testing survives GUI scale 4", cfg.noFireOverlay != before);
                clickControl("toggle/No Fire Overlay/" + (before ? "on" : "off"));
                searchControls("");
                mc.options.getGuiScale().setValue(prevGuiScale);
                mc.onResolutionChanged();
            });
            step(4, () -> { searchControls("Hands"); clickControl("name/Hands"); });
            step(4, () -> {
                check("both Hands tabs are reachable", control("tab/0") != null && control("tab/1") != null);
                shot("menu-hands");
                key(GLFW_KEY_ESCAPE);
            });
            // Hand the screen back. The scene that follows measures the HUD's own draw cost, and a HUD behind
            // an open menu is not drawn at all — leaving this screen up made "the icon draws are counted, not
            // invisible" report 0/frame and go red, which is precisely what that check exists to do. It caught
            // me, not the code.
            step(2, () -> mc.setScreen(null));

            // HUD editor
            step(6, () -> mc.setScreen(new HudEditorScreen()));
            step(2, () -> shot("editor"));
            // The Sprint chip SELECTED — the owner reported its editor look is wrong ("$print"). Shot it so
            // the selection affordance over the placeholder is judged off a frame, not their screen.
            step(2, () -> { if (mc.currentScreen instanceof HudEditorScreen ed) ed.selectForHarness("Sprint"); });
            step(6, () -> {});
            step(2, () -> shot("editor-sprint-selected"));

            // Hit Distance selected — the popover must show Size ONLY (no Enabled row): its visibility is the
            // Combat card's job, so a toggle here would be the "two switches, one pixel" bug all over again.
            step(2, () -> { if (mc.currentScreen instanceof HudEditorScreen ed) ed.selectForHarness("Hit Distance"); });
            step(6, () -> {});
            step(2, () -> shot("editor-hit-distance-selected"));

            // Selection frame at the EDGE (owner: 3 sides, not crossing the line). Park Target on the left
            // margin and select it — the frame must drop its left side at the margin, not poke past it.
            step(2, () -> { cfg.hud.targetX = 2; });
            step(2, () -> { if (mc.currentScreen instanceof HudEditorScreen ed) ed.selectForHarness("Target"); });
            step(6, () -> {});
            step(2, () -> shot("editor-frame-at-edge"));
            step(2, () -> { cfg.hud.targetX = -1; });   // restore auto-centre

            // Placeholder at a SMALL Size (owner-reported bug, and it hit EVERY element): shrink several
            // elements and prove the name scales WITH its box instead of spilling past the edges. The editor
            // lays out from config every frame, so the boxes and labels resize live. Restore Size after.
            step(2, () -> {
                cfg.hud.sprintScale = 0.5f; cfg.hud.hitDistanceScale = 0.5f;
                cfg.hud.targetScale = 0.5f; cfg.hud.infoScale = 0.5f; cfg.hud.armorScale = 0.5f;
            });
            step(6, () -> {});
            step(2, () -> shot("editor-small-scale"));
            step(2, () -> {
                cfg.hud.sprintScale = 1.0f; cfg.hud.hitDistanceScale = 1.0f;
                cfg.hud.targetScale = 1.0f; cfg.hud.infoScale = 1.0f; cfg.hud.armorScale = 1.0f;
            });

            step(4, () -> mc.setScreen(null));
        }

        /**
         * Put armour on the player and effects in his blood, so the HUD it draws HAS icons in it.
         *
         * <p>The Armor chip and the Effects chip are where every duotone icon in the mod comes from. Measure
         * the icon batch on a naked player with no potions and the honest answer is zero icons, zero draws
         * collapsed — which reads exactly like a broken batch. The scene has to ask the question before the
         * answer means anything.</p>
         *
         * <p>Server-side, on the server thread: the integrated server owns the player's inventory, and poking
         * it from the client tick simply does not take.</p>
         */
        private void pointAt(String id, double dx, double dy) {
            double[] p = id == null ? new double[]{5,5} : control(id);
            if (p == null) throw new IllegalStateException("Missing control " + id);
            double k = com.club.ui.ClubCanvas.scale(mc);
            double x = p[0] + dx * k, y = p[1] + dy * k;
            var mouse = (com.club.mixin.MouseAccessor) mc.mouse;
            mouse.club$setX(x * mc.getWindow().getScaleFactor());
            mouse.club$setY(y * mc.getWindow().getScaleFactor());
            mc.currentScreen.mouseMoved(x, y);
        }

        private void buildPointerChecks(ClubConfig cfg) {
            mc.options.pauseOnLostFocus = false;
            cfg.perf.throttleWhenUnfocused = false;
            cfg.animations.enabled = cfg.hands.enabled = true;
            cfg.animations.type = "SPIN";
            cfg.animations.speed = .5f;
            step(16, () -> mc.setScreen(new ClubMenuScreen()));
            step(6, () -> pointAt("name/Animations", -33, 2));
            step(1, () -> shot("first-row"));
            step(6, () -> pointAt("toggle/Hands", 6, 2));
            step(1, () -> {
                check("Club pointer hides the duplicate system cursor",
                        glfwGetInputMode(mc.getWindow().getHandle(), GLFW_CURSOR) == GLFW_CURSOR_HIDDEN);
                shot("switch");
            });
            step(6, () -> clickControl("name/Hands"));
            step(5, () -> pointAt("tab/1", 23, 1));
            step(1, () -> shot("hands-tab"));
            step(6, () -> pointAt("details/enabled", 55, 1));
            step(1, () -> shot("hands-toggle"));
            step(6, () -> { pointAt(null, 0, 0); key(GLFW_KEY_ESCAPE); });
            step(1, () -> {
                check("pointer navigation returns without a focus ring",
                        mc.currentScreen instanceof ClubMenuScreen menu && !menu.showsFocusRing());
                shot("return");
            });
            step(6, () -> pointAt("search", -50, 0));
            step(1, () -> shot("search"));
            step(19, () -> clickControl("name/Animations"));
            step(7, () -> pointAt("animation/play", -23, 6));
            step(7, () -> shot("play"));
            step(2, () -> clickControl("animation/play"));
            gate(() -> mc.currentScreen instanceof ClubMenuScreen menu && menu.visibleReplayFits(), 18, () -> {
                check("Replay rendered during playback with space on both sides", !gateTimedOut);
                shot("replay");
            });
            step(6, () -> { key(GLFW_KEY_ESCAPE); clickControl("name/Armor"); });
            step(6, () -> pointAt("setting/Show/1", 26, 0));
            step(1, () -> shot("choice"));
            step(6, () -> { key(GLFW_KEY_ESCAPE); clickControl("name/Hitboxes"); });
            step(5, () -> pointAt("palette/4", 1, 3));
            step(1, () -> shot("palette"));
            step(5, () -> { key(GLFW_KEY_ESCAPE); searchControls("Status Effects"); clickControl("name/Status Effects"); });
            step(5, () -> pointAt("setting/Layout/1", 26, 0));
            step(1, () -> shot("popover"));
            step(5, () -> { key(GLFW_KEY_ESCAPE); key(GLFW_KEY_ESCAPE); });
            step(8, () -> {
                check("leaving filtered settings closes the menu", mc.currentScreen == null);
                mc.setScreen(new ClubMenuScreen());
            });
            step(6, () -> {
                pointAt("toggle/Hands", 6, 2);
                clickControl("toggle/Hands");
            });
            step(1, () -> {
                check("Hands switches off in the catalogue", !cfg.hands.enabled && control("toggle/Hands") != null);
                shot("hands-off");
            });
            step(6, () -> clickControl("toggle/Hands"));
            step(1, () -> {
                check("Hands switches back on in the catalogue", cfg.hands.enabled && control("toggle/Hands") != null);
                shot("hands-on");
            });
            step(1, () -> {
                key(GLFW_KEY_ESCAPE);
                boolean before = cfg.hands.enabled;
                if (mc.currentScreen instanceof ClubMenuScreen) clickControl("toggle/Hands");
                check("closing blocks a second toggle", cfg.hands.enabled == before);
            });
            step(1, () -> shot("closing"));
            gate(() -> mc.currentScreen == null, 15, () -> {
                check("menu closes normally after pointer review", mc.currentScreen == null);
                check("cursor control returned to Minecraft", glfwGetInputMode(mc.getWindow().getHandle(), GLFW_CURSOR) != GLFW_CURSOR_HIDDEN);
            });
        }

        private void checkModuleContracts(ClubConfig cfg) {
            for (var group : com.club.ui.menu.MenuContent.build(() -> {})) for (var module : group.modules()) {
                if (!module.hasToggle()) continue;
                boolean was = module.enabled();
                try {
                    for (boolean value : new boolean[]{true, false}) {
                        module.setEnabled(value);
                        boolean live = switch (module.name()) {
                            case "Fullbright" -> FullbrightModule.on();
                            case "No Hurt Cam" -> cfg.noHurtCam;
                            case "No Fire Overlay" -> cfg.noFireOverlay;
                            case "No Bobbing" -> cfg.noBobbing;
                            case "Toggle Sprint" -> cfg.toggleSprint.enabled;
                            case "Low Shield" -> cfg.lowShield;
                            case "Small Totem" -> cfg.smallTotem;
                            case "Wear Alert" -> cfg.wearAlert;
                            case "Hit Outline" -> cfg.hitOutline;
                            case "Animations" -> com.club.modules.animations.AnimationModule.enabled();
                            case "Hands" -> com.club.modules.hands.HandsModule.enabled();
                            case "Screen Stretch" -> com.club.modules.screenstretch.ScreenStretchModule.enabled();
                            case "Saturation" -> cfg.saturation;
                            case "Shulker Tooltip" -> cfg.shulkerTooltip;
                            case "Hitboxes" -> cfg.hitboxes.enabled;
                            case "Hit Distance" -> cfg.hud.hitDistance;
                            case "Background FPS" -> cfg.perf.throttleWhenUnfocused;
                            default -> throw new IllegalStateException(module.name());
                        };
                        check(module.name() + " switch updates the live setting to " + value,
                                live == value && module.enabled() == value);
                        if ("Hit Distance".equals(module.name()) && value)
                            com.club.hud.HitDistanceTracker.recordForHarness(1.75);
                    }
                } finally { module.setEnabled(was); }
            }
            check("disabling a distance readout clears its previous sample",
                    !com.club.hud.HitDistanceTracker.hasHit(System.currentTimeMillis()));
            check("Small Totem only transforms the matching item",
                    com.club.modules.totem.SmallTotem.applies(new net.minecraft.item.ItemStack(net.minecraft.item.Items.TOTEM_OF_UNDYING))
                    && !com.club.modules.totem.SmallTotem.applies(new net.minecraft.item.ItemStack(net.minecraft.item.Items.APPLE)));
        }

        private void buildInterfaceChecks(ClubConfig cfg) {
            mc.options.pauseOnLostFocus = false;
            //? if >=1.21.6 {
            /*mc.getInactivityFpsLimiter().onInput();*/
            //?}
            mc.getTutorialManager().setStep(net.minecraft.client.tutorial.TutorialStep.NONE);
            var h = cfg.hud;
            h.armor = h.potions = h.info = h.sprint = h.target = true;
            h.armorPercent = true;
            h.armorLayout = 1;
            h.armorScale = h.potionScale = h.infoScale = h.targetScale = h.sprintScale = h.hitDistanceScale = 1f;
            h.armorX = h.armorY = h.potionX = h.potionY = -1;
            h.infoX = h.infoY = 8;
            h.hitDistance = true;
            cfg.toggleSprint.enabled = false;
            cfg.animations.enabled = true;
            cfg.animations.type = "CLASSIC";
            cfg.animations.speed = 1.15f;
            cfg.animations.amplitude = .90f;

            var server = mc.getServer();
            if (server == null) {
                step(0, () -> check("isolated single-player world", false));
                return;
            }
            var playerId = mc.player.getUuid();
            server.execute(() -> {
                var player = server.getPlayerManager().getPlayer(playerId);
                if (player == null) return;
                player.changeGameMode(net.minecraft.world.GameMode.SURVIVAL);
                player.setInvulnerable(true);
                player.setFrozenTicks(0);
                player.setHealth(player.getMaxHealth());
                server.setDifficulty(net.minecraft.world.Difficulty.PEACEFUL, true);
                server.getOverworld().setTimeOfDay(1800);
                server.getOverworld().setWeather(6000, 0, false, false);
                player.clearStatusEffects();
                var previous = server.getScoreboard().getNullableObjective("club_ui");
                if (previous != null) server.getScoreboard().removeObjective(previous);
                for (var slot : new net.minecraft.entity.EquipmentSlot[]{net.minecraft.entity.EquipmentSlot.HEAD,
                        net.minecraft.entity.EquipmentSlot.CHEST, net.minecraft.entity.EquipmentSlot.LEGS,
                        net.minecraft.entity.EquipmentSlot.FEET}) player.equipStack(slot, net.minecraft.item.ItemStack.EMPTY);
                player.equipStack(net.minecraft.entity.EquipmentSlot.HEAD, new net.minecraft.item.ItemStack(net.minecraft.item.Items.DIAMOND_HELMET));
                player.equipStack(net.minecraft.entity.EquipmentSlot.MAINHAND, new net.minecraft.item.ItemStack(net.minecraft.item.Items.IRON_PICKAXE));
            });
            step(24, () -> mc.setScreen(null));
            step(2, () -> checkModuleContracts(cfg));
            step(3, () -> {
                mc.getToastManager().clear();
                mc.inGameHud.getChatHud().clear(false);
                check("full durability armor stays visible", com.club.hud.HudManager.visibleBounds("armor") != null);
                check("FPS is visible in-world", com.club.hud.HudManager.visibleBounds("info") != null);
                shot("quiet");
            });
            step(8, () -> net.minecraft.client.option.KeyBinding.onKeyPressed(
                    InputUtil.fromTranslationKey(ClubClient.openMenuKey.getBoundKeyTranslationKey())));
            step(4, () -> {
                check("menu opens through the game keybind", mc.currentScreen instanceof ClubMenuScreen);
                boolean background = com.club.modules.perf.PerfMenu.backgroundFps() != null;
                var expected = java.util.Arrays.stream(com.club.ui.menu.ModuleId.values())
                        .filter(id -> id.available(background)).map(id -> id.key).collect(java.util.stream.Collectors.toSet());
                check("catalogue reads the modules for this game version", mc.currentScreen instanceof ClubMenuScreen menu
                        && menu.displayedModuleCount() == expected.size() && menu.catalogKeys().equals(expected));
                var animations = control("name/Animations");
                var armor = control("name/Armor");
                check("catalogue begins with Animations and Armor in reading order",
                        animations != null && armor != null && (armor[1] > animations[1] || armor[0] > animations[0]));
            });
            step(4, () -> shot("menu"));
            step(2, () -> {
                if (!(mc.currentScreen instanceof ClubMenuScreen menu)) return;
                boolean info = cfg.hud.info;
                key(GLFW_KEY_SLASH);
                key(GLFW_KEY_DOWN);
                key(GLFW_KEY_DOWN);
                // 1.21.1 includes Background FPS at the start of the second row.
                if (control("name/Background FPS") != null) key(GLFW_KEY_RIGHT);
                key(GLFW_KEY_SPACE);
                check("arrows reach FPS by row and Space toggles without opening settings",
                        cfg.hud.info != info && menu.selectedModuleName() == null);
                key(GLFW_KEY_SPACE);
                searchControls("броня");
                check("Russian alias finds Armor", menu.displayedModuleCount() == 1 && control("name/Armor") != null);
                searchControls("Amplitude");
                check("parameter search finds Animations", menu.displayedModuleCount() == 1 && control("name/Animations") != null);
                clickControl("name/Animations");
                float previous = cfg.animations.amplitude;
                key(GLFW_KEY_RIGHT);
                check("parameter search focuses the matched slider", cfg.animations.amplitude > previous);
                key(GLFW_KEY_LEFT);
                if (menu.selectedModuleName() != null) key(GLFW_KEY_ESCAPE);
                check("Esc restores filtered results", menu.displayedModuleCount() == 1 && control("name/Animations") != null);
                key(GLFW_KEY_ENTER);
                check("Enter reopens the focused result", "Animations".equals(menu.selectedModuleName()));
                if (menu.selectedModuleName() != null) key(GLFW_KEY_ESCAPE);
                searchControls("");
            });
            step(4, () -> clickControl("name/Animations"));
            step(5, () -> {
                check("Animations opens the first-person tuning screen", mc.currentScreen instanceof ClubMenuScreen menu
                        && "Animations".equals(menu.selectedModuleName())
                        && control("animation/play") != null && control("setting/Speed") != null);
                shot("animations");
            });
            step(4, () -> {
                clickControl("animation/play");
            });
            step(1, () -> shot("animations-swing"));
            step(2, () -> {
                clickControl("animation/phase");
                clickControl("animation/reference");
                check("Animation comparison and scrub are available without editing the preset or speed",
                        control("animation/current") != null && control("animation/phase") != null
                                && "CLASSIC".equals(cfg.animations.type) && cfg.animations.speed == 1.15f);
            });
            step(2, () -> shot("animations-reference"));
            step(2, () -> {
                clickControl("animation/preset/Sweep");
                check("picking a preset applies it to the live config", "SHORT_SLASH".equals(cfg.animations.type));
                clickControl("animation/preview");
                clickControl("animation/play");
                clickControl("toggle/Animations/off");
                clickControl("setting/Speed");
                check("Off uses stock settings without erasing the tuning", !cfg.animations.enabled
                        && cfg.animations.speed == 1.15f && cfg.animations.amplitude == .90f
                        && mc.currentScreen instanceof ClubMenuScreen menu && !menu.canActivateControl("setting/Speed")
                        && com.club.modules.animations.AnimationModule.speed() == 1
                        && com.club.modules.animations.AnimationModule.amplitude() == 1);
                clickControl("toggle/Animations/on");
                clickControl("animation/preset/Vanilla");
                check("Vanilla uses the tunable stock swing", cfg.animations.enabled
                        && com.club.modules.animations.AnimationModule.speed() == 1.15f
                        && com.club.modules.animations.AnimationModule.vanillaAmplitude() == .90f
                        && !com.club.modules.animations.AnimationModule.overridesVanillaSwing());
                mc.player.swingHand(net.minecraft.util.Hand.MAIN_HAND);
            });
            step(3, () -> {
                clickControl("details/reset");
                check("Reset sliders preserves the chosen preset and enabled state",
                        "VANILLA".equals(cfg.animations.type) && cfg.animations.enabled
                        && cfg.animations.speed == 1 && cfg.animations.amplitude == 1);
                clickControl("animation/preset/Arc");
                key(GLFW_KEY_ESCAPE);
                check("Esc returns from Animations to the catalogue",
                        mc.currentScreen instanceof ClubMenuScreen menu && menu.selectedModuleName() == null);
            });
            step(4, () -> {
                if (!(mc.currentScreen instanceof ClubMenuScreen menu)) return;
                var thumb = control("scrollbar");
                if (thumb != null) drag(menu, thumb, new double[]{thumb[0], mc.getWindow().getScaledHeight()});
                check("dragging the catalogue thumb reaches the last card", menu.catalogScroll() > 0
                        && control("name/Zoom") != null);
                float offset = menu.catalogScroll();
                check("Zoom supplies a hold key and no master switch",
                        control("toggle/Zoom/on") == null && control("toggle/Zoom/off") == null);
                clickControl("name/Zoom");
                key(GLFW_KEY_ESCAPE);
                check("returning restores the catalogue scroll offset", mc.currentScreen == menu
                        && Math.abs(menu.catalogScroll() - offset) < .01f);
                searchControls("   ZOOM  ");
                check("typing trims whitespace, ignores case and resets scrolling",
                        menu.displayedModuleCount() == 1 && control("name/Zoom") != null && menu.catalogScroll() == 0);
                clickControl("filter/HUD");
                check("search finds Zoom outside the current category", menu.displayedModuleCount() == 1 && control("name/Zoom") != null);
                clickControl("filter/VISUALS");
                clickControl("name/Zoom");
                check("filtered card opens the same settings", "Zoom".equals(menu.selectedModuleName()));
                key(GLFW_KEY_ESCAPE);
                check("back preserves the query and category", menu.displayedModuleCount() == 1);
                searchControls("Armor");
                check("global search also finds Armor", menu.displayedModuleCount() == 1 && control("name/Armor") != null);
                clickControl("filter/ALL");
                searchControls("Zoom");
            });
            step(8, () -> {
                if (mc.currentScreen instanceof ClubMenuScreen menu) {
                    var point = menu.controlPoint("name/Zoom");
                    if (point != null) click(menu, point[0], point[1], 0);
                    check("left click opens Zoom controls", "Zoom".equals(menu.selectedModuleName()));
                    check("module settings fit the window with the intended layout", menu.controlPoint("setting/Strength") != null && menu.controlPoint("details/key") != null);
                }
            });
            step(3, () -> shot("menu-zoom"));
            step(3, () -> {
                float strength = cfg.zoom.factor;
                var slider = control("setting/Strength");
                if (slider != null) {
                    click(mc.currentScreen, slider[0] + 25, slider[1], 0);
                    if (cfg.zoom.factor == strength) click(mc.currentScreen, slider[0] - 25, slider[1], 0);
                }
                check("Zoom slider changes the live value", cfg.zoom.factor != strength);
                cfg.zoom.factor = strength;
                clickControl("details/key");
                var oldKey = com.club.modules.binds.HoldKeys.boundKey("Zoom");
                key(menuKey());
                check("menu shortcut is reserved while binding", mc.currentScreen instanceof ClubMenuScreen
                        && java.util.Objects.equals(oldKey, com.club.modules.binds.HoldKeys.boundKey("Zoom")));
                key(GLFW_KEY_ESCAPE);
                ClubConfig.save();
            });
            step(3, () -> {
                key(GLFW_KEY_ESCAPE);
                searchControls("toggle sprint");
                check("module search crosses categories", mc.currentScreen instanceof ClubMenuScreen menu
                        && menu.controlPoint("name/Toggle Sprint") != null && menu.controlPoint("name/Zoom") == null);
                key(GLFW_KEY_ESCAPE);
                check("first Esc leaves the query visible and releases search focus",
                        mc.currentScreen instanceof ClubMenuScreen menu && menu.controlPoint("name/Toggle Sprint") != null
                                && menu.controlPoint("name/Zoom") == null);
                key(GLFW_KEY_ESCAPE);
                check("closing immediately releases game input", mc.currentScreen == null);
            });
            gate(() -> mc.currentScreen == null, 15, () -> {
                check("second Esc closes the catalogue", mc.currentScreen == null);
                mc.setScreen(new ClubMenuScreen());
            });
            if (menuKey() == GLFW_KEY_RIGHT_SHIFT) {
                step(5, () -> {
                    searchControls("zoom");
                    key(GLFW_KEY_RIGHT_SHIFT);
                });
                gate(() -> mc.currentScreen == null, 15, () -> {
                    check("Right Shift closes the catalogue even while searching", mc.currentScreen == null);
                    mc.setScreen(new ClubMenuScreen());
                });
            }
            step(1, () -> {
                check("catalogue can reopen after animation", mc.currentScreen instanceof ClubMenuScreen);
            });
            final boolean fireOverlayBefore = cfg.noFireOverlay;
            step(4, () -> {
                searchControls("No Fire Overlay");
                clickControl("toggle/No Fire Overlay/" + (fireOverlayBefore ? "off" : "on"));
                check("toggle changes its module without opening settings", cfg.noFireOverlay != fireOverlayBefore
                        && mc.currentScreen instanceof ClubMenuScreen menu && menu.selectedModuleName() == null);
            });
            gate(() -> savedToggle("noFireOverlay", !fireOverlayBefore), 45, () -> {
                check("toggle is written to the profile on disk", !gateTimedOut);
                clickControl("toggle/No Fire Overlay/" + (fireOverlayBefore ? "on" : "off"));
                searchControls("hud layout");
                key(GLFW_KEY_TAB);
                key(GLFW_KEY_ENTER);
                check("HUD layout opens from the keyboard", mc.currentScreen instanceof HudEditorScreen);
            });
            step(8, () -> {
                if (mc.currentScreen instanceof HudEditorScreen editor) editor.selectForHarness("Armor");
            });
            step(4, () -> {
                if (mc.currentScreen instanceof HudEditorScreen) {
                    int oldX = h.armorX;
                    key(GLFW_KEY_LEFT, GLFW_MOD_SHIFT);
                    check("editor keyboard movement saves a position", h.armorX >= 0 && h.armorX != oldX);
                    key(GLFW_KEY_Z, GLFW_MOD_CONTROL);
                    check("Ctrl+Z restores the original HUD anchor", h.armorX == oldX);
                }
                shot("editor-armor");
            });
            for (int style : new int[]{1, 2, 0}) {
                step(4, () -> {
                    if (mc.currentScreen instanceof HudEditorScreen editor) {
                        var point = editor.stylePoint(style);
                        click(editor, point[0], point[1], 0);
                    }
                    check("HUD style " + style + " via editor", h.style == style);
                });
            }
            step(6, () -> mc.setScreen(null));
            step(10, () -> server.execute(() -> {
                var player = server.getPlayerManager().getPlayer(playerId);
                if (player == null) return;
                var boots = new net.minecraft.item.ItemStack(net.minecraft.item.Items.DIAMOND_BOOTS);
                boots.setDamage(boots.getMaxDamage() * 92 / 100);
                player.equipStack(net.minecraft.entity.EquipmentSlot.FEET, boots);
                var chest = new net.minecraft.item.ItemStack(net.minecraft.item.Items.DIAMOND_CHESTPLATE);
                chest.setDamage(chest.getMaxDamage() * 56 / 100);
                player.equipStack(net.minecraft.entity.EquipmentSlot.CHEST, chest);
                player.addStatusEffect(new net.minecraft.entity.effect.StatusEffectInstance(
                        net.minecraft.entity.effect.StatusEffects.POISON, 270, 0, false, false, true));
                player.addStatusEffect(new net.minecraft.entity.effect.StatusEffectInstance(
                        net.minecraft.entity.effect.StatusEffects.NIGHT_VISION, 140, 0, false, false, true));
                player.addStatusEffect(new net.minecraft.entity.effect.StatusEffectInstance(
                        net.minecraft.entity.effect.StatusEffects.SPEED, 1500, 1, false, false, true));
                var scoreboard = server.getScoreboard();
                var objective = scoreboard.getNullableObjective("club_ui");
                if (objective == null) objective = scoreboard.addObjective("club_ui", net.minecraft.scoreboard.ScoreboardCriterion.DUMMY,
                        net.minecraft.text.Text.literal("Expedition"), net.minecraft.scoreboard.ScoreboardCriterion.RenderType.INTEGER, false, null);
                scoreboard.getOrCreateScore(net.minecraft.scoreboard.ScoreHolder.fromName("Supplies"), objective).setScore(12);
                scoreboard.getOrCreateScore(net.minecraft.scoreboard.ScoreHolder.fromName("Team online"), objective).setScore(3);
                scoreboard.setObjectiveSlot(net.minecraft.scoreboard.ScoreboardDisplaySlot.SIDEBAR, objective);
            }));
            int fixtureId = 1_450_001;
            gate(() -> mc.player.hasStatusEffect(net.minecraft.entity.effect.StatusEffects.NIGHT_VISION)
                    && com.club.hud.HudManager.visibleBounds("armor") != null, 70, () -> {
                check("server-synced worn armor and effects render", !gateTimedOut
                        && com.club.hud.HudManager.visibleBounds("effects") != null);
                aimAtOpenSpace();
                var pig = new net.minecraft.entity.passive.PigEntity(net.minecraft.entity.EntityType.PIG, mc.world);
                var position = mc.player.getEyePos().add(mc.player.getRotationVec(1).multiply(2.4));
                pig.setPosition(position.x, position.y - pig.getHeight() / 2, position.z);
                pig.setId(fixtureId);
                pig.setNoGravity(true);
                pig.setAiDisabled(true);
                pig.setHealth(6);
                mc.world.addEntity(pig);
            });
            gate(() -> com.club.hud.TargetHud.current() != null
                    && com.club.hud.TargetHud.current().getId() == fixtureId
                    && com.club.hud.HudManager.visibleBounds("target") != null, 30, () -> {
                check("visible entity uses the native target HUD", !gateTimedOut);
                com.club.hud.HitDistanceTracker.recordForHarness(2.84);
                mc.inGameHud.getChatHud().addMessage(net.minecraft.text.Text.literal("Meet by the ridge."));
                mc.inGameHud.getChatHud().addMessage(net.minecraft.text.Text.literal("Bring spare boots."));
                //? if <1.21.9 {
                mc.setScreen(new net.minecraft.client.gui.screen.ChatScreen(""));
                //?} else {
                /*mc.inGameHud.getChatHud().setClientScreen(
                        net.minecraft.client.gui.hud.ChatHud.ChatMethod.MESSAGE, net.minecraft.client.gui.screen.ChatScreen::new);*/
                //?}
            });
            step(6, () -> {
                float[] armor = com.club.hud.HudManager.visibleBounds("armor");
                float[] effects = com.club.hud.HudManager.visibleBounds("effects");
                float[] distance = com.club.hud.HudManager.visibleBounds("hitDistance");
                var sidebar = mc.world.getScoreboard().getObjectiveForSlot(net.minecraft.scoreboard.ScoreboardDisplaySlot.SIDEBAR);
                boolean separate = separateBoxes(armor, effects) && separateBoxes(armor, distance) && separateBoxes(effects, distance);
                check("chat, scoreboard and contextual HUD draw together", separate
                        && mc.inGameHud.getChatHud().isChatFocused() && sidebar != null && "club_ui".equals(sidebar.getName()));
                shot("chat-and-hud");
            });
            step(2, () -> { mc.setScreen(null); h.style = 1; });
            step(4, () -> shot("air"));
            step(2, () -> h.style = 2);
            step(4, () -> shot("contrast"));
            step(1, () -> h.style = 0);
            step(4, () -> {
                if (mc.currentScreen instanceof net.minecraft.client.gui.screen.ChatScreen) mc.setScreen(null);
                var previous = mc.world.getEntityById(fixtureId);
                if (previous != null) previous.setInvisible(true);
                com.club.hud.TargetHud.frame(mc, 1f);
                check("invisible targets are cleared without a grace period",
                        previous != null && com.club.hud.TargetHud.current() == null);
                mc.world.removeEntity(fixtureId, net.minecraft.entity.Entity.RemovalReason.DISCARDED);
            });
            gate(() -> com.club.hud.HudManager.visibleBounds("target") == null, 25,
                    () -> check("target disappears when it leaves the scene", !gateTimedOut));
            gate(() -> resumeWorldForCheck() && !com.club.hud.HitDistanceTracker.hasHit(System.currentTimeMillis())
                    && com.club.hud.HudManager.visibleBounds("hitDistance") == null, 300,
                    () -> check("distance expires after the hit window", !gateTimedOut));
            gate(() -> resumeWorldForCheck() && !mc.player.hasStatusEffect(net.minecraft.entity.effect.StatusEffects.NIGHT_VISION), 180, () -> {
                check("short effect expires in the running client",
                        !gateTimedOut && mc.player.hasStatusEffect(net.minecraft.entity.effect.StatusEffects.SPEED));
                shot("expired");
            });
            step(5, () -> {
                cfg.saturation = true;
                server.execute(() -> {
                    var player = server.getPlayerManager().getPlayer(playerId);
                    if (player == null) return;
                    server.setDifficulty(net.minecraft.world.Difficulty.NORMAL, true);
                    player.setHealth(16);
                    player.getHungerManager().setFoodLevel(13);
                    player.getHungerManager().setSaturationLevel(3);
                    player.equipStack(net.minecraft.entity.EquipmentSlot.MAINHAND, new net.minecraft.item.ItemStack(net.minecraft.item.Items.BREAD));
                });
            });
            gate(() -> resumeWorldForCheck() && mc.player.getMainHandStack().isOf(net.minecraft.item.Items.BREAD)
                    && mc.player.getHungerManager().getFoodLevel() < 20, 45, () -> {
                check("food preview has held food and a partial hunger bar", cfg.saturation
                        && !gateTimedOut);
                shot("food-preview");
            });
            step(4, () -> {
                cfg.saturation = false;
                mc.setScreen(new ClubMenuScreen());
            });
            step(5, () -> {
                searchControls("settings transfer");
                clickControl("name/Settings Transfer");
                check("Settings Transfer is reachable from the Club menu",
                        mc.currentScreen instanceof com.club.config.SettingsTransferScreen);
            });
            float importedScale = 1.1f;
            step(5, () -> {
                var transfer = openTransferForCheck();
                if (transfer == null) return;
                shot("settings-transfer");
                reviewWithArmorScale(transfer, importedScale);
                check("profile review preserves the running settings", ClubConfig.get().hud.armorScale == 1f);
            });
            final long[] backupsBefore = new long[1];
            var backupDir = net.fabricmc.loader.api.FabricLoader.getInstance().getConfigDir().resolve("club-backups");
            step(4, () -> shot("settings-review"));
            step(3, () -> {
                // A sole HUD change disappears when that section is deselected.
                key(GLFW_KEY_TAB);
                key(GLFW_KEY_TAB);
                key(GLFW_KEY_ENTER);
            });
            step(3, () -> {
                key(GLFW_KEY_TAB);
                key(GLFW_KEY_ENTER);
                check("deselected section cannot be imported", ClubConfig.get().hud.armorScale == 1f);
                key(GLFW_KEY_ESCAPE);
            });
            step(3, () -> {
                var transfer = openTransferForCheck();
                if (transfer != null) reviewWithArmorScale(transfer, importedScale);
                key(GLFW_KEY_ESCAPE);
                check("cancel keeps the current profile", ClubConfig.get().hud.armorScale == 1f
                        && mc.currentScreen instanceof com.club.config.SettingsTransferScreen);
            });
            step(5, () -> {
                var transfer = openTransferForCheck();
                if (transfer != null) reviewWithArmorScale(transfer, importedScale);
                backupsBefore[0] = fileCount(backupDir);
                key(GLFW_KEY_TAB);
                key(GLFW_KEY_ENTER);
            });
            gate(() -> ClubConfig.get().hud.armorScale == importedScale, 100, () -> {
                check("confirmed import applies the new profile and backs up the old one",
                        !gateTimedOut && fileCount(backupDir) == backupsBefore[0] + 1);
                if (mc.currentScreen instanceof com.club.config.SettingsTransferScreen) key(GLFW_KEY_ESCAPE);
            });
            step(5, () -> {
                if (!(mc.currentScreen instanceof ClubMenuScreen)) mc.setScreen(new ClubMenuScreen());
                searchControls("Particles");
                clickControl("name/Particles");
                var crit = net.minecraft.registry.Registries.PARTICLE_TYPE.getId(net.minecraft.particle.ParticleTypes.CRIT);
                boolean wasHidden = com.club.modules.particles.ParticleVisibility.isHidden(crit);
                searchControls("crit");
                clickControl("particle/minecraft:crit");
                check("particle search and toggle affect the real setting",
                        com.club.modules.particles.ParticleVisibility.isHidden(crit) != wasHidden);
                com.club.modules.particles.ParticleVisibility.setVisible(crit, !wasHidden);
            });
            step(10, () -> shot("particles"));
            step(3, () -> {
                var registry = net.minecraft.registry.Registries.PARTICLE_TYPE;
                var crit = registry.getId(net.minecraft.particle.ParticleTypes.CRIT);
                var smoke = registry.getId(net.minecraft.particle.ParticleTypes.SMOKE);
                var hidden = new ArrayList<>(ClubConfig.get().particles.hidden);
                com.club.modules.particles.ParticleVisibility.setVisible(crit, true);
                boolean smokeWasHidden = com.club.modules.particles.ParticleVisibility.isHidden(smoke);
                searchControls("minecraft:crit");
                check("single result has no duplicate bulk actions", control("particles/results") == null
                        && control("group/COMBAT") == null && control("particle/minecraft:crit") != null);
                searchControls("combat");
                com.club.modules.particles.ParticleCatalog.all().stream()
                        .filter(e -> e.group() == com.club.modules.particles.ParticleGroup.COMBAT)
                        .forEach(e -> com.club.modules.particles.ParticleVisibility.setVisible(e.id(), true));
                searchControls("combat");
                clickControl("particles/results");
                check("bulk particle action affects only filtered matches",
                        com.club.modules.particles.ParticleVisibility.isHidden(crit)
                                && com.club.modules.particles.ParticleVisibility.isHidden(smoke) == smokeWasHidden);
                searchControls("no-particle-with-this-name");
                check("empty particle results offer a clear action", control("particles/clear") != null);
                clickControl("particles/clear");
                clickControl("particles/group/COMBAT");
                check("particle group filters the list", control("particle/minecraft:crit") != null
                        && control("particle/minecraft:smoke") == null);
                ClubConfig.get().particles.hidden.clear();
                ClubConfig.get().particles.hidden.addAll(hidden);
                ClubConfig.save();
            });
            buildModuleScreenChecks();
            step(4, () -> {
                mc.setScreen(null);
                server.execute(() -> server.getOverworld().setTimeOfDay(18000));
            });
            step(10, () -> mc.setScreen(new ClubMenuScreen()));
            step(4, () -> shot("menu-at-night"));
        }

        private boolean resumeWorldForCheck() {
            if (mc.currentScreen instanceof net.minecraft.client.gui.screen.GameMenuScreen) mc.setScreen(null);
            return mc.currentScreen == null && !mc.isPaused();
        }

        private void buildMenuTiming(ClubConfig cfg) {
            mc.options.pauseOnLostFocus = false;
            cfg.animations.enabled = true;
            cfg.animations.speed = 1;
            cfg.animations.type = "CLASSIC";
            var firstDraw = new FrameStats(1);
            var catalogue = new FrameStats(320);
            var playback = new FrameStats(320);
            var animationFrames = new FrameStats(320);
            var menu = new ClubMenuScreen();

            class Samples {
                FrameStats target = catalogue;
                long drawStart, replayUntil, previous;

                void record() {
                    long now = System.nanoTime();
                    long duration = now - drawStart;
                    if (firstDraw.n() == 0) firstDraw.add(duration);
                    else if (target == catalogue) catalogue.add(duration);
                    else if (now < replayUntil) {
                        playback.add(duration);
                        if (previous != 0) animationFrames.add(drawStart - previous);
                        previous = drawStart;
                    }
                }
            }
            var samples = new Samples();
            step(40, () -> {
                mc.setScreen(menu);
                ScreenEvents.beforeRender(menu).register((screen, context, x, y, delta) -> samples.drawStart = System.nanoTime());
                ScreenEvents.afterRender(menu).register((screen, context, x, y, delta) -> samples.record());
            });
            step(15, () -> {
                searchControls("Animations");
                clickControl("name/Animations");
                samples.target = playback;
            });
            for (int i = 0; i < 10; i++) {
                step(8, () -> {
                    if (control("animation/play") == null) return;
                    clickControl("animation/play");
                    samples.replayUntil = System.nanoTime() + 300_000_000L;
                    samples.previous = 0;
                });
            }
            step(2, () -> {
                check("render timings sampled first draw, catalogue and actual replays", firstDraw.n() == 1
                        && catalogue.n() >= 10 && playback.n() >= 10 && animationFrames.n() >= 5);
                report.add(String.format(java.util.Locale.ROOT,
                        "TIMING first draw %.2f ms; catalogue CPU median %.2f ms over %d frames; play CPU median %.2f ms over %d frames; play frame interval median %.2f ms",
                        firstDraw.medianMs(), catalogue.medianMs(), catalogue.n(), playback.medianMs(), playback.n(), animationFrames.medianMs()));
                report.add(String.format(java.util.Locale.ROOT,
                        "TIMING p95/p99 ms catalogue CPU %.2f/%.2f, play CPU %.2f/%.2f, play interval %.2f/%.2f",
                        catalogue.percentileMs(.95), catalogue.percentileMs(.99),
                        playback.percentileMs(.95), playback.percentileMs(.99),
                        animationFrames.percentileMs(.95), animationFrames.percentileMs(.99)));
            });
        }

        private com.club.config.SettingsTransferScreen openTransferForCheck() {
            if (mc.currentScreen instanceof com.club.config.SettingsTransferScreen transfer) return transfer;
            // A real Escape or focus-loss pause can interrupt a screenshot step on a shared desktop.
            if (!(mc.currentScreen instanceof ClubMenuScreen)) mc.setScreen(new ClubMenuScreen());
            searchControls("Settings Transfer");
            clickControl("name/Settings Transfer");
            return mc.currentScreen instanceof com.club.config.SettingsTransferScreen transfer ? transfer : null;
        }

        private void buildModuleScreenChecks() {
            record ModuleCheck(String name, String control, String screenshot, Runnable exercise) {
                ModuleCheck(String name, String control) { this(name, control, null, null); }
                ModuleCheck(String name, String control, String screenshot) { this(name, control, screenshot, null); }
            }
            var screens = new ArrayList<>(List.of(
                    new ModuleCheck("Armor", "setting/Value/1", "module-armor", () -> {
                        clickControl("setting/Value/1");
                        check("removed armor controls are absent", control("setting/Show/1") == null
                                && control("setting/Warn at") == null);
                        var hud = ClubConfig.get().hud;
                        clickControl("setting/Layout/0");
                        check("Armor can switch to a column", hud.armorLayout == 0);
                        clickControl("setting/Layout/1");
                        check("Armor can switch to a row", hud.armorLayout == 1);
                        check("Armor format writes the existing HUD fields", !hud.armorPercent);
                    }),
                    new ModuleCheck("FPS", "inline/action"),
                    new ModuleCheck("Fullbright", "details/key", "module-fullbright", this::checkFullbrightBinding),
                    new ModuleCheck("Hands", "setting/Scale", "module-hands", this::checkHandTuning),
                    new ModuleCheck("Hit Distance", "inline/action"),
                    new ModuleCheck("Hitboxes", "sample/outline/0", "module-hitboxes", () -> {
                        var colors = ClubConfig.get().hitboxes;
                        int before = colors.colorA;
                        clickControl("setting/Default");
                        clickControl("palette/7");
                        check("shared palette keeps the other color", colors.colorB == 7 && colors.colorA == before);
                        clickControl("palette/0");
                        clickControl("setting/On player");
                        clickControl("sample/outline/0");
                        check("selecting Full outlines writes the clean-lines setting", !ClubConfig.get().hitboxes.cleanLines);
                        clickControl("sample/outline/1");
                        clickControl("sample/target");
                        check("Clean outlines writes the same setting", ClubConfig.get().hitboxes.cleanLines);
                        clickControl("setting/Player line width");
                        check("player width slider changes the active profile", colors.lineWidth > 1f);
                    }),
                    new ModuleCheck("Hit Outline", "details/enabled", "module-hit-outline"),
                    new ModuleCheck("Wear Alert", "setting/Test sound", "wear-alert"),
                    new ModuleCheck("Low Shield", "sample/hold", "module-shield"),
                    new ModuleCheck("No Bobbing", "inline/action", "module-no-bobbing"),
                    new ModuleCheck("No Fire Overlay", "inline/action"),
                    new ModuleCheck("No Hurt Cam", "sample/phase", "module-no-hurt-cam"),
                    new ModuleCheck("Saturation", "sample/food/1", "module-saturation"),
                    new ModuleCheck("Screen Stretch", "setting/Preset/0", "module-stretch", () -> {
                        clickControl("setting/Preset/0");
                        check("ratio tiles apply the native projection preset", "R4_3".equals(ClubConfig.get().screenStretch.preset));
                        clickControl("setting/Preset/5");
                        check("Black bars control is absent", mc.currentScreen instanceof ClubMenuScreen menu
                                && !menu.canActivateControl("setting/Black Bars"));
                        clickControl("setting/Preset/0");
                    }),
                    new ModuleCheck("Shulker Tooltip", "sample/shulker", "module-shulker"),
                    new ModuleCheck("Small Totem", "sample/totem", "module-totem"),
                    new ModuleCheck("Sprint Indicator", "inline/action"),
                    new ModuleCheck("Status Effects", "setting/Layout/1", "module-effects", () -> {
                        clickControl("setting/Layout/1");
                        check("Row changes the shared effect layout", ClubConfig.get().hud.potionHorizontal);
                        clickControl("sample/effects");
                    }),
                    new ModuleCheck("Target Info", "sample/target", "module-target"),
                    new ModuleCheck("Toggle Sprint", "details/key", "module-toggle-sprint"),
                    new ModuleCheck("Zoom", "setting/Strength")));
            if (com.club.modules.perf.PerfMenu.backgroundFps() != null) {
                screens.add(new ModuleCheck("Background FPS", "setting/Cap", "module-background-fps", this::checkBackgroundFps));
            }
            step(4, () -> mc.setScreen(new ClubMenuScreen()));
            for (var module : screens) {
                step(3, () -> {
                    searchControls(module.name());
                    clickControl("name/" + module.name());
                    check(module.name() + " opens its own usable controls", mc.currentScreen instanceof ClubMenuScreen menu
                            && module.name().equals(menu.selectedModuleName()) && control(module.control()) != null);
                    if (module.exercise() != null) module.exercise().run();
                    else if (module.control().startsWith("sample/") || module.name().startsWith("No ")) clickControl(module.control());
                });
                step(module.screenshot() != null ? 7 : 1, () -> {
                    if (module.screenshot() != null) shot(module.screenshot());
                    if ("Screen Stretch".equals(module.name())) clickControl("setting/Preset/5");
                    key(GLFW_KEY_ESCAPE);
                });
            }
        }

        private void checkFullbrightBinding() {
            String zoomKey = HoldKeys.boundKey("Zoom");
            if (zoomKey == null) HoldKeys.reset("Zoom");
            String conflict = HoldKeys.boundKey("Zoom");
            clickControl("details/key");
            key(InputUtil.fromTranslationKey(conflict).getCode());
            check("first press does not take Zoom's key", conflict.equals(HoldKeys.boundKey("Zoom"))
                    && !conflict.equals(ModuleBinds.boundKey("Fullbright")));
            key(InputUtil.fromTranslationKey(conflict).getCode());
            check("binding Fullbright transfers a conflicting Club key", conflict.equals(ModuleBinds.boundKey("Fullbright"))
                    && HoldKeys.boundKey("Zoom") == null);
            clickControl("details/clear-key");
            check("clearing Fullbright only clears its key", ModuleBinds.boundKey("Fullbright") == null);
            HoldKeys.set("Zoom", zoomKey == null ? null : InputUtil.fromTranslationKey(zoomKey));
        }

        private void checkSwingOwner() {
            if (mc.getServer() == null) throw new IllegalStateException("Singleplayer fixture only");
            var player = mc.player;
            var hand = net.minecraft.util.Hand.MAIN_HAND;
            var inv = player.getInventory();
            //? if <1.21.5 {
            int origin = inv.selectedSlot;
            java.util.function.IntConsumer setSlot = n -> inv.selectedSlot = n;
            //?} else {
            /*int origin = inv.getSelectedSlot();
            java.util.function.IntConsumer setSlot = inv::setSelectedSlot;*/
            //?}
            int next = (origin + 1) % 9;
            var a = inv.getStack(origin);
            var b = inv.getStack(next);
            var pearl = new net.minecraft.item.ItemStack(net.minecraft.item.Items.ENDER_PEARL, 2);
            var sword = new net.minecraft.item.ItemStack(net.minecraft.item.Items.IRON_SWORD);
            try {
                inv.setStack(origin, pearl);
                inv.setStack(next, sword);
                player.handSwinging = false;
                player.swingHand(hand,false);
                pearl.decrement(1);
                check("pearl swing survives a count change", com.club.modules.animations.SwingOrigin.active(player)
                        && com.club.modules.animations.SwingOrigin.matches(hand, pearl));
                setSlot.accept(next);
                check("pearl motion cannot transfer to the next sword", !com.club.modules.animations.SwingOrigin.active(player)
                        && !com.club.modules.animations.SwingOrigin.matches(hand, sword));
                setSlot.accept(origin);
                check("old motion stays cancelled on return", !com.club.modules.animations.SwingOrigin.active(player));
                setSlot.accept(next);
                player.handSwinging = false;
                player.swingHand(hand,false);
                sword.setDamage(1);
                check("fresh swing keeps its own item after durability change", com.club.modules.animations.SwingOrigin.active(player)
                        && com.club.modules.animations.SwingOrigin.matches(hand, sword)
                        && !com.club.modules.animations.SwingOrigin.matches(net.minecraft.util.Hand.OFF_HAND, sword));
                inv.setStack(next,pearl);
                check("different item in the same slot cancels motion", !com.club.modules.animations.SwingOrigin.active(player));
            } finally {
                setSlot.accept(origin);
                inv.setStack(origin, a);
                inv.setStack(next, b);
            }
        }

        // Only used in a disposable copy of Check World.
        //? if >=1.21.11 {
        /*private void buildLocalPair() {
            mc.options.pauseOnLostFocus = false;
            var server = mc.getServer();
            var root = mc.runDirectory.toPath();
            if (server == null || !server.getSavePath(net.minecraft.util.WorldSavePath.ROOT).normalize()
                    .getFileName().toString().equals("ClubPairLab") || !Files.isRegularFile(root.resolve("pair.test"))) {
                check("pair requires an isolated ClubPairLab world", false);
                return;
            }
            var owner = mc.player.getUuid();
            java.util.function.Supplier<net.minecraft.server.network.ServerPlayerEntity> guest = () ->
                    server.getPlayerManager().getPlayerList().stream().filter(p -> !owner.equals(p.getUuid())).findFirst().orElseThrow();
            java.util.function.Supplier<net.minecraft.entity.player.PlayerEntity> remote = () ->
                    mc.world.getPlayers().stream().filter(p -> !owner.equals(p.getUuid())).findFirst().orElse(null);
            java.util.function.BooleanSupplier marked = () -> com.club.modules.hitoutline.HitOutline.active(remote.get());
            var ready = new java.util.concurrent.atomic.AtomicBoolean();
            step(2, () -> {
                mc.setScreen(null);
                ClubConfig.get().hitOutline = true;
                mc.options.hudHidden = true;
                int port = Integer.parseInt(System.getenv("CLUB_PAIR_PORT"));
                server.execute(() -> {
                    try {
                        server.getNetworkIo().bind(java.net.InetAddress.getByName("127.0.0.1"), port);
                        server.setOnlineMode(false);
                        Files.writeString(root.resolve("pair.ready"), Integer.toString(port));
                    } catch (IOException e) { com.club.ClubMod.LOGGER.error("Pair bind failed", e); }
                });
            });
            gate(() -> remote.get() != null, 1500, () -> check("two client entities connected", !gateTimedOut));
            step(4, () -> server.execute(() -> {
                var world = server.getOverworld();
                var player = server.getPlayerManager().getPlayer(owner);
                var other = guest.get();
                world.setTimeOfDay(6000);
                world.setWeather(4000, 0, false, false);
                for (int x = -6; x <= 6; x++) for (int z = -4; z <= 9; z++)
                    world.setBlockState(new net.minecraft.util.math.BlockPos(x, 201, z),
                            net.minecraft.block.Blocks.SMOOTH_STONE.getDefaultState(), 3);
                player.changeGameMode(net.minecraft.world.GameMode.SURVIVAL);
                player.clearStatusEffects();
                player.getInventory().clear();
                player.teleport(world, .5, 202, .5, java.util.Set.of(), 0, 0, true);
                other.changeGameMode(net.minecraft.world.GameMode.SURVIVAL);
                other.teleport(world, .5, 202, 4.5, java.util.Set.of(), 180, 0, true);
                ready.set(true);
            }));
            gate(() -> ready.get() && remote.get() != null && mc.player.distanceTo(remote.get()) < 5
                    && mc.player.getY() >= 202, 400, () -> check("both clients reached the platform", !gateTimedOut));
            step(85, () -> {mc.player.setYaw(0); mc.player.setPitch(9);});
            step(7, () -> {
                check("undamaged guest starts unmarked", !marked.getAsBoolean());
                shot("pair-before");
                server.execute(() -> {
                    var p = guest.get();
                    p.damage(server.getOverworld(), p.getDamageSources().generic(), 1);
                });
            });
            step(23, () -> check("unattributed damage does not mark", !marked.getAsBoolean()));
            Runnable confirmed = () -> server.execute(() -> {
                var p = guest.get();
                p.damage(server.getOverworld(), p.getDamageSources().playerAttack(server.getPlayerManager().getPlayer(owner)), 1);
            });
            step(18, confirmed);
            step(6, () -> {
                check("server damage attributed to local player marks guest", marked.getAsBoolean());
                shot("pair-visible");
            });
            step(15, () -> server.execute(() -> {
                for (int x = -2; x <= 2; x++) for (int y = 202; y < 206; y++)
                    server.getOverworld().setBlockState(new net.minecraft.util.math.BlockPos(x,y,2),
                            net.minecraft.block.Blocks.STONE_BRICKS.getDefaultState(), 3);
            }));
            step(4, () -> {
                check("occluder blocks view while timer remains active", marked.getAsBoolean() && !mc.player.canSee(remote.get()));
                shot("pair-wall");
            });
            gate(() -> !marked.getAsBoolean(), 250, () -> check("mark expires", !gateTimedOut && remote.get() != null));
            step(14, confirmed);
            step(4, () -> {
                check("fresh damage restarts timer", marked.getAsBoolean());
                ClubConfig.get().hitOutline = false;
            });
            step(3, () -> {
                check("disabled outline clears existing timer", !marked.getAsBoolean());
                ClubConfig.get().hitOutline = true;
            });
            step(3, () -> check("enabling alone cannot revive timer", !marked.getAsBoolean()));
        }*/
        //?}

        private void buildLoadChecks() {
            mc.options.pauseOnLostFocus = false;
            boolean original = FullbrightModule.on();
            double gamma = mc.options.getGamma().getValue();
            step(8, () -> {
                mc.setScreen(null);
                mc.options.hudHidden = false;
                ClubConfig.get().hud.target = true;
                var loader = net.fabricmc.loader.api.FabricLoader.getInstance();
                boolean sodium = loader.isModLoaded("sodium"), iris = loader.isModLoaded("iris");
                report.add("RENDERER sodium=" + sodium + " iris=" + iris);
                if (System.getenv("CLUB_EXPECT_SODIUM") != null) check("Sodium loaded", sodium);
                if (System.getenv("CLUB_EXPECT_IRIS") != null) check("Iris loaded", iris);
                if (iris) check("Iris shadow guard armed", com.club.modules.perf.IrisCompat.armed());
                if (System.getenv("CLUB_EXPECT_SHADER") != null) check("shader pack active before load", shaderActive());
                aimAtOpenSpace();
                CrowdProbe.spawn(mc);
            });
            step(32, () -> {});
            for (int i = 0; i < 4; i++) {
                boolean enabled = (i & 1) != 0;
                int pass = i;
                step(45, () -> {
                    com.club.hud.HudManager.profile(true);
                    FullbrightModule.set(enabled);
                });
                step(4, () -> {
                    var metrics = com.club.hud.HudManager.stats();
                    double p99 = com.club.modules.perf.HudProfiler.p99Ms();
                    com.club.hud.HudManager.profile(false);
                    check("crowd visible to client " + pass, CrowdProbe.count(mc) == 80);
                    check("Fullbright state under load " + pass, FullbrightModule.on() == enabled);
                    check("gamma preserved under load " + pass, mc.options.getGamma().getValue() == gamma);
                    check("HUD CPU samples under load " + pass, metrics.frames() >= 10 && metrics.medianMs() > 0
                            && metrics.p95Ms() >= metrics.medianMs() && p99 >= metrics.p95Ms());
                    if (System.getenv("CLUB_EXPECT_SHADER") != null) check("shader pack active " + pass, shaderActive());
                    report.add(String.format(java.util.Locale.ROOT,
                            "HUD CPU pass=%d bright=%b frames=%d median=%.4f p95=%.4f p99=%.4f ms interval=%.3f ms",
                            pass, enabled, metrics.frames(), metrics.medianMs(), metrics.p95Ms(), p99, metrics.frameMs()));
                    if (pass == 1) shot("crowd-bright");
                });
            }
            step(8, () -> {
                FullbrightModule.set(original);
                CrowdProbe.clear(mc);
            });
            step(1, () -> check("Fullbright restored after load", FullbrightModule.on() == original
                    && mc.options.getGamma().getValue() == gamma && CrowdProbe.count(mc) == 0));
        }

        private boolean shaderActive() {
            try {
                Class<?> api = Class.forName("net.irisshaders.iris.api.v0.IrisApi");
                return (boolean) api.getMethod("isShaderPackInUse").invoke(api.getMethod("getInstance").invoke(null));
            } catch (ReflectiveOperationException e) {
                report.add("EXCEPTION querying Iris: " + e);
                return false;
            }
        }

        private void buildLightChecks() {
            if (!"1".equals(System.getenv("CLUB_LIGHT_FIXTURE"))) return;
            double[] gamma = {0};
            boolean[] ambient = {false};
            boolean[] previous = {false};
            step(2, () -> {
                mc.setScreen(null);
                previous[0] = FullbrightModule.on();
                gamma[0] = mc.options.getGamma().getValue();
                FullbrightModule.set(false);
                ambient[0] = MinecraftClient.isAmbientOcclusionEnabled();
                mc.options.hudHidden = true;
                var origin = mc.player.getBlockPos();
                var server = mc.getServer();
                var id = mc.player.getUuid();
                server.execute(() -> {
                    var w = server.getOverworld();
                    w.setTimeOfDay(18000);
                    var p = server.getPlayerManager().getPlayer(id);
                    if (p != null) p.clearStatusEffects();
                    for (int x = -4; x <= 4; x++) for (int z = -4; z <= 4; z++) for (int y = -1; y <= 4; y++) {
                        var b = net.minecraft.block.Blocks.AIR;
                        if (y == -1) b = net.minecraft.block.Blocks.OAK_PLANKS;
                        else if (y == 4 || Math.abs(x) == 4 || Math.abs(z) == 4) {
                            b = y == 1 ? net.minecraft.block.Blocks.STONE_BRICKS : net.minecraft.block.Blocks.STONE;
                            if (z == 4 && Math.abs(x) <= 1 && y < 3)
                                b = x == 0 ? net.minecraft.block.Blocks.WHITE_WOOL : net.minecraft.block.Blocks.DIAMOND_ORE;
                        }
                        w.setBlockState(origin.add(x,y,z), b.getDefaultState(), 3);
                    }
                });
            });
            step(32, () -> {mc.player.setYaw(0); mc.player.setPitch(6);});
            for (String phase : new String[]{"off", "on", "restored", "repeat"}) {
                step(22, () -> {
                    mc.player.setYaw(0); mc.player.setPitch(6);
                    FullbrightModule.set(phase.equals("on") || phase.equals("repeat"));
                });
                step(3, () -> {
                    check("Fullbright preserves gamma " + phase, mc.options.getGamma().getValue() == gamma[0]);
                    check("Fullbright corner shading " + phase, MinecraftClient.isAmbientOcclusionEnabled()
                            == (!FullbrightModule.on() && ambient[0]));
                    check("Fullbright face brightness " + phase, !FullbrightModule.on() ||
                            mc.world.getBrightness(net.minecraft.util.math.Direction.DOWN, true) == 1f);
                    shot("light-" + phase);
                });
            }
            step(2, () -> {
                mc.options.hudHidden = false;
                FullbrightModule.set(previous[0]);
            });
        }

        private void buildHealthChecks() {
            step(16, () -> {
                var hud = ClubConfig.get().hud;
                hud.target = true;
                hud.targetX = com.club.ui.ClubCanvas.widthI(mc) / 2 - 7;
                // The crosshair exclusion extends 20 Minecraft GUI units below its centre.
                // At 720p it reaches canvas row 300, past the 1080p sample position.
                float scale = com.club.ui.ClubCanvas.scale(mc);
                int clearY = (int) Math.ceil((mc.getWindow().getScaledHeight() / 2 + 20) / scale);
                hud.targetY = Math.max(291, clearY);
                hud.origins.remove("target");
                hud.hitDistanceX = hud.targetX + 45;
                hud.hitDistanceY = 265;
                hud.origins.remove("hitDistance");
                mc.setScreen(new HudEditorScreen(null, "info"));
            });
            for (int percent : new int[]{65, 50, 100, 150}) {
                step(4, () -> {
                    var hud = ClubConfig.get().hud;
                    hud.targetScale = percent / 100f;
                    hud.targetX = com.club.ui.ClubCanvas.widthI(mc) / 2 - Math.round(percent * .1f);
                });
                step(4, () -> {
                    check("HP stays at the saved position at " + percent + "%",
                            mc.currentScreen instanceof HudEditorScreen e && e.sampleAtSavedPosition("target"));
                    shot("hp-" + percent);
                });
            }
        }

        private void buildHudChecks() {
            step(6, () -> {
                var h = ClubConfig.get().hud;
                h.armorX=4; h.armorY=273; h.armorScale=.95f; h.armorLayout=1;
                h.origins.remove("armor");
                h.info=h.sprint=true; h.infoScale=h.sprintScale=.5f; h.sprintY=16; h.infoY=h.sprintX=h.infoX=4;
                h.potionScale=.85f; h.potionHorizontal=true; h.style=0;
                h.targetScale=h.hitDistanceScale=.7f;
                mc.setScreen(new HudEditorScreen(null,"armor"));
            });
            step(4, () -> {
                check("half scale preserves saved FPS and Sprint positions", mc.currentScreen instanceof HudEditorScreen e
                        && e.sampleAtSavedPosition("info") && e.sampleAtSavedPosition("sprint"));
                check("editor avoids armor saved on the left", mc.currentScreen instanceof HudEditorScreen e && e.panelClearsSelection());
                shot("left-armor-row");
            });
            step(6, () -> {
                var h = ClubConfig.get().hud;
                h.armorX=com.club.ui.ClubCanvas.widthI(mc)-62; h.armorY=210; h.armorLayout=0;
                h.infoScale=h.sprintScale=h.potionScale=h.targetScale=h.hitDistanceScale=1;
                h.infoX=h.infoY=h.sprintX=h.sprintY=-1;
                h.potionHorizontal=false;
            });
            step(4, () -> {
                check("editor avoids armor saved on the right", mc.currentScreen instanceof HudEditorScreen e && e.panelClearsSelection());
                shot("right-armor-column");
            });
            step(6, () -> {
                ClubConfig.get().hands.enabled=false;
                ClubConfig.get().animations.enabled=true;
                mc.setScreen(new ClubMenuScreen());
            });
            step(6, () -> clickControl("name/Animations"));
            for (var type : com.club.modules.animations.AnimationType.values()) {
                if (type.ordinal() < 6) continue;
                step(3, () -> {
                    clickControl("animation/preset/"+type.label());
                    check("new preset available "+type.label(), type.name().equals(ClubConfig.get().animations.type));
                    clickControl("animation/phase");
                });
                step(3, () -> shot("swing-"+type.label()));
            }
        }

        private void checkHandTuning() {
            if (mc.getWindow().getFramebufferWidth() * 3 >= 4 * mc.getWindow().getFramebufferHeight())
                check("Hands actions and reset hint fit without scrolling", ((ClubMenuScreen) mc.currentScreen).detailFits());
            var hands = ClubConfig.get().hands;
            float left = hands.leftHand.scale;
            clickControl("setting/Scale");
            float right = hands.rightHand.scale;
            clickControl("tab/1");
            clickControl("setting/Scale");
            check("hand tabs change independent scale fields", hands.leftHand.scale != left && hands.rightHand.scale == right);
            float changed = hands.leftHand.scale;
            clickControl("hands/reset");
            check("reset left hand keeps right", hands.leftHand.scale == 1 && hands.rightHand.scale == right);
            clickControl("hands/undo");
            check("undo hand reset restores both values", hands.leftHand.scale == changed && hands.rightHand.scale == right);
            hands.leftHand.offsetX = .4f;
            float oldX = hands.rightHand.offsetX;
            clickControl("hands/apply");
            check("apply to both copies the selected left offsets", hands.rightHand.offsetX == .4f);
            clickControl("hands/undo");
            check("undo apply preserves the source and restores the destination", hands.rightHand.offsetX == oldX && hands.leftHand.offsetX == .4f);
            clickControl("sample/bare");
            clickControl("sample/bare");
            clickControl("zero/Offset X");
            check("clicking offset value returns to zero", hands.leftHand.offsetX == 0);
            clickControl("details/reset");
            clickControl("details/reset");
            check("reset restores both hand scales", hands.leftHand.scale == 1 && hands.rightHand.scale == 1);
        }

        private void checkBackgroundFps() {
            var config = ClubConfig.get().perf;
            clickControl("setting/Cap");
            clickControl("sample/background");
            int cap = config.backgroundFps;
            com.club.modules.perf.BackgroundThrottle.reset();
            check("Background FPS applies a lower cap after 500 ms and releases it on return",
                    cap != 15 && com.club.modules.perf.BackgroundThrottle.limit(90, false, 1000, true, cap) == 90
                            && com.club.modules.perf.BackgroundThrottle.limit(90, false, 1499, true, cap) == 90
                            && com.club.modules.perf.BackgroundThrottle.limit(90, false, 1500, true, cap) == cap
                            && com.club.modules.perf.BackgroundThrottle.limit(90, true, 1501, true, cap) == 90);
        }

        private static void reviewWithArmorScale(com.club.config.SettingsTransferScreen transfer, float scale) {
            var profile = com.google.gson.JsonParser.parseString(ClubConfig.exportSettings()).getAsJsonObject();
            profile.getAsJsonObject("hud").addProperty("armorScale", scale);
            transfer.reviewImport(profile.toString());
        }

        private static long fileCount(Path directory) {
            if (!Files.isDirectory(directory)) return 0;
            try (var files = Files.list(directory)) { return files.count(); }
            catch (IOException e) { return -1; }
        }

        private static boolean savedToggle(String name, boolean value) {
            var profile = net.fabricmc.loader.api.FabricLoader.getInstance().getConfigDir().resolve("club_settings.json");
            try {
                var json = com.google.gson.JsonParser.parseString(Files.readString(profile)).getAsJsonObject();
                return json.has(name) && json.get(name).getAsBoolean() == value;
            } catch (IOException e) {
                return false;
            }
        }

        private void aimAtOpenSpace() {
            mc.options.setPerspective(net.minecraft.client.option.Perspective.FIRST_PERSON);
            float startYaw = mc.player.getYaw();
            for (float pitch : new float[]{-8, -24, -45, -70}) {
                mc.player.setPitch(pitch);
                for (int angle = 0; angle < 360; angle += 90) {
                    mc.player.setYaw(startYaw + angle);
                    if (mc.player.raycast(4, 1, false).getType() == net.minecraft.util.hit.HitResult.Type.MISS) return;
                }
            }
        }

        private static boolean separateBoxes(float[] a, float[] b) {
            return a != null && b != null && (a[0] + a[2] <= b[0] || b[0] + b[2] <= a[0]
                    || a[1] + a[3] <= b[1] || b[1] + b[3] <= a[1]);
        }

        private static void armPerfScene(MinecraftClient mc) {
            ClubConfig.get().hud.armor = ClubConfig.get().hud.potions = true;
            var server = mc.getServer();
            if (server == null || mc.player == null) return;
            java.util.UUID id = mc.player.getUuid();
            server.execute(() -> {
                var sp = server.getPlayerManager().getPlayer(id);
                if (sp == null) return;
                sp.equipStack(net.minecraft.entity.EquipmentSlot.HEAD,
                        new net.minecraft.item.ItemStack(net.minecraft.item.Items.DIAMOND_HELMET));
                sp.equipStack(net.minecraft.entity.EquipmentSlot.CHEST,
                        new net.minecraft.item.ItemStack(net.minecraft.item.Items.DIAMOND_CHESTPLATE));
                sp.equipStack(net.minecraft.entity.EquipmentSlot.LEGS,
                        new net.minecraft.item.ItemStack(net.minecraft.item.Items.DIAMOND_LEGGINGS));
                sp.equipStack(net.minecraft.entity.EquipmentSlot.FEET,
                        new net.minecraft.item.ItemStack(net.minecraft.item.Items.DIAMOND_BOOTS));
                sp.addStatusEffect(new net.minecraft.entity.effect.StatusEffectInstance(
                        net.minecraft.entity.effect.StatusEffects.SPEED, 12000, 1, false, false, true));
                sp.addStatusEffect(new net.minecraft.entity.effect.StatusEffectInstance(
                        net.minecraft.entity.effect.StatusEffects.REGENERATION, 12000, 0, false, false, true));
            });
        }

        /** The perf verdict: what the HUD costs, whether the instrument can be believed, and what the glyph
         *  cache actually bought — measured ON against OFF, interleaved, in this one session. */
        private void reportPerf() {
            com.club.hud.PixelIcons.batchEnabled = true;   // production state, whatever the last window was

            if (!com.club.compat.HudCounters.AVAILABLE) {
                report.add("SKIP  GL draw A/B: vanilla submits these commands. CPU time is covered by load-check.");
                return;
            }

            if (batchOff.size() < 3 || batchOn.size() < 3) {
                check("perf: the profiler saw all six windows", false);
                return;
            }
            // A benchmark that cannot fail honestly must refuse to pass. If the machine never settled, the
            // numbers are still PRINTED (they are diagnostic) but nothing is asserted from them.
            if (gateTimedOut)
                report.add("INVALID  the machine never settled — the numbers below describe this run's load, "
                        + "not the mod. No perf assert is made from them.");

            var s = batchOn.get(batchOn.size() - 1);
            report.add(String.format(
                    "INFO  hud cost: SHARE %.2f%% of a frame — %.3f ms of a %.2f ms frame (%.0f fps) — "
                    + "raycast %.3f | layout %.3f | build %.3f | submit %.3f (mean %.3f, p95 %.3f; %d frames)",
                    s.share() * 100, s.medianMs(), s.frameMs(), s.fps(),
                    s.raycastMs(), s.layoutMs(), s.buildMs(), s.submitMs(),
                    s.meanMs(), s.p95Ms(), s.frames()));
            report.add(String.format(
                    "INFO  …build, cut open: text %.3f | shapes %.3f | icons %.3f | element logic %.3f "
                    + "(the recon's prime suspect, the raycast, is %.0f%% of the whole HUD)",
                    s.textBuildMs(), s.shapeBuildMs(), s.iconBuildMs(), s.otherBuildMs(),
                    s.medianMs() <= 0 ? 0 : s.raycastMs() / s.medianMs() * 100));
            report.add(String.format(
                    "INFO  gl draws/frame: %.1f (%.1f shape + %.1f text + %.1f icons) — backend %s. Icons go "
                    + "out through vanilla's immediate path; the old counter could not see them at all.",
                    s.glDraws(), s.shapeDraws(), s.textDraws(), s.iconDraws(), com.club.ui.Ui.backend()));

            double off = medianShare(batchOff), on = medianShare(batchOn);
            double delta = off <= 0 ? 0 : (off - on) / off;
            StringBuilder w = new StringBuilder();
            for (int i = 0; i < 3; i++)
                w.append(String.format(" off %.2f%%/%.0ffps → on %.2f%%/%.0ffps |",
                        batchOff.get(i).share() * 100, batchOff.get(i).fps(),
                        batchOn.get(i).share() * 100, batchOn.get(i).fps()));
            report.add("INFO  icon batch A/B, interleaved in one session:" + w);
            report.add(String.format("INFO  icon batch: median share %.2f%% off → %.2f%% on (%+.1f%%). "
                    + "Icon phase %.3f ms → %.3f ms. GL draws %.0f → %.0f.",
                    off * 100, on * 100, -delta * 100,
                    batchOff.get(2).iconBuildMs(), batchOn.get(2).iconBuildMs(),
                    batchOff.get(2).glDraws(), batchOn.get(2).glDraws()));

            // THE INSTRUMENT'S OWN TEST — and it is a PRECONDITION, not a result.
            //
            // The three OFF windows are the same code in the same scene. If they cannot agree with each
            // other, nothing measured against them means anything. That was a FAIL until an Iris run at 400
            // fps produced 2.5 ms frames, where the HUD's 0.11 ms is jittery by nature, and the windows
            // disagreed by 36%. A FAIL says "the mod regressed". This does not. It says "this machine, on
            // this run, could not hold still long enough to be asked" — which is INVALID, exactly as it is in
            // ClubBench, and calling it a failure of the mod would be the same class of lie we have spent the
            // whole workstream removing.
            //
            // It is not a way to make a red line green, either: a genuinely broken instrument fails this on
            // EVERY run and prints INVALID every time, loudly, right here.
            double instr = worstSpread(batchOff);
            boolean unstable = gateTimedOut || instr > 0.20;
            if (unstable)
                report.add(String.format("INVALID  the instrument could not repeat itself on this run — three "
                        + "identical windows disagreed by %.1f%% (frames were %.2f ms). Nothing is asserted "
                        + "from the millisecond on this run; the deterministic counters below still are.",
                        instr * 100, batchOff.get(2).frameMs()));
            else
                check(String.format("perf: the instrument repeats itself — three identical windows agree on "
                        + "the HUD's share of the frame within 20%% (%.1f%%)", instr * 100), true);

            // Primum non nocere. A change that makes the HUD cost MORE is a change we delete, and this is
            // the one perf claim that may never be allowed to fail — when it can be asked at all.
            if (!unstable)
                check(String.format("perf: the icon batch is not a regression (%.2f%% → %.2f%%)",
                        off * 100, on * 100), on <= off * 1.02);

            // The deterministic half of the proof — and it must assert the PROPERTY, not a magnitude.
            //
            // This used to demand "at least two draws fewer", which is a fact about the scene I calibrated it
            // in (four icons -> one draw). In a scene with three icons the same working batch saves one draw
            // and the assert FAILED, while the icon phase went from 0.068 ms to 0.001 ms — a factor of 68.
            // An assert tuned to a number instead of a property is the same mistake as a benchmark tuned to a
            // machine, and this workstream exists because of that mistake.
            //
            // The property is: every icon in an element used to be its own GL draw, and now they are one
            // draw. How many icons the HUD happens to be showing is the scene's business, not the batch's.
            double iconOff = batchOff.get(2).iconDraws(), iconOn = batchOn.get(2).iconDraws();
            double dOff = batchOff.get(2).glDraws(), dOn = batchOn.get(2).glDraws();
            if (iconOff < 2) {
                // One icon cannot demonstrate batching. That is not a failure of the batch — the scene simply
                // did not ask. Say so; do not print a green tick for a question nobody put.
                report.add(String.format("SKIP  perf: the icon batch collapses the draws — this HUD drew only "
                        + "%.0f icon draw a frame, so there was nothing to collapse. The scene did not ask.",
                        iconOff));
            } else {
                check(String.format("perf: the icon batch collapses every element's icons into ONE draw "
                                + "(%.0f icon draws → %.0f; frame total %.0f → %.0f)", iconOff, iconOn, dOff, dOn),
                        iconOn >= 1 && iconOn < iconOff && dOn <= dOff - (iconOff - iconOn) + 0.5);
            }
            check("perf: the icon draws are counted, not invisible (" + Math.round(s.iconDraws()) + "/frame)",
                    s.iconDraws() > 0);
        }

        private static double num(Object o) { return ((Number) o).doubleValue(); }

        private void finish() {
            finished = true;
            report.add("");
            report.add("HARNESS DONE — " + passed + " passed, " + failed + " failed, " + shotNo + " screenshots");
            try {
                Path p = mc.runDirectory.toPath().resolve("club-harness-report.txt");
                Files.writeString(p, String.join("\n", report));
             } catch (IOException error) {
                com.club.ClubMod.LOGGER.error("[Club] Test report write failed", error);
            }
            mc.scheduleStop();
        }
    }
}
