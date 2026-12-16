package com.club.util;

import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

/** Replace a staged file, tolerating a short Windows reader lock on either path. */
public final class AtomicFiles {
    private AtomicFiles() {}

    public static void replace(Path staged, Path target) throws IOException {
        for (int attempt = 0; ; attempt++) {
            try {
                try {
                    Files.move(staged, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
                } catch (AtomicMoveNotSupportedException e) {
                    Files.move(staged, target, StandardCopyOption.REPLACE_EXISTING);
                }
                return;
            } catch (java.nio.file.AccessDeniedException locked) {
                // Windows readers can briefly hold the destination without FILE_SHARE_DELETE.
                // Keep the staged snapshot intact and never delete the live profile to force a move.
                if (attempt >= 5) throw locked;
                try { Thread.sleep(12L << attempt); }
                catch (InterruptedException stopped) {
                    Thread.currentThread().interrupt();
                    throw new IOException("Interrupted while replacing " + target.getFileName(), stopped);
                }
            }
        }
    }
}
