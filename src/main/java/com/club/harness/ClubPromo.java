package com.club.harness;

import com.club.config.ClubConfig;
import com.club.hud.HudManager;
import com.club.ui.hud.HudEditorScreen;
import com.club.ui.menu.ClubMenuScreen;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.option.GraphicsMode;
import net.minecraft.client.util.ScreenshotRecorder;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.registry.RegistryKey;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.resource.DataConfiguration;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.Difficulty;
import net.minecraft.world.GameMode;
// 1.21.11 moved GameRules to net.minecraft.world.rule and reworked how a rule is read/written — see the
// set-dressing step below. Measured: net.minecraft.world through 1.21.10, net.minecraft.world.rule in 1.21.11.
//? if <1.21.11 {
import net.minecraft.world.GameRules;
//?} else {
/*import net.minecraft.world.rule.GameRules;*/
//?}
import net.minecraft.world.Heightmap;
import net.minecraft.world.biome.Biome;
import net.minecraft.world.biome.BiomeKeys;
import net.minecraft.world.gen.GeneratorOptions;
import net.minecraft.world.gen.WorldPresets;
import net.minecraft.world.level.LevelInfo;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;


/**
 * The promo director (dev only — {@code CLUB_PROMO=1}, inert otherwise): drives the client to a scenic
 * place, at a chosen hour, with the vanilla HUD gone and the world empty, and captures the frames the
 * Modrinth gallery is built from.
 *
 * <p>Why this exists. The first gallery was shot in the dev world — a flat green plain, a crowd of mobs, the
 * vanilla hotbar and the debug FPS counter in frame — and the owner's verdict was "это просто скрины": not
 * a reason to press Download, and half the pixels were junk that sells nothing. You cannot fix that in a
 * compositor. It has to be fixed in the shot: a real vantage, real light, and nothing in frame that isn't
 * the world or Club.</p>
 *
 * <p>How the scene is staged WITHOUT chat commands: the world may have cheats off, and a promo run must not
 * depend on the owner's world settings. Everything here goes through the integrated server's own API on the
 * server thread — time, weather, difficulty, the entity purge, the teleport — so it works in any world,
 * including one the harness copied. The location is not hard-coded either: {@link ServerWorld#locateBiome}
 * is asked for the real thing (a peaks ridge, a cherry grove), so the shots survive a change of seed.</p>
 *
 * <p>The vanilla HUD goes away through {@code options.hudHidden} — F1, exactly what a player uses for a clean
 * screenshot — which would take the Club HUD down with it (HudManager checks that flag), so the manager gets
 * a promo bypass. Spectator mode does the rest: no hotbar, no health, no hand, and the camera can stand
 * where a player could not.</p>
 */
public final class ClubPromo {
    private ClubPromo() {}

    public static boolean enabled() { return System.getenv("CLUB_PROMO") != null; }

    public static void start() {
        Director d = new Director();
        ClientTickEvents.END_CLIENT_TICK.register(d::tick);
    }

    /**
     * The world the gallery is shot in. NOT the owner's dev world — that one is SUPERFLAT, which is the real
     * reason the first gallery was a green plain with mobs on it: there is nothing else in it to photograph.
     * A promo world is generated from a fixed seed, so a re-shoot is a re-run and not a new set of pictures.
     */
    private static final String WORLD = "club-promo-world";
    private static final long SEED = 4_073_942_105L;

    /** A staged frame: where to stand, when, which way to look, and what Club is showing.
     *  Biomes are a PREFERENCE LIST — terrain generation owes us nothing, so each scene names the vantage it
     *  wants and the ones it will settle for. */
    private record Scene(String name, List<RegistryKey<Biome>> biomes, long time, float yaw, float pitch,
                         int eyeUp, Runnable ui) {}

    private static final class Step {
        final Runnable action; final int settle; final BooleanSupplier until; final int timeout;
        Step(Runnable a, int s) { action = a; settle = s; until = null; timeout = 0; }
        Step(BooleanSupplier u, int t) { action = null; settle = 0; until = u; timeout = t; }
    }

    private static final class Director {
        private final MinecraftClient mc = MinecraftClient.getInstance();
        private final List<Step> steps = new ArrayList<>();
        private final List<String> log = new ArrayList<>();
        private int cursor = -1, wait, waited, shotNo;
        private boolean built, finished;

        private boolean creating;
        private volatile String problem;
        private volatile BlockPos camera;

        void tick(MinecraftClient client) {
            if (finished) return;
            if (problem != null) { finish(); return; }
            if (cursor < 0) {
                // No world? Make one. The promo does not borrow the player's world — it generates its own,
                // from a fixed seed, so what the gallery shows is reproducible and nobody's save is touched.
                if (mc.world == null || mc.player == null) {
                    if (!creating && mc.currentScreen != null && mc.getOverlay() == null) {
                        creating = true;
                        createWorld();
                    }
                    return;
                }
                if (mc.getServer() == null) return;
                // Staging changes the world. A quick-play world must never be treated as our own.
                if (!creating || !WORLD.equals(mc.getServer().getSaveProperties().getLevelName())) {
                    problem = "Refused to stage a world not created by this run";
                    finish();
                    return;
                }
                build(); cursor = 0; wait = 40;
                return;
            }
            if (wait-- > 0) return;
            if (cursor >= steps.size()) { finish(); return; }
            Step s = steps.get(cursor);
            if (s.until != null) {                       // a gate: hold here until the world is ready
                boolean ok;
                try { ok = s.until.getAsBoolean(); } catch (RuntimeException e) { problem = "Gate failed: " + e; return; }
                if (ok || ++waited > s.timeout) {
                    if (!ok) problem = "Gate timed out at step " + cursor + " after " + waited + " ticks";
                    cursor++; waited = 0;
                }
                return;
            }
            cursor++;
            try { s.action.run(); } catch (RuntimeException e) { problem = "Step " + cursor + " failed: " + e; }
            wait = s.settle;
        }

        /** Generate the promo world and drop into it — the vanilla "create world" path, without the screen. */
        private void createWorld() {
            log.add("CREATE " + WORLD + " (seed " + SEED + ")");
            //? if <1.21.5 {
            LevelInfo info = new LevelInfo(WORLD, GameMode.SPECTATOR, false, Difficulty.PEACEFUL,
                    true, new GameRules(), DataConfiguration.SAFE_MODE);
            //?} else {
            /*LevelInfo info = new LevelInfo(WORLD, GameMode.SPECTATOR, false, Difficulty.PEACEFUL,
                    true, new GameRules(net.minecraft.resource.featuretoggle.FeatureFlags.DEFAULT_ENABLED_FEATURES),
                    DataConfiguration.SAFE_MODE);*/
            //?}
            GeneratorOptions gen = new GeneratorOptions(SEED, true, false);
            mc.createIntegratedServerLoader().createAndStart(WORLD, info, gen,
                    //? if <1.21.5 {
                    drm -> drm.get(RegistryKeys.WORLD_PRESET).getOrThrow(WorldPresets.DEFAULT)
                              .createDimensionsRegistryHolder(),
                    //?} else {
                    /*drm -> drm.getOrThrow(RegistryKeys.WORLD_PRESET).getOrThrow(WorldPresets.DEFAULT)
                              .value().createDimensionsRegistryHolder(),*/
                    //?}
                    mc.currentScreen);   // where creation returns to if it fails
        }

        private void step(int settle, Runnable r) { steps.add(new Step(r, settle)); }
        private void until(int timeout, BooleanSupplier g) { steps.add(new Step(g, timeout)); }

        private void shot(String name) {
            log.add("CAMERA " + mc.player.getBlockPos().toShortString());
            String file = String.format("promo-%02d-%s.png", shotNo++, name);
            //? if <1.21.5 {
            ScreenshotRecorder.saveScreenshot(mc.runDirectory, file, mc.getFramebuffer(), t -> {});
            //?} else {
            /*ScreenshotRecorder.saveScreenshot(mc.runDirectory, file, mc.getFramebuffer(), 1, t -> {});*/
            //?}
            log.add("SHOT  " + file);
        }

        /** Run a job on the SERVER thread. It does not happen now — it happens when that thread gets to it,
         *  which is why every caller must then wait on {@link #serverIdle()}. The first cut of this director
         *  didn't, and the screenshots came back before the teleport did: four photographs of empty sky. */
        private volatile boolean serverDone = true;

        private void onServer(java.util.function.Consumer<MinecraftServer> job) {
            MinecraftServer server = mc.getServer();
            if (server == null) { problem = "No server"; return; }
            serverDone = false;
            server.execute(() -> {
                try { job.accept(server); }
                catch (RuntimeException e) { problem = "Server step failed: " + e; }
                finally { serverDone = true; }
            });
        }

        private boolean serverIdle() { return serverDone; }

        private ServerPlayerEntity serverPlayer(MinecraftServer server) {
            return server.getPlayerManager().getPlayer(mc.player.getUuid());
        }

        // ---- the shot list -----------------------------------------------------

        private void build() {
            if (built) return; built = true;
            ClubConfig cfg = ClubConfig.get();

            // ---- the set: an empty, quiet, good-looking world ----
            step(2, () -> onServer(server -> {
                ServerWorld w = server.getOverworld();
                // 1.21.11: getGameRules() moved from MinecraftServer to ServerWorld, get(..).set(..) became
                // setValue(..), and doDaylightCycle/doWeatherCycle were renamed ADVANCE_TIME/ADVANCE_WEATHER.
                //? if <1.21.11 {
                GameRules r = server.getGameRules();
                r.get(GameRules.DO_DAYLIGHT_CYCLE).set(false, server);   // the sun holds its position for the shot
                r.get(GameRules.DO_WEATHER_CYCLE).set(false, server);
                r.get(GameRules.DO_MOB_SPAWNING).set(false, server);
                //?} else {
                /*GameRules r = w.getGameRules();
                r.setValue(GameRules.ADVANCE_TIME, false, server);       // the sun holds its position for the shot
                r.setValue(GameRules.ADVANCE_WEATHER, false, server);
                r.setValue(GameRules.DO_MOB_SPAWNING, false, server);*/
                //?}
                server.setDifficulty(Difficulty.PEACEFUL, true);
                w.setWeather(6000, 0, false, false);                     // clear, and staying clear
                purge(w);
                ServerPlayerEntity sp = serverPlayer(server);
                if (sp == null) throw new IllegalStateException("No local player");
                sp.changeGameMode(GameMode.SPECTATOR);                   // no hotbar, no hand, no gravity
                // A HUD with nothing in it sells nothing. The player is a spectator — invisible, weightless,
                // and perfectly able to WEAR armour and carry effects, which is all our HUD reads. So the
                // Armor and Effects chips have real, live, slightly-worn data in them, and nobody has to fake
                // a screenshot.
                sp.equipStack(EquipmentSlot.HEAD,  worn(Items.NETHERITE_HELMET, 0.18f));
                sp.equipStack(EquipmentSlot.CHEST, worn(Items.NETHERITE_CHESTPLATE, 0.09f));
                sp.equipStack(EquipmentSlot.LEGS,  worn(Items.DIAMOND_LEGGINGS, 0.34f));
                sp.equipStack(EquipmentSlot.FEET,  worn(Items.DIAMOND_BOOTS, 0.51f));
                // Long enough that the timers read like a session, not a test: the shoot itself takes minutes,
                // and a chip counting down from 0:18 looks like something is about to break. No Night Vision —
                // it fights the shaderpack's lighting, which is the one thing in frame we did not write.
                sp.addStatusEffect(new StatusEffectInstance(StatusEffects.SPEED, 9600, 1, false, false));
                sp.addStatusEffect(new StatusEffectInstance(StatusEffects.REGENERATION, 7200, 0, false, false));
                sp.addStatusEffect(new StatusEffectInstance(StatusEffects.STRENGTH, 6000, 0, false, false));
            }));

            // ---- the language: the gallery is English, whatever this machine runs in ----
            // The dev client is Russian, and it showed: the Zoom popover's new conflict line came out as
            // "Also: Сохранить инструменты" in a frame meant for Modrinth. The name comes from VANILLA's own
            // translation table (deliberately — the player will go to THEIR Controls screen to fix it), so the
            // only fix is to shoot in English.
            step(2, () -> {
                if (!"en_us".equals(mc.getLanguageManager().getLanguage())) {
                    mc.getLanguageManager().setLanguage("en_us");
                    mc.options.language = "en_us";
                    mc.reloadResources();
                    log.add("LANG  forced en_us for the shoot");
                }
            });
            until(300, () -> mc.getOverlay() == null && "en_us".equals(mc.getLanguageManager().getLanguage()));   // the resource reload is asynchronous — let it land before anything is shot

            // Zoom ships on C, and so does vanilla's Save Toolbar Activator — so the popover, correctly, warns
            // about it. That warning is a real thing the OWNER still has to rule on (keep C, or move it), and
            // until he does, a gallery frame is not the place to hold the argument. The vanilla binding is
            // moved out of the way for the shoot only: no options.write() is called, so nothing on disk
            // changes and the next launch is exactly as it was.
            step(2, () -> {
                var toolbar = mc.options.saveToolbarActivatorKey;
                if (toolbar != null && !toolbar.isUnbound()) {
                    toolbar.setBoundKey(net.minecraft.client.util.InputUtil.UNKNOWN_KEY);
                    net.minecraft.client.option.KeyBinding.updateKeysByCode();
                    log.add("STAGE unbound vanilla Save Toolbar Activator (in memory only) — see the C-key question");
                }
            });

            // ---- the camera: everything the player's own settings would otherwise dictate ----
            step(10, () -> {
                // 1.21.11 renamed getGraphicsMode() to getPreset(); the option's change-callback is
                // GameOptions.applyGraphicsMode, so setValue still applies the preset exactly as before.
                //? if <1.21.11 {
                mc.options.getGraphicsMode().setValue(GraphicsMode.FANCY);
                //?} else {
                /*mc.options.getPreset().setValue(GraphicsMode.FANCY);*/
                //?}
                mc.options.getViewDistance().setValue(16);        // a horizon, not a wall of fog (and not a
                                                                 // ten-minute wait for chunks that never show)
                mc.options.getEntityShadows().setValue(true);
                mc.options.getFov().setValue(70);
                mc.options.getBobView().setValue(false);
                mc.options.hudHidden = true;                      // F1: no hotbar, no health, no debug text
                HudManager.promo(true);                           // …but the CLUB HUD stays (that's the product)
                cfg.hud.info = false;                             // the FPS chip is not a feature, it's furniture
            });
            step(20, () -> mc.setScreen(null));

            // ---- the frames ----
            // Each is one scene: a place, an hour, a look — and one thing Club is doing there. The camera
            // stands a little above the surface and tips slightly down: a horizon at eye level is a postcard,
            // a horizon a few degrees below you is a vantage.
            List<RegistryKey<Biome>> peaks = List.of(
                    BiomeKeys.JAGGED_PEAKS, BiomeKeys.SNOWY_SLOPES, BiomeKeys.MEADOW, BiomeKeys.WINDSWEPT_HILLS);
            List<RegistryKey<Biome>> pretty = List.of(
                    BiomeKeys.CHERRY_GROVE, BiomeKeys.MEADOW, BiomeKeys.FLOWER_FOREST, BiomeKeys.BIRCH_FOREST);
            List<RegistryKey<Biome>> deep = List.of(
                    BiomeKeys.OLD_GROWTH_PINE_TAIGA, BiomeKeys.OLD_GROWTH_SPRUCE_TAIGA, BiomeKeys.TAIGA, BiomeKeys.FOREST);

            scene(new Scene("hero-peaks", peaks, 12250L, 112f, 8f, 18,
                    () -> mc.setScreen(new ClubMenuScreen())));
            scene(new Scene("world-peaks", peaks, 12250L, 112f, 8f, 18,
                    () -> mc.setScreen(null)));                            // …and the same vantage, with the HUD
            // The same vantage again with NOTHING of ours in it. The hero frame stands the menu on this one,
            // and a HUD chip left in the plate would sit under the headline looking like a leftover.
            scene(new Scene("plate-peaks", peaks, 12250L, 112f, 8f, 18, () -> {
                mc.setScreen(null);
                hud(false);
            }));
            // …and give it straight back. The first cut of this scene turned the HUD off and never turned it
            // on again, so every frame AFTER the plate — the popover, the HUD shot, the editor — was silently
            // shot with no HUD in it. A scene that changes global state owns putting it back.
            step(2, () -> hud(true));
            scene(new Scene("zoom-popover", peaks, 12250L, 112f, 8f, 18, () -> {
                ClubMenuScreen menu = new ClubMenuScreen();
                mc.setScreen(menu);
                tap(menu, org.lwjgl.glfw.GLFW.GLFW_KEY_SLASH, 0);
                for (char c : "Zoom".toCharArray()) {
                    //? if <1.21.9 {
                    menu.charTyped(c, 0);
                    //?} else {
                    /*menu.charTyped(new net.minecraft.client.input.CharInput(c, 0));*/
                    //?}
                }
                double[] at = menu.controlPoint("name/Zoom");
                if (at == null) throw new IllegalStateException("Missing Zoom card");
                //? if <1.21.9 {
                menu.mouseClicked(at[0], at[1], 0);
                menu.mouseReleased(at[0], at[1], 0);
                //?} else {
                /*var click = new net.minecraft.client.gui.Click(at[0], at[1], new net.minecraft.client.input.MouseInput(0, 0));
                menu.mouseClicked(click, false);
                menu.mouseReleased(click);*/
                //?}
                if (!"Zoom".equals(menu.selectedModuleName())) throw new IllegalStateException("Zoom did not open");
            }));
            scene(new Scene("hud-cherry", pretty, 1400L, 250f, 12f, 6,
                    () -> mc.setScreen(null)));                            // the HUD, at first light, in pink
            scene(new Scene("hud-taiga", deep, 12500L, 100f, 10f, 5,
                    () -> mc.setScreen(null)));
            scene(new Scene("editor-taiga", deep, 12500L, 100f, 10f, 5,
                    () -> mc.setScreen(new HudEditorScreen())));           // drag it where you want it
        }

        /** One staged frame: find the biome, stand there, set the hour, wait for the world to actually be
         *  there, aim, show the UI, shoot. */
        private void scene(Scene s) {
            step(1, () -> {
                mc.setScreen(null);
                camera = null;
                lastChunks = stableFor = 0;
            });
            step(2, () -> onServer(server -> {
                ServerWorld w = server.getOverworld();
                ServerPlayerEntity sp = serverPlayer(server);
                if (sp == null) throw new IllegalStateException("No local player");
                w.setTimeOfDay(s.time());
                // World.getSpawnPos() was replaced by getSpawnPoint(), a record carrying dimension+angles.
                // Measured: getSpawnPos survives through 1.21.8 and is gone in 1.21.9 — NOT a 1.21.11 change.
                //? if <1.21.9 {
                BlockPos from = w.getSpawnPos();
                //?} else {
                /*BlockPos from = w.getSpawnPoint().getPos();*/
                //?}
                BlockPos at = null;
                for (RegistryKey<Biome> want : s.biomes()) {                  // first choice, then what we'll accept
                    var found = w.locateBiome(e -> e.matchesKey(want), from, 3000, 32, 64);
                    if (found != null) {
                        at = found.getFirst();
                        log.add("FOUND " + s.name() + " → " + want.getValue().getPath()
                                + " @ " + at.getX() + "," + at.getZ());
                        break;
                    }
                }
                if (at == null) { at = from; log.add("MISS  " + s.name() + " — nothing within 3000 blocks, using spawn"); }
                // An unloaded heightmap can return the world floor.
                w.getChunk(at.getX() >> 4, at.getZ() >> 4);
                int y = w.getTopY(Heightmap.Type.MOTION_BLOCKING, at.getX(), at.getZ());
                camera = new BlockPos(at.getX(), y + s.eyeUp(), at.getZ());
                //? if <1.21.5 {
                sp.teleport(w, at.getX() + 0.5, y + s.eyeUp(), at.getZ() + 0.5, s.yaw(), s.pitch());
                //?} else {
                /*sp.teleport(w, at.getX() + 0.5, y + s.eyeUp(), at.getZ() + 0.5, java.util.Set.of(),
                        s.yaw(), s.pitch(), true);*/
                //?}
                purge(w);   // the teleport loaded new chunks — and new chunks come with new mobs
            }));
            // A screenshot taken before the terrain is built is a photograph of fog — which is precisely what
            // the first run produced. Wait for the SERVER to have done the teleport, then for the world to
            // actually be there under the camera, then a beat more for the light to settle (Iris compiles its
            // shaders on the first frames here too).
            // Generous, because the thing being waited on is honest work: a teleport a thousand blocks away
            // makes the server generate terrain it has never seen, and that took longer than the first cut's
            // 20-second gate — so three frames were shot at the PREVIOUS location and nobody noticed until the
            // report was read line by line. A gate that gives up early is worse than no gate.
            until(1200, this::serverIdle);
            step(40, () -> {});
            until(2400, this::worldReady);
            step(20, () -> {
                if (mc.player == null) return;
                mc.player.setYaw(s.yaw()); mc.player.setPitch(s.pitch());
                // Yarn renamed these in 1.21.5 — same fields, new names, no behaviour change.
                //? if <1.21.5 {
                mc.player.prevYaw = s.yaw(); mc.player.prevPitch = s.pitch();   // no interpolated swing into frame
                //?} else {
                /*mc.player.lastYaw = s.yaw(); mc.player.lastPitch = s.pitch();*/
                //?}
            });
            step(20, s.ui());
            step(10, () -> {});
            step(2, () -> shot(s.name()));
        }

        private int lastChunks, stableFor;

        /**
         * True once there is a WORLD in front of the camera — not merely a client that has finished loading
         * whatever it happened to have.
         *
         * <p>Chunk-count alone is a liar: right after a teleport 1000 blocks away it sits perfectly stable at
         * the number of chunks the client had BEFORE the teleport, so a "has it stopped changing?" gate passes
         * instantly and the shutter fires on an empty sky. So this asks the question the photograph asks: is
         * the chunk I am standing in real, is there ground under me, and has the client stopped streaming.</p>
         */
        private boolean worldReady() {
            if (mc.world == null || mc.player == null) return false;
            BlockPos p = mc.player.getBlockPos();
            if (!p.equals(camera) || !mc.world.getBlockState(p).isAir() || !mc.world.getBlockState(p.up()).isAir())
                return false;
            if (!mc.world.getChunkManager().isChunkLoaded(p.getX() >> 4, p.getZ() >> 4)) return false;
            boolean ground = false;
            for (int dy = 1; dy <= 48 && !ground; dy++)
                if (!mc.world.getBlockState(p.down(dy)).isAir()) ground = true;
            if (!ground) return false;
            int n = mc.world.getChunkManager().getLoadedChunkCount();
            if (n == lastChunks && n > 0) stableFor++; else { stableFor = 0; lastChunks = n; }
            return stableFor >= 30;
        }

        /** Every Club HUD element, on or off — the plate frame needs a world with nothing of ours in it. */
        private static void hud(boolean on) {
            ClubConfig.Hud h = ClubConfig.get().hud;
            h.armor = h.potions = h.target = h.info = h.sprint = on;
        }

        /** Everything that isn't the player leaves the frame. Mobs are the fastest way to make a promo shot
         *  look like a bug report. */
        private static void purge(ServerWorld w) {
            // Discarding while iterating a live section can leave the server stuck in hasNext().
            var staged = new ArrayList<net.minecraft.entity.Entity>();
            for (var entity : w.iterateEntities())
                if (entity != null && !(entity instanceof ServerPlayerEntity)) staged.add(entity);
            staged.forEach(net.minecraft.entity.Entity::discard);
        }

        /** A used piece of armour. Full durability everywhere reads as a debug room; a worn set reads as a
         *  session — and it gives the Armor chip's numbers something to actually say. */
        private static ItemStack worn(net.minecraft.item.Item item, float used) {
            ItemStack st = new ItemStack(item);
            st.setDamage(Math.round(st.getMaxDamage() * used));
            return st;
        }

        private void finish() {
            finished = true;
            HudManager.promo(false);
            log.add(problem == null ? "PROMO DONE — " + shotNo + " frames" : "PROMO FAILED — " + problem);
            try {
                java.nio.file.Files.writeString(mc.runDirectory.toPath().resolve("club-promo-report.txt"),
                        String.join("\n", log));
            } catch (java.io.IOException ignored) {}
            mc.scheduleStop();
        }
    }

    /** A real tap: press AND release (the menu tracks held keys to tell a repeat from a fresh press). */
    private static void tap(Screen s, int k, int mods) {
        if (s == null) return;
        // 1.21.9 folded (key, scancode, modifiers) into a KeyInput record. Measured: the int triple is live
        // through 1.21.8 and gone in 1.21.9 — the same release that introduced CharInput and Click.
        //? if <1.21.9 {
        s.keyPressed(k, 0, mods);
        s.keyReleased(k, 0, mods);
        //?} else {
        /*net.minecraft.client.input.KeyInput in = new net.minecraft.client.input.KeyInput(k, 0, mods);
        s.keyPressed(in);
        s.keyReleased(in);*/
        //?}
    }
}
