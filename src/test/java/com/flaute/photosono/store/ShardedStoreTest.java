package com.flaute.photosono.store;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.nio.file.attribute.PosixFilePermissions;
import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;

class ShardedStoreTest {

    @TempDir
    Path temp;

    @Test
    void sha256OfKnownContent() throws IOException {
        Path file = Files.writeString(temp.resolve("hello.txt"), "Hello, Photosono!");

        assertThat(Sha256.of(file)).isEqualTo("830ed3a5e2ff1036d0709136ad2ff94f2188d217d180a1e1c5c14e18081d497e");
    }

    @Test
    void movesUnderTwoSingleCharacterFoldersKeepingModifiedTime() throws IOException {
        Path source = Files.writeString(temp.resolve("IMG_1.JPG"), "photo");
        FileTime modified = FileTime.from(Instant.parse("2019-07-14T10:15:30Z"));
        Files.setLastModifiedTime(source, modified);
        Path root = temp.resolve("originals");
        String hash = Sha256.of(source);

        Path stored = ShardedStore.moveIn(source, root, hash, "jpg");

        assertThat(stored).isEqualTo(root.resolve(hash.substring(0, 1)).resolve(hash.substring(1, 2)).resolve(hash + ".jpg"));
        assertThat(stored).hasContent("photo");
        assertThat(Files.getLastModifiedTime(stored)).isEqualTo(modified);
        assertThat(source).doesNotExist();
    }

    @Test
    void storedFileIsReadableForEveryone() throws IOException {
        Path root = temp.resolve("originals");
        for (String permissions : new String[]{"rw-------", "rwxr-xr-x"}) {
            Path source = Files.writeString(temp.resolve("IMG.JPG"), permissions);
            Files.setPosixFilePermissions(source, PosixFilePermissions.fromString(permissions));

            Path stored = ShardedStore.moveIn(source, root, Sha256.of(source), "jpg");

            assertThat(PosixFilePermissions.toString(Files.getPosixFilePermissions(stored))).isEqualTo("rw-r--r--");
        }
    }

    @Test
    void findsAStoredFileWhateverItsExtension() throws IOException {
        Path source = Files.writeString(temp.resolve("clip.3gp"), "video");
        Path root = temp.resolve("originals");
        String hash = Sha256.of(source);
        Path stored = ShardedStore.moveIn(source, root, hash, "mp4");

        assertThat(ShardedStore.find(root, hash)).contains(stored);
        assertThat(ShardedStore.find(root, "ab" + hash.substring(2))).isEmpty();
        assertThat(ShardedStore.find(temp.resolve("nope"), hash)).isEmpty();
    }

    @Test
    void leftoverPartialCopyIsNotFound() throws IOException {
        Path root = temp.resolve("originals");
        String hash = "a9".repeat(32);
        Path shard = Files.createDirectories(ShardedStore.shardDir(root, hash));
        Files.writeString(shard.resolve("." + hash + ".part"), "half");  // from an interrupted copy

        assertThat(ShardedStore.find(root, hash)).isEmpty();
    }
}
