package com.club.config;

import com.club.ClubMod;
import com.club.modules.binds.ModuleBinds;
import com.club.recovery.ClubRecovery;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import net.fabricmc.loader.api.FabricLoader;

import java.io.IOException;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;

/**
 * Persistent settings stored in {@code .minecraft/config/club_settings.json}.
 * Grouped by module, matching the spec. Loaded once on startup, saved
 * immediately on every change made from the GUI.
 */
public class ClubConfig {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    public static final int CURRENT_VERSION = 17;
    private static ClubConfig INSTANCE;
    private static transient Path path;

    public int version = CURRENT_VERSION;
    public boolean hitOutline;
    public boolean wearAlert;
    public boolean lowShield = true;
    public boolean smallTotem = true;

    // --- module sections ---
    public Hands hands = new Hands();
    public Animations animations = new Animations();
    public Zoom zoom = new Zoom();
    public ToggleSprint toggleSprint = new ToggleSprint();
    public ScreenStretch screenStretch = new ScreenStretch();
    public boolean noHurtCam = true;
    public boolean noFireOverlay = true;
    public boolean noBobbing = true;
    public boolean shulkerTooltip = true; // hover a shulker box to see its contents as an item grid; on by default (QoL)
    // Low Shield is NOT here on purpose (owner: "как и щит… вшита внутрь и всегда включена"). Like the perf
    // culls, it is baked into the renderer with no toggle and no setting — see com.club.mixin.MixinHeldItemRenderer.
    public boolean fullbright = false; // full lightmap — off by default, mirrored in FullbrightModule
    // Saturation (AppleSkin-style): surfaces the hidden saturation/food-restore state on the vanilla food &
    // health bars, plus food values in item tooltips. OFF by default — it reveals state the game hides, so it
    // is opt-in like fullbright, never turned on behind the player's back. Read directly by MixinInGameHud.
    public boolean saturation = false;
    // Per-module toggle keybinds (Stage 43): module name → InputUtil translation key ("key.keyboard.r").
    // Bound from each module's popover; fired by ModuleBinds on key edges while no screen is open.
    public java.util.Map<String, String> moduleBinds = new java.util.HashMap<>();
    // [SEAM:config] Module config sections. Each parallel workstream adds exactly ONE line here, under this
    // anchor, and keeps its own fields in its own class — three branches editing three different lines of the
    // same file is a clean merge; three branches reformatting the same block is not.
    public Perf perf = new Perf();
    public Particles particles = new Particles();
    public Hitboxes hitboxes = new Hitboxes();

    /** Performance. Only techniques that cannot change what the player sees may default to ON. */
    public static final class Perf {
        /** Skip tessellating particles the camera cannot see. Behind the camera is invisible BY
         *  CONSTRUCTION — no distance limit, no per-frame cap, nothing that trades pixels for frames.
         *  BAKED IN (owner): there is no menu card for this any more. The cull is on by default and this
         *  field is the CONFIG-ONLY kill switch — the one edit that rules the mod out of a suspected
         *  rendering bug. Set it false by hand here if you ever need to; nothing in the UI writes it. */
        public boolean cullParticles = true;
        /** Skip block entities that are off-screen inside a VISIBLE section — vanilla frustum-culls the
         *  16x16x16 section but never the chest inside it. Renderers that asked for anything unusual (a
         *  beacon's 256 blocks, a piston drawing outside its own block) are never touched.
         *  BAKED IN (owner): no menu card. On by default; this field is the config-only kill switch — see
         *  {@link #cullParticles}. Left at whatever an old file carries, so a deliberate off is respected. */
        public boolean cullBlockEntities = true;
        /** Cap the frame rate while the window is in the BACKGROUND. This gives ZERO in-game FPS: it is a
         *  battery / fan-noise / second-monitor feature, and calling it an FPS boost would be a lie. */
        public boolean throttleWhenUnfocused = true;
        /** Frames per second while alt-tabbed. Clamped to at least 15: below that the first frame after you
         *  come back costs 1/cap, and the window feels broken. Never RAISES a lower limit you chose. */
        public int backgroundFps = 15;

        // There is deliberately NO entity cull here. It was built, measured at -22% frame time, and CUT:
        // vanilla's visible-section list holds only sections that CONTAIN BLOCKS, so a phantom in open air
        // belongs to no visible section and would be deleted while the player is looking straight at it.
        // Sodium does not have that problem because it owns the occlusion graph. See docs/PERF.md.
    }

    /** Particles category: which particle types the player has HIDDEN. Everything is on by default, so this
     *  starts EMPTY — and an empty set is the hot-path fast case in {@link com.club.modules.particles.ParticleVisibility}.
     *  Stored as full ids ("minecraft:crit") so it survives regardless of registry iteration order. Unlike the
     *  perf culls this DOES change what you see — on purpose; it is a visibility preference, not an optimisation. */
    public static final class Particles {
        public java.util.Set<String> hidden = new java.util.HashSet<>();
    }

    /** Hitboxes: recolour the debug (F3+B) entity hitbox outline and strip the vanilla "junk" lines
     *  (the blue view-direction vector and the red eye-level box). OFF by default — it changes nothing
     *  until F3+B is on and the player opts in. {@code colorA}/{@code colorB} are INDICES into
     *  {@link com.club.combat.HitboxColors} (accent when the crosshair is on a player, white otherwise);
     *  storing an index — not a packed int — keeps the dropdown and the palette the single source of truth. */
    public static final class Hitboxes {
        public boolean enabled = false;
        public boolean cleanLines = true;   // true = strip the junk (view vector + eye box); the clean look
        public int colorA = com.club.combat.HitboxColors.ACCENT;   // "On player"
        public int colorB = com.club.combat.HitboxColors.WHITE;    // "Default"
        public float lineWidth = 1.0f;      // outline thickness multiplier, 1.0..4.0 (1.0 == vanilla look)
    }

    public Hud hud = new Hud();

    // (menuX/menuY removed 2026-07-02: the menu is fixed centred — stale keys in old files are ignored by Gson)

    /** Position/scale for one visual hand side. */
    public static class HandSide {
        public float scale = 1.0f;
        public float offsetX = 0.0f;
        public float offsetY = 0.0f;
        public float offsetZ = 0.0f;
    }

    public static class Hands {
        public boolean enabled = true; // master toggle; when false hands render vanilla
        public HandSide rightHand = new HandSide();
        public HandSide leftHand = new HandSide();
        // MIGRATION SHIM (pre-v3, read ONLY by migrate()): the old single-hand settings. Boxed so
        // migrate() can detect "present in an old file" (non-null) vs "absent" (null), carry them into
        // rightHand, then null them out. Live code must NEVER read these — the per-side HandSide fields
        // above are the real schema. Kept (not deleted) so a truly old file still upgrades cleanly.
        public Float scale, offsetX, offsetY, offsetZ;
    }

    public static class Animations {
        public boolean enabled = true; // master toggle; when false the vanilla swing is kept
        public String type = "CLASSIC"; // AnimationType name
        public float speed = 1.0f;       // 0.5 - 2.0
        public float amplitude = 1.0f;   // 0.5 - 1.5
    }

    public static class Zoom {
        public boolean enabled = true;   // master toggle; the hold-key only works when on
        public float factor = 4.0f;      // world-FOV divisor while zoomed (2..8, scroll-adjustable)
        public float smoothness = 0.5f;  // 0 = instant, 1 = very smooth (maps to the ease duration)
    }

    public static class ToggleSprint {
        public boolean enabled = true;  // hold the sprint key down for the player (vanilla-toggle-safe)
    }

    public static class ScreenStretch {
        public boolean enabled = true;  // master toggle; AUTO makes it a no-op until a ratio is picked
        // AUTO = follow the real window aspect, i.e. DON'T touch the projection. The old default of
        // "R16_9" warped the world and painted black bars for everyone whose monitor isn't 16:9 —
        // 16:10 laptops, ultrawides, 5:4 — the moment they installed the mod (Stage 59 audit).
        public String preset = "AUTO"; // StretchPreset name
    }

    public static class Hud {
        // Width at placement time. Positive for right, negative for centre, absent for left.
        public java.util.Map<String, Integer> origins = new java.util.HashMap<>();
        public int style = 0; // 0 Clover, 1 Air, 2 Contrast
        public boolean armor = true;
        public boolean potions = true;
        public boolean target = true;
        public boolean armorPercent = true; // true=%, false=durability count
        // draggable positions (top-left anchored), set via the HUD editor
        public int armorX = -1;
        public int armorY = -1;
        public int potionX = -1;
        public int potionY = -1;
        public int targetX = -1; // -1 = auto (right of crosshair) until dragged
        public int targetY = -1;
        public int targetDistance = 6; // blocks; how far the target HUD detects entities
        // per-HUD scale (0.5 - 2.0), each element independent
        public float armorScale = 1.0f;
        public float potionScale = 1.0f;
        public float targetScale = 1.0f;
        // MIGRATION SHIM (pre-v3, read ONLY by migrate()): the old global HUD scale, boxed so migrate()
        // can carry it into the three per-element scales above, then null it. Live code must never read it.
        public Float scale;
        public int armorLayout = 1;   // 0 = column, 1 = row

        public boolean potionHorizontal = false; // potions as a row instead of a column
        public boolean hideVanillaEffects = true; // hide the vanilla status-effect HUD overlay
        // V2 HUD: coordinates/FPS readout (new in v5)
        public boolean info = true;
        public int infoX = 8;
        public int infoY = 8;
        public float infoScale = 1.0f;
        // V2 HUD: Toggle Sprint indicator chip (Stage 41); -1/-1 = auto bottom-left
        public boolean sprint = true;
        public int sprintX = -1;
        public int sprintY = -1;
        public float sprintScale = 1.0f;
        // Distance at the last local attack attempt. Automatic position follows Target Info.
        public boolean hitDistance = false;
        public int hitDistanceX = -1;
        public int hitDistanceY = -1;
        public float hitDistanceScale = 1.0f;

        /**
         * Which coordinate space the saved x/y above are in (Stage 63).
         *
         * <p>{@code null} — the field predates the Club canvas, so a config carrying it was written when HUD
         * coordinates were absolute pixels of Minecraft's GUI-scaled space, and they have to be converted
         * once (see {@code com.club.hud.HudSpace}). {@code 1} — Club canvas units.</p>
         *
         * <p>Deliberately a boxed Integer: Gson leaves an ABSENT field at its Java default, so an {@code int}
         * defaulting to 1 would make every old config claim it had already been migrated, and an int
         * defaulting to 0 would make every FRESH install migrate its own defaults (which are authored in Club
         * units) and shove the HUD across the screen on any GUI Scale but 2. Null is the only value that
         * means "this file is older than the question".</p>
         */
        public Integer space;
    }

    public static ClubConfig get() {
        if (INSTANCE == null) load();
        return INSTANCE;
    }

    public static void load() {
        if (INSTANCE != null) return;
        path = FabricLoader.getInstance().getConfigDir().resolve("club_settings.json");
        if (!ClubRecovery.session().canWriteSettings()) {
            readOnlyReason = ClubRecovery.session().safe() ? "Safe Mode keeps this profile read-only."
                    : "Club cannot lock this profile's settings.";
        }

        final String original;
        try {
            original = SettingsFiles.read(path);
        } catch (NoSuchFileException e) {
            INSTANCE = new ClubConfig();
            save();
            return;
        } catch (IOException e) {
            INSTANCE = new ClubConfig();
            blockWrites("Club could not read the settings file.", e);
            return;
        }

        try {
            Transfer decoded = decode(original, false);
            INSTANCE = decoded.settings();
            if (decoded.sourceVersion() > CURRENT_VERSION) {
                readOnlyReason = "These settings were saved by a newer version of Club.";
                ClubMod.LOGGER.warn("[Club] Keeping config schema {} read-only", decoded.sourceVersion());
            } else if (decoded.sourceVersion() < CURRENT_VERSION) {
                backupAndSave(original, "before-migration");
            }
        } catch (JsonParseException e) {
            INSTANCE = new ClubConfig();
            ClubMod.LOGGER.warn("[Club] Could not parse the settings file. Loading defaults.", e);
            backupAndSave(original, "unreadable");
            if (readOnlyReason == null) recoveryNotice = "Defaults loaded. Original saved in config/club-backups.";
        }
    }

    private static volatile String readOnlyReason;
    private static volatile String saveFailure;
    private static volatile boolean importing;
    private static String recoveryNotice;
    private static final java.util.concurrent.atomic.AtomicLong revision = new java.util.concurrent.atomic.AtomicLong();

    public static String saveWarning() {
        String blocked = readOnlyReason();
        return blocked != null ? blocked : saveFailure != null ? saveFailure : recoveryNotice;
    }

    private static void blockWrites(String message, IOException e) {
        readOnlyReason = message;
        ClubMod.LOGGER.warn("[Club] {} Saving is disabled for this session.", message, e);
    }

    private static void backupAndSave(String original, String reason) {
        if (readOnlyReason != null) return;
        try {
            Path backup = SettingsFiles.backup(path, original, reason);
            ClubMod.LOGGER.info("[Club] Preserved the previous settings in {}", backup.getFileName());
            save();
        } catch (IOException e) {
            blockWrites("Club could not back up the settings file.", e);
        }
    }

    public static String readOnlyReason() {
        get();
        return importing ? "Saving profile…" : readOnlyReason;
    }

    public static String exportSettings() {
        ClubConfig cfg = get();
        if (cfg.version > CURRENT_VERSION) {
            throw new IllegalStateException("Open the settings folder to copy the newer file.");
        }
        JsonObject export = GSON.toJsonTree(cfg).getAsJsonObject();
        export.getAsJsonObject("hud").remove("targetDistance");
        export.getAsJsonObject("hud").remove("hideVanillaEffects");
        export.getAsJsonObject("zoom").remove("enabled");
        return GSON.toJson(export);
    }

    public record Transfer(ClubConfig settings, int sourceVersion, String note, boolean complete) {
        public Transfer(ClubConfig settings, int sourceVersion) { this(settings, sourceVersion, "", false); }
    }

    static java.util.List<ProfileChange> transferChanges(ClubConfig current, Transfer incoming) {
        return ProfileChange.between(GSON.toJsonTree(current).getAsJsonObject(),
                GSON.toJsonTree(incoming.settings()).getAsJsonObject());
    }

    /** Validate and migrate without changing either the running client or the file. */
    public static Transfer prepareTransfer(String json) {
        return prepareTransfer(json, INSTANCE == null ? new ClubConfig() : INSTANCE, false);
    }

    static Transfer prepareTransfer(String json, ClubConfig current, boolean replace) {
        return prepareTransfer(json, current, replace, 1f);
    }

    static Transfer prepareTransfer(String json, ClubConfig current, boolean replace, float legacyScale) {
        return prepareTransfer(json, current, replace, legacyScale, false);
    }

    static Transfer prepareTransfer(String json, ClubConfig current, boolean replace, float legacyScale, boolean review) {
        Transfer migrated = decode(json, true);
        return ProfileMerge.apply(GSON, current, migrated, JsonParser.parseString(json).getAsJsonObject(), replace, legacyScale, review);
    }

    enum Section {
        HUD("HUD"), MODULES("Modules"), KEYS("Keys"), PARTICLES("Particles");
        final String label;
        Section(String label) { this.label = label; }

        static Section of(String key) {
            return switch (key) {
                case "hud" -> HUD;
                case "moduleBinds" -> KEYS;
                case "particles" -> PARTICLES;
                default -> MODULES;
            };
        }
    }

    static Transfer selectSections(Transfer source, ClubConfig current, java.util.Set<Section> excluded) {
        if (excluded.isEmpty()) return source;
        var local = GSON.toJsonTree(current).getAsJsonObject();
        var chosen = GSON.toJsonTree(source.settings()).getAsJsonObject();
        for (String key : local.keySet())
            if (excluded.contains(Section.of(key))) chosen.add(key, local.get(key));
        return new Transfer(GSON.fromJson(chosen, ClubConfig.class), source.sourceVersion(), source.note(), source.complete());
    }

    static CompletableFuture<Path> importSettings(Transfer transfer, net.minecraft.client.MinecraftClient client) {
        get();
        if (readOnlyReason != null || importing)
            return CompletableFuture.failedFuture(new IOException("Profile is locked"));
        importing = true;
        return CompletableFuture.supplyAsync(() -> {
            try {
                return SettingsFiles.replaceWithBackup(path, GSON.toJson(transfer.settings()));
            } catch (IOException e) {
                throw new CompletionException(e);
            }
        }, IO).whenCompleteAsync((backup, error) -> {
            importing = false;
            if (error == null) {
                INSTANCE = transfer.settings();
                recoveryNotice = saveFailure = null;
            }
        }, client);
    }

    static Transfer decode(String json, boolean transfer) {
        if (json == null || json.length() > SettingsFiles.MAX_BYTES
                || json.getBytes(java.nio.charset.StandardCharsets.UTF_8).length > SettingsFiles.MAX_BYTES) {
            throw new JsonParseException("Club settings are larger than 1 MB.");
        }
        JsonElement element = JsonParser.parseString(json);
        if (!element.isJsonObject()) throw new JsonParseException("Expected a Club settings object.");
        JsonObject source = element.getAsJsonObject();
        boolean versioned = source.has("version") && !source.get("version").isJsonNull();
        int schema = versioned ? schemaVersion(source.get("version")) : 0;
        if (transfer) {
            if (schema > CURRENT_VERSION) {
                throw new JsonParseException("Use a newer Club version to import these settings.");
            }
            validateTransfer(source);
        }
        if (schema > CURRENT_VERSION) {
            ClubConfig compatible;
            try {
                compatible = GSON.fromJson(source, ClubConfig.class);
                compatible.sanitize();
                compatible.normalizeRanges();
            } catch (JsonParseException e) {
                compatible = new ClubConfig();
            }
            compatible.version = schema;
            return new Transfer(compatible, schema);
        }
        ClubConfig settings = GSON.fromJson(source, ClubConfig.class);
        settings.sanitize();
        settings.migrate(source, schema, versioned);
        settings.normalizeRanges();
        return new Transfer(settings, schema);
    }

    private static int schemaVersion(JsonElement version) {
        if (!version.isJsonPrimitive() || !version.getAsJsonPrimitive().isNumber()) {
            throw new JsonParseException("The Club settings version must be a whole number.");
        }
        try {
            int schema = version.getAsBigDecimal().intValueExact();
            if (schema < 0) throw new ArithmeticException("Negative schema");
            return schema;
        } catch (ArithmeticException | NumberFormatException e) {
            throw new JsonParseException("Invalid Club settings version.", e);
        }
    }

    private static void validateTransfer(JsonObject source) {
        JsonObject defaults = GSON.toJsonTree(new ClubConfig()).getAsJsonObject();
        boolean recognized = false;
        for (var entry : source.entrySet()) {
            JsonElement sample = defaults.get(entry.getKey());
            if (sample == null || entry.getKey().equals("version") || entry.getValue().isJsonNull()) continue;
            validateType(entry.getValue(), sample, entry.getKey());
            recognized = true;
        }
        if (!recognized) throw new JsonParseException("No Club settings were found in the clipboard.");
    }

    private static void validateType(JsonElement input, JsonElement example, String field) {
        if (input.isJsonNull()) return;
        if (example.isJsonObject() && input.isJsonObject()) {
            for (var entry : input.getAsJsonObject().entrySet()) {
                JsonElement sample = example.getAsJsonObject().get(entry.getKey());
                if (sample != null) validateType(entry.getValue(), sample, field + "." + entry.getKey());
            }
            return;
        }
        if (example.isJsonArray() && input.isJsonArray()) return;
        if (example.isJsonPrimitive() && input.isJsonPrimitive()) {
            var a = input.getAsJsonPrimitive();
            var b = example.getAsJsonPrimitive();
            if (a.isBoolean() == b.isBoolean() && a.isNumber() == b.isNumber()) return;
        }
        throw new JsonParseException("Unexpected value for " + field + ".");
    }

    // Take an independent snapshot on the game thread. One background writer formats and writes
    // only the latest queued revision, so toggling a module never
    // blocks a frame on disk I/O. The writer stages into *.tmp and atomically moves over the real file:
    // a crash mid-write can no longer leave a truncated JSON that load() would junk.
    private static final java.util.concurrent.ExecutorService IO =
            java.util.concurrent.Executors.newSingleThreadExecutor(r -> {
                Thread t = new Thread(r, "club-config-io");
                t.setDaemon(true);   // flushed explicitly via close() on client stop
                return t;
            });

    public static void save() {
        if (INSTANCE == null || path == null || importing || readOnlyReason != null) return;
        JsonElement snapshot = GSON.toJsonTree(INSTANCE);
        long ticket = revision.incrementAndGet();
        try {
            IO.execute(() -> {
                if (ticket == revision.get()) write(GSON.toJson(snapshot));
            });
        } catch (java.util.concurrent.RejectedExecutionException e) {
            write(GSON.toJson(snapshot));   // writer already closed (client stopping)
        }
    }

    /** Drains any queued write and stops the writer (client shutdown — daemon thread wouldn't finish). */
    public static void close() {
        IO.shutdown();
        try {
            if (!IO.awaitTermination(2, java.util.concurrent.TimeUnit.SECONDS))
                ClubMod.LOGGER.warn("[Club] Config writer did not drain before shutdown");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private static void write(String json) {
        try {
            SettingsFiles.write(path, json);
            saveFailure = null;
        } catch (IOException e) {
            saveFailure = "Settings not saved. Check access to the config folder.";
            ClubMod.LOGGER.warn("[Club] Failed to save config", e);
        }
    }

    /** Guards against null sub-objects when loading an old/partial file. */
    private void sanitize() {
        if (hands == null) hands = new Hands();
        if (hands.rightHand == null) hands.rightHand = new HandSide();
        if (hands.leftHand == null) hands.leftHand = new HandSide();
        if (animations == null) animations = new Animations();
        if (zoom == null) zoom = new Zoom();
        zoom.factor = inRange(zoom.factor, 2f, 8f, 4f);
        zoom.smoothness = inRange(zoom.smoothness, 0f, 1f, .5f);
        if (toggleSprint == null) toggleSprint = new ToggleSprint();
        if (moduleBinds == null) moduleBinds = new java.util.HashMap<>();
        if (screenStretch == null) screenStretch = new ScreenStretch();
        if (perf == null) perf = new Perf();
        perf.backgroundFps = Math.clamp(perf.backgroundFps, 15, 60);
        // Dereferenced on the particle hot path (MixinParticleManagerVisibility, every addParticle): a
        // hand-edited "particles": null — or a partial file — must be a default, never an NPE mid-frame.
        if (particles == null) particles = new Particles();
        if (particles.hidden == null) particles.hidden = new java.util.HashSet<>();
        // Read every client tick by HitboxModule (config -> HitboxState) and by the render mixins that
        // gate on it — a hand-edited "hitboxes": null must be a default, never an NPE mid-frame.
        if (hitboxes == null) hitboxes = new Hitboxes();
        // Read every frame by the render mixins as an outline-thickness multiplier; a hand-edited or stale
        // value must self-heal into [1,4] so the loop count / stroke width can never go pathological.
        hitboxes.lineWidth = inRange(hitboxes.lineWidth, 1f, 4f, 1f);
        int last = com.club.combat.HitboxColors.ARGB.length - 1;
        if (hitboxes.colorA < 0 || hitboxes.colorA > last) hitboxes.colorA = com.club.combat.HitboxColors.ACCENT;
        if (hitboxes.colorB < 0 || hitboxes.colorB > last) hitboxes.colorB = com.club.combat.HitboxColors.WHITE;
        if (hud == null) hud = new Hud();
        if (hud.origins == null) hud.origins = new java.util.HashMap<>();
        hud.origins.entrySet().removeIf(e -> !ProfileMerge.POSITIONS.containsKey(e.getKey())
                || e.getValue() == null || Math.abs((long) e.getValue()) > 65536);
        // Canonicalize armorLayout ONCE here (Stage 29) instead of clamping at every read site: an
        // old/hand-edited value (e.g. the retired 2, or junk) self-heals to 0/1 on load.
        hud.armorLayout = ArmorLayout.fromIndex(hud.armorLayout).index();
        if (hud.style < 0 || hud.style > 2) hud.style = 0;
    }

    /** Only transform data that used an older representation. Field defaults cover missing values. */
    private void migrate(JsonObject source, int schema, boolean versioned) {
        JsonObject rawHands = section(source, "hands");
        JsonObject rawRight = section(rawHands, "rightHand");
        if (schema < 3) {
            if (!rawRight.has("scale") && hands.scale != null) hands.rightHand.scale = hands.scale;
            if (!rawRight.has("offsetX") && hands.offsetX != null) hands.rightHand.offsetX = hands.offsetX;
            if (!rawRight.has("offsetY") && hands.offsetY != null) hands.rightHand.offsetY = hands.offsetY;
            if (!rawRight.has("offsetZ") && hands.offsetZ != null) hands.rightHand.offsetZ = hands.offsetZ;
        }
        hands.scale = hands.offsetX = hands.offsetY = hands.offsetZ = null;

        JsonObject rawHud = section(source, "hud");
        if (schema < 17 && !rawHud.isEmpty()) {
            if (!rawHud.has("armorLayout")) hud.armorLayout = ArmorLayout.COLUMN.index();
            if (!rawHud.has("armorX")) hud.armorX = 8;
            if (!rawHud.has("armorY")) hud.armorY = 8;
            if (!rawHud.has("potionX")) hud.potionX = 8;
            if (!rawHud.has("potionY")) hud.potionY = 70;
            if (!rawHud.has("infoY")) hud.infoY = 120;
        }
        boolean legacyHud = schema < 3 && hud.scale != null;
        if (legacyHud && hud.scale > 0) {
            if (!rawHud.has("armorScale")) hud.armorScale = hud.scale;
            if (!rawHud.has("potionScale")) hud.potionScale = hud.scale;
            if (!rawHud.has("targetScale")) hud.targetScale = hud.scale;
        }
        hud.scale = null;
        if (schema < 9 && hud.space == null && (legacyHud || (versioned && !rawHud.isEmpty()))) {
            hud.space = 0;
        }

        if (versioned && schema < 8 && "R16_9".equals(screenStretch.preset)) screenStretch.preset = "AUTO";
        moduleBinds.keySet().retainAll(ModuleBinds.KEYED);
        version = CURRENT_VERSION;
    }

    private static JsonObject section(JsonObject source, String key) {
        JsonElement value = source.get(key);
        return value != null && value.isJsonObject() ? value.getAsJsonObject() : new JsonObject();
    }

    private void normalizeRanges() {
        animations.type = com.club.modules.animations.AnimationType.fromName(animations.type).name();
        screenStretch.preset = com.club.modules.screenstretch.StretchPreset.fromName(screenStretch.preset).name();
        for (HandSide hand : new HandSide[]{hands.rightHand, hands.leftHand}) {
            hand.scale = inRange(hand.scale, 0.5f, 2f, 1f);
            hand.offsetX = inRange(hand.offsetX, -1f, 1f, 0f);
            hand.offsetY = inRange(hand.offsetY, -1f, 1f, 0f);
            hand.offsetZ = inRange(hand.offsetZ, -1f, 1f, 0f);
        }
        animations.speed = inRange(animations.speed, 0.5f, 2f, 1f);
        animations.amplitude = inRange(animations.amplitude, 0.5f, 1.5f, 1f);
        hud.armorScale = inRange(hud.armorScale, 0.5f, 2f, 1f);
        hud.potionScale = inRange(hud.potionScale, 0.5f, 2f, 1f);
        hud.targetScale = inRange(hud.targetScale, 0.5f, 2f, 1f);
        hud.infoScale = inRange(hud.infoScale, 0.5f, 2f, 1f);
        hud.sprintScale = inRange(hud.sprintScale, 0.5f, 2f, 1f);
        hud.hitDistanceScale = inRange(hud.hitDistanceScale, 0.5f, 2f, 1f);
    }

    private static float inRange(float value, float min, float max, float fallback) {
        return Float.isFinite(value) ? Math.clamp(value, min, max) : fallback;
    }
}
