package com.flaute.photosono.scan;

import java.nio.file.Path;
import java.util.Locale;
import java.util.Set;

/**
 * Operating-system and NAS leftovers; they are moved to failures as system files, never stored.
 */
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

    /**
     * Hidden files (including macOS "._" and .DS_Store files) and known thumbnail databases.
     */
    static boolean isJunkFile(Path file) {
        String name = file.getFileName().toString();
        return name.startsWith(".") || JUNK_FILES.contains(name.toLowerCase(Locale.ROOT));
    }

    /**
     * True if the file, given relative to the input folder, is junk itself or lies in a hidden
     * folder (.Trashes, .thumbnails, …) or a known recycle bin / thumbnail folder (@eaDir, …).
     */
    static boolean isJunk(Path relative) {
        if (isJunkFile(relative)) {
            return true;
        }
        Path parent = relative.getParent();
        if (parent == null) {
            return false;
        }
        for (Path part : parent) {
            String name = part.toString();
            if (name.startsWith(".") || JUNK_DIRS.contains(name.toLowerCase(Locale.ROOT))) {
                return true;
            }
        }
        return false;
    }
}
