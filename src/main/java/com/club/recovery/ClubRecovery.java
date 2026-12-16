package com.club.recovery;

import com.club.ClubMod;
import net.fabricmc.loader.api.FabricLoader;

import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.channels.OverlappingFileLockException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.Objects;

/**
 * One launch journal per game directory. The lock distinguishes an interrupted launch from a
 * second, still-running instance. There are no Minecraft classes here: Mixin calls this before
 * Fabric invokes the client initializer.
 */
public final class ClubRecovery implements AutoCloseable {
    public enum Reason {
        STARTUP_INTERRUPTED, CLIENT_CRASH, HUD_FAILURE, REQUESTED, UNAVAILABLE
    }

    private enum Phase { STARTING, PLAYING, RECOVERY }

    private record Entry(Phase phase, long startedAt, Reason reason) {
        String encode() {
            return phase + " " + startedAt + " " + (reason == null ? "-" : reason);
        }
    }

    private static ClubRecovery session;

    private final Path journal;
    private final Path crashReports;
    private final FileChannel lease;
    private final long startedAt = System.currentTimeMillis();
    private final Reason reason;
    private final boolean requested;
    private boolean ready;
    private boolean retryScheduled;
    private boolean closed;
    private Reason pending;

    public static synchronized ClubRecovery session() {
        if (session == null) {
            var loader = FabricLoader.getInstance();
            session = new ClubRecovery(loader.getConfigDir(), loader.getGameDir(),
                    Boolean.getBoolean("club.safeMode"));
            if (session.safe()) ClubMod.LOGGER.warn("[Club] Safe Mode is active ({})", session.reason());
        }
        return session;
    }

    ClubRecovery(Path configDir, Path gameDir, boolean requested) {
        this.requested = requested;
        journal = configDir.resolve("club_recovery_state");
        crashReports = gameDir.resolve("crash-reports");
        LockAttempt attempt = acquire(configDir);
        lease = attempt.channel();
        // A live owner's STARTING marker is not a crash. A persisted recovery
        // marker, however, must protect every reader of this profile.
        Reason previous = requested ? Reason.REQUESTED : attempt.failed() ? Reason.UNAVAILABLE : previousFailure();
        if (lease != null && !requested) {
            if (previous != null) record(Phase.RECOVERY, previous);
            else if (!record(Phase.STARTING, null)) previous = Reason.UNAVAILABLE;
        }
        reason = previous;
    }

    public boolean safe() { return reason != null; }
    public Reason reason() { return reason; }
    private boolean ownsJournal() { return lease != null && !closed; }
    public boolean canWriteSettings() { return ownsJournal() && !safe(); }
    public boolean requested() { return requested; }
    public boolean canRetry() {
        return safe() && !requested && ownsJournal() && !retryScheduled;
    }
    public boolean retryScheduled() { return retryScheduled; }

    public void ready() {
        if (ready) return;
        ready = true;
        if (!safe() && pending == null) record(Phase.PLAYING, null);
    }

    public void hudFailed() {
        if (safe() || pending != null) return;
        pending = Reason.HUD_FAILURE;
        record(Phase.RECOVERY, pending);
    }

    /** A retry never applies mixins to the current process. The next normal launch can fail safely. */
    public boolean scheduleRetry() {
        if (!canRetry()) return false;
        try {
            Files.deleteIfExists(journal);
            retryScheduled = true;
            return true;
        } catch (IOException e) {
            ClubMod.LOGGER.warn("[Club] Could not schedule a normal launch", e);
            return false;
        }
    }

    @Override public void close() {
        if (!ownsJournal()) return;
        try {
            if (!safe() && pending == null) {
                if (hasCrashSince(startedAt)) record(Phase.RECOVERY, Reason.CLIENT_CRASH);
                else Files.deleteIfExists(journal);
            }
        } catch (IOException e) {
            ClubMod.LOGGER.warn("[Club] Could not clear the launch journal", e);
        } finally {
            closed = true;
            try { lease.close(); }
            catch (IOException e) { ClubMod.LOGGER.warn("[Club] Could not close the launch journal lock", e); }
        }
    }

    private record LockAttempt(FileChannel channel, boolean failed) {}

    private static LockAttempt acquire(Path configDir) {
        try {
            Files.createDirectories(configDir);
            FileChannel channel = FileChannel.open(configDir.resolve("club_settings.lock"),
                    StandardOpenOption.CREATE, StandardOpenOption.WRITE);
            try {
                if (channel.tryLock() != null) return new LockAttempt(channel, false);
            } catch (OverlappingFileLockException ignored) {
                // Another client in the same JVM owns the lock.
            } catch (IOException | RuntimeException e) {
                channel.close();
                throw e;
            }
            channel.close();
            ClubMod.LOGGER.warn("[Club] Another instance owns the settings directory. Saving is disabled here.");
        } catch (IOException | SecurityException e) {
            ClubMod.LOGGER.warn("[Club] Could not lock the settings directory", e);
            return new LockAttempt(null, true);
        }
        return new LockAttempt(null, false);
    }

    private Reason previousFailure() {
        try {
            if (Files.notExists(journal)) return null;
            if (!Files.isRegularFile(journal) || Files.size(journal) > 160) return Reason.UNAVAILABLE;
            String[] fields = Files.readString(journal).strip().split(" ");
            if (fields.length != 3) return Reason.UNAVAILABLE;
            long previousStart = Long.parseLong(fields[1]);
            if (previousStart <= 0 || previousStart > startedAt) return Reason.UNAVAILABLE;
            return switch (Phase.valueOf(fields[0])) {
                case STARTING -> lease == null ? null : Reason.STARTUP_INTERRUPTED;
                case PLAYING -> lease != null && hasCrashSince(previousStart) ? Reason.CLIENT_CRASH : null;
                case RECOVERY -> Reason.valueOf(fields[2]);
            };
        } catch (IOException | IllegalArgumentException e) {
            ClubMod.LOGGER.warn("[Club] Could not read the previous launch journal", e);
            return Reason.UNAVAILABLE;
        }
    }

    private boolean hasCrashSince(long since) {
        if (!Files.isDirectory(crashReports)) return false;
        try (var reports = Files.newDirectoryStream(crashReports, "crash-*-client.txt")) {
            for (Path report : reports) {
                if (!Files.isRegularFile(report)) continue;
                try {
                    if (Files.getLastModifiedTime(report).toMillis() >= since) return true;
                } catch (java.nio.file.NoSuchFileException ignored) {
                    // The launcher removed this report after the listing.
                }
            }
        } catch (IOException | java.nio.file.DirectoryIteratorException e) {
            ClubMod.LOGGER.warn("[Club] Could not check for a new crash report", e);
        }
        return false;
    }

    private boolean record(Phase phase, Reason reason) {
        if (!ownsJournal()) return false;
        Path temporary = journal.resolveSibling(journal.getFileName() + ".tmp");
        try {
            Files.writeString(temporary, new Entry(Objects.requireNonNull(phase), startedAt, reason).encode());
            com.club.util.AtomicFiles.replace(temporary, journal);
            return true;
        } catch (IOException | SecurityException e) {
            ClubMod.LOGGER.warn("[Club] Could not write the launch journal", e);
            return false;
        }
    }
}
