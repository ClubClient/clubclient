package com.club.recovery;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class ClubRecoveryTest {
    @TempDir Path game;

    @Test void confirmedStartupFailureAlsoProtectsASecondInstance() throws IOException {
        previous("STARTING", "-");
        try (ClubRecovery owner = open(); ClubRecovery second = open()) {
            assertEquals(ClubRecovery.Reason.STARTUP_INTERRUPTED, owner.reason());
            assertEquals(owner.reason(), second.reason());
            assertFalse(second.canRetry());
            assertFalse(second.canWriteSettings());
        }
    }

    @Test void journalWriteFailureIsNotMistakenForAnActiveOwner() throws IOException {
        Files.createDirectories(config().resolve("club_recovery_state.tmp"));
        try (ClubRecovery safe = open()) {
            assertEquals(ClubRecovery.Reason.UNAVAILABLE, safe.reason());
            assertFalse(safe.canWriteSettings());
        }
    }

    @Test void inaccessibleLockIsNotMistakenForAnActiveOwner() throws IOException {
        Files.createDirectories(config().resolve("club_settings.lock"));
        try (ClubRecovery safe = open()) {
            assertEquals(ClubRecovery.Reason.UNAVAILABLE, safe.reason());
            assertFalse(safe.canWriteSettings());
        }
    }

    @Test void manualModeProtectsTheProfileAndCannotPromiseARegularRestart() throws IOException {
        try (ClubRecovery safe = new ClubRecovery(config(), game, true)) {
            assertTrue(safe.requested());
            assertFalse(safe.canWriteSettings());
            assertFalse(safe.scheduleRetry());
            safe.hudFailed();
            safe.ready();
        }
        assertFalse(Files.exists(journal()));
        try (ClubRecovery normal = open()) { assertTrue(normal.canWriteSettings()); }
    }

    @Test void retryClearsOnlyTheFailureAndCannotUnlockSettingsInThisProcess() throws IOException {
        previous("RECOVERY", "CLIENT_CRASH");
        try (ClubRecovery safe = new ClubRecovery(config(), game, true)) {
            assertEquals(ClubRecovery.Reason.REQUESTED, safe.reason());
            assertTrue(safe.requested());
            assertFalse(safe.canRetry());
            assertFalse(safe.scheduleRetry());
        }
        try (ClubRecovery safe = open()) {
            assertEquals(ClubRecovery.Reason.CLIENT_CRASH, safe.reason());
            try (ClubRecovery reader = open()) {
                assertTrue(reader.safe());
                assertFalse(reader.canRetry());
                assertEquals(safe.reason(), reader.reason());
            }
            assertTrue(safe.canRetry());
            assertTrue(safe.scheduleRetry());
            assertFalse(safe.canRetry());
            assertFalse(safe.canWriteSettings());
            assertFalse(safe.scheduleRetry());
            try (ClubRecovery second = open()) { assertFalse(second.canWriteSettings()); }
        }
        try (ClubRecovery next = open()) { assertFalse(next.safe()); }
    }

    @Test void aCleanShutdownWithAnActualClientReportPreservesTheWarning() throws IOException {
        try (ClubRecovery startup = open()) {
            startup.ready();
            Path file = Files.createDirectories(game.resolve("crash-reports")).resolve("crash-now-client.txt");
            Files.writeString(file, "test");
            Files.setLastModifiedTime(file, java.nio.file.attribute.FileTime.fromMillis(System.currentTimeMillis() + 500));
        }
        try (ClubRecovery safe = open()) {
            assertEquals(ClubRecovery.Reason.CLIENT_CRASH, safe.reason());
            assertFalse(safe.canWriteSettings());
        }
    }

    @Test void staleOrServerReportsDoNotTrapTheClientInRecovery() throws IOException {
        previous("PLAYING", "-");
        Path reports = Files.createDirectories(game.resolve("crash-reports"));
        Path stale = Files.writeString(reports.resolve("crash-old-client.txt"), "old");
        Files.setLastModifiedTime(stale, java.nio.file.attribute.FileTime.fromMillis(10));
        Files.writeString(reports.resolve("crash-today-server.txt"), "server");
        try (ClubRecovery normal = open()) { assertFalse(normal.safe()); }
    }

    @Test void interruptedStartupStaysSafeUntilRetry() throws IOException {
        previous("STARTING", "-");
        try (ClubRecovery safe = open()) {
            assertEquals(ClubRecovery.Reason.STARTUP_INTERRUPTED, safe.reason());
            safe.ready();
        }
        try (ClubRecovery safe = open()) {
            assertTrue(safe.safe());
            assertTrue(safe.scheduleRetry());
            assertTrue(safe.safe(), "retry takes effect at the next launch");
        }
        try (ClubRecovery next = open()) {
            assertFalse(next.safe());
        }
        assertFalse(Files.exists(journal()));
    }

    @Test void anExitAfterLoadingNeedsACrashReport() throws IOException {
        previous("PLAYING", "-");
        try (ClubRecovery next = open()) {
            assertFalse(next.safe());
        }
        previous("PLAYING", "-");
        Path reports = Files.createDirectories(game.resolve("crash-reports"));
        Files.writeString(reports.resolve("crash-test-client.txt"), "Client report");
        try (ClubRecovery next = open()) {
            assertEquals(ClubRecovery.Reason.CLIENT_CRASH, next.reason());
        }
    }

    @Test void cleanShutdownClearsTheJournalAndHudFailureSurvivesShutdown() throws IOException {
        try (ClubRecovery startup = open()) {
            startup.ready();
        }
        assertFalse(Files.exists(journal()));
        try (ClubRecovery startup = open()) {
            startup.ready();
            startup.hudFailed();
        }
        try (ClubRecovery next = open()) {
            assertEquals(ClubRecovery.Reason.HUD_FAILURE, next.reason());
        }
    }

    @Test void transientReaderDoesNotLoseHudFailure() throws Exception {
        if (java.io.File.separatorChar != '\\') return;
        try (ClubRecovery startup = open()) {
            startup.ready();
            try (var reader = java.nio.channels.FileChannel.open(journal(), java.nio.file.StandardOpenOption.READ,
                    com.sun.nio.file.ExtendedOpenOption.NOSHARE_DELETE)) {
                Thread unblock = Thread.startVirtualThread(() -> {
                    try { Thread.sleep(65); reader.close(); }
                    catch (Exception e) { throw new RuntimeException(e); }
                });
                startup.hudFailed();
                unblock.join();
            }
        }
        try (ClubRecovery next = open()) {
            assertEquals(ClubRecovery.Reason.HUD_FAILURE, next.reason());
        }
    }

    @Test void concurrentClientLeavesTheFirstClientsJournalAlone() throws IOException {
        try (ClubRecovery first = open()) {
            String marker = Files.readString(journal());
            try (ClubRecovery second = open()) {
                assertFalse(second.safe());
                assertFalse(second.canWriteSettings());
                second.ready();
                second.hudFailed();
            }
            assertEquals(marker, Files.readString(journal()));
        }
    }

    @Test void manualSafeModeDoesNotArmRecoveryOnACleanProfile() {
        try (ClubRecovery safe = new ClubRecovery(config(), game, true)) {
            assertEquals(ClubRecovery.Reason.REQUESTED, safe.reason());
        }
        assertFalse(Files.exists(journal()));
    }

    private ClubRecovery open() { return new ClubRecovery(config(), game, false); }
    private Path config() { return game.resolve("config"); }
    private Path journal() { return config().resolve("club_recovery_state"); }

    private void previous(String phase, String reason) throws IOException {
        Files.createDirectories(config());
        Files.writeString(journal(), phase + " " + (System.currentTimeMillis() - 10_000) + " " + reason);
    }
}
