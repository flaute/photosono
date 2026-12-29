package com.flaute.photosono.scan;

import java.nio.file.Path;
import java.util.Locale;
import java.util.Set;

/** Operating-system and NAS leftovers that are skipped without being counted as photos. */
final class JunkFilter {

    private static final Set<String> JUNK_FILES = Set.of(
            "thumbs.db", "ehthumbs.db", "ehthumbs_vista.db", "desktop.ini", "picasa.ini", ".picasa.ini");

    private static final Set<String> JUNK_DIRS = Set.of(
            "@eadir",                     // Synology thumbnails
            "#recycle", "#snapshot",      // Synology recycle bin / snapshots
            "$recycle.bin",               // Windows recycle bin
            "system volume information",  // Windows
            "lost+found");                // Linux file system check

    private JunkFilter() {
    }

    /** Hidden files (including macOS "._" and .DS_Store files) and known thumbnail databases. */
    static boolean isJunkFile(Path file) {
        String name = file.getFileName().toString();
        return name.startsWith(".") || JUNK_FILES.contains(name.toLowerCase(Locale.ROOT));
    }

    /** Hidden folders (.Trashes, .thumbnails, …) and known recycle bin / thumbnail folders. */
    static boolean isJunkDir(Path dir) {
        Path fileName = dir.getFileName();
        if (fileName == null) {
            return false;
        }
        String name = fileName.toString();
        return name.startsWith(".") || JUNK_DIRS.contains(name.toLowerCase(Locale.ROOT));
    }
}
