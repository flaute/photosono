package com.flaute.photosono.store;

import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Iterator;
import java.util.Optional;

/**
 * Stores files under a root folder by content hash: {@code root/a/9/a9f3….ext}.
 * <p>
 * Files are moved in with an atomic rename. If the root is on another file system, the file is
 * copied to a hidden {@code .<hash>.part} file, renamed when complete and only then deleted from
 * its old place, so an interruption never leaves a half-written file under the final name.
 */
public final class ShardedStore {

    private ShardedStore() {
    }

    public static Path shardDir(Path root, String hash) {
        return root.resolve(hash.substring(0, 1)).resolve(hash.substring(1, 2));
    }

    /**
     * The stored file with this hash, whatever its extension.
     */
    public static Optional<Path> find(Path root, String hash) throws IOException {
        Path dir = shardDir(root, hash);
        if (!Files.isDirectory(dir)) {
            return Optional.empty();
        }
        try (DirectoryStream<Path> matches = Files.newDirectoryStream(dir, "{" + hash + "," + hash + ".*}")) {
            Iterator<Path> it = matches.iterator();
            return it.hasNext() ? Optional.of(it.next()) : Optional.empty();
        }
    }

    /**
     * Moves {@code source} to {@code root/a/9/<hash>.<extension>}, keeping its last-modified time.
     *
     * @param extension lowercase extension without a dot; empty for none
     * @return where the file now is
     */
    public static Path moveIn(Path source, Path root, String hash, String extension) throws IOException {
        Path dir = shardDir(root, hash);
        Files.createDirectories(dir);
        Path target = dir.resolve(extension.isEmpty() ? hash : hash + "." + extension);
        try {
            Files.move(source, target, StandardCopyOption.ATOMIC_MOVE);
            return target;
        } catch (AtomicMoveNotSupportedException e) {
            // different file system: copy safely, then remove the source
        }
        Path partial = dir.resolve("." + hash + ".part");
        try {
            Files.copy(source, partial, StandardCopyOption.REPLACE_EXISTING);
            Files.setLastModifiedTime(partial, Files.getLastModifiedTime(source));
            Files.move(partial, target, StandardCopyOption.ATOMIC_MOVE);
        } finally {
            Files.deleteIfExists(partial);
        }
        Files.delete(source);
        return target;
    }
}
