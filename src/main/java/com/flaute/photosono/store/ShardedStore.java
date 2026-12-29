package com.flaute.photosono.store;

import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

/**
 * Stores files under a root folder by content hash: {@code root/a/9/a9f3….ext}.
 * <p>
 * A file is first copied to a hidden {@code .<hash>.part} file next to its final place and
 * then renamed atomically, so an interrupted copy never leaves a half-written file under
 * the final name (which would otherwise be taken for a complete duplicate forever).
 */
public final class ShardedStore {

    private ShardedStore() {
    }

    public enum Result { COPIED, ALREADY_PRESENT }

    public static Path shardDir(Path root, String hash) {
        return root.resolve(hash.substring(0, 1)).resolve(hash.substring(1, 2));
    }

    /** True if the root already holds a file with this hash, whatever its extension. */
    public static boolean contains(Path root, String hash) throws IOException {
        Path dir = shardDir(root, hash);
        if (!Files.isDirectory(dir)) {
            return false;
        }
        try (DirectoryStream<Path> matches = Files.newDirectoryStream(dir, "{" + hash + "," + hash + ".*}")) {
            return matches.iterator().hasNext();
        }
    }

    /**
     * Copies {@code source} to {@code root/a/9/<hash>.<extension>} unless a file with the
     * same hash is already there. The copy keeps the source's last-modified time.
     *
     * @param extension lowercase extension without a dot; empty for none
     */
    public static Result store(Path source, Path root, String hash, String extension) throws IOException {
        if (contains(root, hash)) {
            return Result.ALREADY_PRESENT;
        }
        Path dir = shardDir(root, hash);
        Files.createDirectories(dir);

        Path target = dir.resolve(extension.isEmpty() ? hash : hash + "." + extension);
        Path partial = dir.resolve("." + hash + ".part");
        try {
            Files.copy(source, partial, StandardCopyOption.REPLACE_EXISTING);
            Files.setLastModifiedTime(partial, Files.getLastModifiedTime(source));
            try {
                Files.move(partial, target, StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException e) {
                // Some network/FUSE file systems; a plain rename in the same folder is still safe enough.
                Files.move(partial, target);
            }
        } finally {
            Files.deleteIfExists(partial);
        }
        return Result.COPIED;
    }
}
