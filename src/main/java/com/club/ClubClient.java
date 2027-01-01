package com.club;

import com.club.config.ClubConfig;
import com.club.ui.menu.ClubMenuScreen;
import com.club.ui.Ui;
import com.club.hud.PixelIcons;
import com.club.hud.HudManager;
import com.club.recovery.ClubRecovery;
import com.club.recovery.RecoveryScreen;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.resource.ResourceManagerHelper;
import net.fabricmc.fabric.api.resource.SimpleSynchronousResourceReloadListener;
import net.minecraft.client.gui.screen.TitleScreen;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;
import net.minecraft.resource.ResourceManager;
import net.minecraft.resource.ResourceType;
import net.minecraft.util.Identifier;
import org.lwjgl.glfw.GLFW;

public class ClubClient implements ClientModInitializer {
    public static KeyBinding openMenuKey;
    public static KeyBinding zoomKey;

    /** Raw-poll edge for the menu key (see the tick below) — a press, not a hold, opens the menu. */
    private static boolean menuKeyWas;
    private boolean recoveryShown;
    private boolean recoveryNotified;

    //? if >=1.21.9 {
    /*/^*
     * Club's keybind category, created ONCE.
     *
     * <p>1.21.9 turned a KeyBinding's category from a translation-key STRING into a
     * {@code KeyBinding.Category} object, and {@code Category.create} appends to a static registry and
     * <b>throws {@code IllegalArgumentException("Category '%s' is already registered.")} on a duplicate id</b>
     * (read out of the 1.21.11 bytecode, not assumed). Club registers two keybinds. Creating the category
     * at each construction site would compile perfectly and crash the client on startup, every launch, for
     * everyone — so there is one instance, and {@link #clubKey} is the only thing that reads it.
     *^/
    private static final net.minecraft.client.option.KeyBinding.Category CLUB_CATEGORY =
            net.minecraft.client.option.KeyBinding.Category.create(Identifier.of("club", "club"));*/
    //?}

    /**
     * One of Club's KEYSYM keybinds, in Club's category.
     *
     * <p>The category argument is the whole reason this method exists: a {@code String} translation key
     * through 1.21.8, a {@code KeyBinding.Category} from 1.21.9 on (measured across all eleven mappings
     * 1.21.1..1.21.11 — the same release that renamed {@code getTranslationKey} to {@code getId} and moved
     * {@code isKeyPressed} onto {@code Window}). Folding it here keeps one guard instead of three.
     *
     * <p><b>The label is a different string on either side, and both are shipped.</b> Through 1.21.8 the
     * String IS the translation key, so the menu reads {@code key.category.club}. From 1.21.9 the label is
     * derived — {@code Category.getLabel()} is {@code Text.translatable(id.toTranslationKey("key.category"))},
     * i.e. {@code key.category.<namespace>.<path>} — so {@code club:club} reads {@code key.category.club.club}
     * instead. That is not a guess: 1.21.11's own en_us.json carries {@code key.category.minecraft.movement}
     * next to the legacy {@code key.categories.movement}, which is the rule stated in vanilla's own data. Both
     * keys are therefore present in our lang files; each version reads the one it asks for, and neither can
     * fall back to showing a raw translation key in the Controls screen.
     */
    private static KeyBinding clubKey(String translationKey, int glfwCode) {
        return new KeyBinding(
                translationKey,
                InputUtil.Type.KEYSYM,
                glfwCode,
                //? if <1.21.9 {
                "key.category.club"
                //?} else {
                /*CLUB_CATEGORY*/
                //?}
        );
    }

    @Override
    public void onInitializeClient() {
        ClubRecovery recovery = ClubRecovery.session();
        openMenuKey = KeyBindingHelper.registerKeyBinding(clubKey("key.club.open_menu", GLFW.GLFW_KEY_RIGHT_SHIFT));
        // Keep both keys registered so Minecraft retains their options.txt entries in recovery.
        zoomKey = KeyBindingHelper.registerKeyBinding(clubKey("key.club.zoom", GLFW.GLFW_KEY_C));
        ClientLifecycleEvents.CLIENT_STOPPING.register(client -> {
            try {
                if (!recovery.safe()) {
                    com.club.modules.zoom.ZoomModule.reset(true);
                    ClubConfig.close();
                }
            } finally {
                recovery.close();
            }
        });

        if (recovery.safe()) {
            ClientTickEvents.END_CLIENT_TICK.register(client -> {
                if (client.getOverlay() != null) return;
                boolean title = client.currentScreen instanceof TitleScreen;
                boolean inGame = client.player != null && client.currentScreen == null;
                boolean pressed = menuKeyPressed();
                if (!recoveryShown && !recoveryNotified && inGame && !pressed) {
                    recoveryNotified = true;
                    var message = net.minecraft.text.Text.literal("Club Safe Mode: features paused. ");
                    if (!openMenuKey.isUnbound()) message.append(openMenuKey.getBoundKeyLocalizedText()).append(" for recovery.");
                    else message.append("Return to the title screen for recovery.");
                    client.player.sendMessage(message, false);
                }
                if ((!recoveryShown && title) || (pressed && (title || inGame))) {
                    recoveryShown = true;
                    client.setScreen(new RecoveryScreen(client.currentScreen, recovery));
                }
            });
            if ("recovery-check".equals(System.getenv("CLUB_HARNESS"))
                    && net.fabricmc.loader.api.FabricLoader.getInstance().isDevelopmentEnvironment()) {
                com.club.harness.ClubHarness.checkRecovery(recovery);
            }
            return;
        }

        // Register the new UI render stack's core shaders (SDF/MSDF) at client init — this is the
        // ONLY correct point: CoreShaderRegistrationCallback listeners must be present before the
        // game loads core shaders during the startup resource reload. Registering later (e.g. lazily
        // when a screen opens) misses that load, leaving SDF/TEXT null and forcing the LEGACY fallback.
        Ui.init();

        // load settings
        ClubConfig.load();
        var perfSettings = ClubConfig.get().perf;
        ClubMod.LOGGER.info("[Club] Culling · particles={} · block entities={}",
                perfSettings.cullParticles, perfSettings.cullBlockEntities);
        // seed the fullbright mirror — its mixin gates on a static flag, never a lazy config lookup
        com.club.modules.fullbright.FullbrightModule.set(ClubConfig.get().fullbright);

        ClientTickEvents.START_CLIENT_TICK.register(com.club.modules.fullbright.FullbrightModule::refresh);

        // HUD elements
        HudManager.init();
        net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback.EVENT.register(
                (ctx, ticks) -> ClubMenuScreen.paintDeparture(ctx));
        // Hit Distance readout: capture the distance of each landed attack (the element reads it for 1.5 s)
        com.club.hud.HitDistanceTracker.init();
        net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents.DISCONNECT.register(
                (handler, client) -> com.club.modules.zoom.ZoomModule.reset(true));

        // duotone HUD icons bake lazily from live textures — drop the cache when packs change
        ResourceManagerHelper.get(ResourceType.CLIENT_RESOURCES).registerReloadListener(
                new SimpleSynchronousResourceReloadListener() {
                    @Override public Identifier getFabricId() { return Identifier.of("club", "pixel_icons"); }
                    @Override public void reload(ResourceManager manager) {
                        PixelIcons.reload();
                        com.club.ui.hud.HudText.invalidate();
                        com.club.modules.particles.ParticleCatalog.invalidate();
                    }
                });


        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            if (client.getOverlay() == null && (client.currentScreen instanceof TitleScreen || client.player != null)) {
                recovery.ready();
            }
            com.club.modules.binds.HoldKeys.reconcileMenuKey();
            if (menuKeyPressed() && client.player != null && client.currentScreen == null) {
                client.setScreen(new ClubMenuScreen());
            }

            com.club.modules.togglesprint.ToggleSprintModule.tick(client);
            com.club.modules.binds.ModuleBinds.tick(client);
        });
        com.club.modules.binds.ModuleBinds.init();

        // [SEAM:init] Module registration. One line per workstream, logic lives in the module's own package.
        com.club.modules.alerts.DurabilityAlert.init();
        com.club.modules.hitoutline.HitOutline.init();
        com.club.combat.HitboxModule.init();
        // (Perf has no init any more: the two culls are baked in and gate straight off the config, and the
        //  Sodium notice that PerfMenu.init() registered belonged to cards that no longer exist.)

        // Shulker tooltip render half: map the ShulkerTooltipData that MixinItemStackShulkerTooltip produces to
        // our own grid component. This is Fabric's callback, NOT a mixin on TooltipComponent.of — that method is
        // on an INTERFACE, which a class mixin cannot target, and vanilla's of() throws on any unknown data
        // anyway. The event is the sanctioned seam for exactly this, and it exists in fabric-rendering-v1 on all
        // three versions (measured).
        net.fabricmc.fabric.api.client.rendering.v1.TooltipComponentCallback.EVENT.register(data ->
                data instanceof com.club.tooltip.ShulkerTooltipData shulker
                        ? new com.club.tooltip.ShulkerTooltipComponent(shulker.items())
                        : null);

        // Saturation module — the food-values half. AppleSkin appends the hunger/saturation a food restores to
        // its tooltip; Club does it as one muted English line (flat, no icon sheet to copy). ItemTooltipCallback
        // was measured to carry ONE identical signature across all four versions (fabric-item-api-v1), so no
        // split. Gated on the module: off means the tooltip is vanilla. The values come from FoodHelper, which
        // reads the FOOD component present on every version.
        net.fabricmc.fabric.api.client.item.v1.ItemTooltipCallback.EVENT.register((stack, ctx, type, lines) -> {
            if (!ClubConfig.get().saturation || !com.club.modules.saturation.FoodHelper.isFood(stack)) return;
            int hunger = com.club.modules.saturation.FoodHelper.nutrition(stack);
            float sat = com.club.modules.saturation.FoodHelper.saturationIncrement(stack);
            lines.add(net.minecraft.text.Text.literal(
                    "Hunger +" + hunger + "   Saturation +" + String.format(java.util.Locale.ROOT, "%.1f", sat))
                    .formatted(net.minecraft.util.Formatting.GRAY));
        });

        // ---- dev instruments: harness / promo director / benchmark ------------------------------------
        // Each block TESTS THE ENV VAR FIRST and only then names a com.club.harness class. That order is
        // load-bearing, not style. The release jar does not ship those classes (see the `jar` task in
        // build.gradle: they hold changeGameMode/teleport/setBlockState, and a mod that says "not a cheat
        // client, read the source" should not make a decompiler find those calls in its artifact). The JVM
        // resolves a class the first time it executes an instruction referencing it — so with no
        // CLUB_HARNESS/CLUB_PROMO/CLUB_BENCH set, which is every real player, these branches never run and
        // the classes are never looked up. The previous shape, `if (ClubHarness.enabled())`, resolved the
        // class on EVERY startup: with the classes stripped it would have killed a released client outright.
        //
        // The env names below duplicate the harness classes' own enabled() checks on purpose — reading them
        // from there would mean loading the very class we are avoiding. Keep them in sync by hand.
        //
        // Only LinkageError is swallowed (the "this build has no instrument" case). A harness that throws a
        // real exception in dev must still blow up loudly — that is what it is for.

        // Self-driving verification harness: drives the client, asserts, screenshots, quits.
        if (System.getenv("CLUB_HARNESS") != null) {
            try {
                com.club.harness.ClubHarness.start();
                ClubMod.LOGGER.info("[Club] verification harness ARMED");
            } catch (LinkageError e) { noSuchInstrument("CLUB_HARNESS"); }
        }

        // Promo director (CLUB_PROMO): stages the scenes the Modrinth gallery is shot from.
        if (System.getenv("CLUB_PROMO") != null) {
            try {
                com.club.harness.ClubPromo.start();
                ClubMod.LOGGER.info("[Club] promo director ARMED");
            } catch (LinkageError e) { noSuchInstrument("CLUB_PROMO"); }
        }

        // Benchmark (CLUB_BENCH): a fixed-seed arena, pinned settings, interleaved A/B — and an INVALID
        // verdict rather than a number, whenever the run would be measuring something other than us.
        if (System.getenv("CLUB_BENCH") != null) {
            try {
                com.club.harness.ClubBench.start();
                ClubMod.LOGGER.info("[Club] benchmark ARMED");
            } catch (LinkageError e) { noSuchInstrument("CLUB_BENCH"); }
        }

        ClubMod.LOGGER.info("[Club] client initialized");
    }

    /** Poll through conflicts and keep a quick tap that went up between two client ticks. */
    private static boolean menuKeyPressed() {
        boolean queued = false;
        while (openMenuKey.wasPressed()) queued = true;
        boolean held = com.club.util.Keys.held(openMenuKey);
        boolean pressed = (held || queued) && !menuKeyWas;
        menuKeyWas = held;
        return pressed;
    }

    /** The screen consumed this press. The raw poll must wait for a new press before reopening it. */
    public static void consumeMenuKeyPress() {
        menuKeyWas = true;
    }

    /** Someone set a dev-instrument env var on a RELEASE jar, where those classes do not exist. Say so
     *  plainly and keep booting — poking at an env var must not cost the player their client. */
    private static void noSuchInstrument(String envVar) {
        ClubMod.LOGGER.warn("[Club] {} is set, but this build ships no dev instruments (release jar) — ignoring", envVar);
    }
}
