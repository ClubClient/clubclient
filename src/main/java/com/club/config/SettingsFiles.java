package com.club.config;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;

final class SettingsFiles {
    static final int MAX_BYTES = 1_048_576;

    private SettingsFiles() {}

    static String read(Path source) throws IOException {
        if (Files.size(source) > MAX_BYTES) throw new IOException("Club settings exceed 1 MB");
        return Files.readString(source);
    }

    static Path backup(Path source, String previous, String reason) throws IOException {
        Path directory = source.getParent().resolve("club-backups");
        Files.createDirectories(directory);
        Path copy = Files.createTempFile(directory, reason + "-", ".json");
        try {
            Files.writeString(copy, previous);
            return copy;
        } catch (IOException e) {
            Files.deleteIfExists(copy);
            throw e;
        }
    }

    static Path latestBackup(Path configDir) throws IOException {
        Path directory = configDir.resolve("club-backups");
        if (!Files.isDirectory(directory)) return null;
        Path latest = null;
        java.nio.file.attribute.FileTime time = null;
        try (var files = Files.newDirectoryStream(directory, "before-import-*.json")) {
            for (Path file : files) {
                if (!Files.isRegularFile(file, java.nio.file.LinkOption.NOFOLLOW_LINKS)) continue;
                var modified = Files.getLastModifiedTime(file);
                if (time == null || modified.compareTo(time) > 0) {
                    latest = file;
                    time = modified;
                }
            }
        }
        return latest;
    }

    static Path replaceWithBackup(Path target, String content) throws IOException {
        String previous;
        try {
            previous = read(target);
        } catch (NoSuchFileException e) {
            previous = null;
        }
        Path copy = previous == null ? null : backup(target, previous, "before-import");
        write(target, content);
        return copy;
    }

    static void write(Path target, String content) throws IOException {
        if (content.getBytes(java.nio.charset.StandardCharsets.UTF_8).length > MAX_BYTES) {
            throw new IOException("Club settings exceed 1 MB");
        }
        Files.createDirectories(target.getParent());
        Path staged = Files.createTempFile(target.getParent(), "club-settings-", ".tmp");
        try {
            Files.writeString(staged, content);
            com.club.util.AtomicFiles.replace(staged, target);
        } finally {
            Files.deleteIfExists(staged);
        }
    }
}
