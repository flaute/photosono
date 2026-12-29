package com.flaute.photosono.store;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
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
    void storesUnderTwoSingleCharacterFoldersAndKeepsModifiedTime() throws IOException {
        Path source = Files.writeString(temp.resolve("IMG_1.JPG"), "photo");
        FileTime modified = FileTime.from(Instant.parse("2019-07-14T10:15:30Z"));
        Files.setLastModifiedTime(source, modified);
        Path root = temp.resolve("originals");
        String hash = Sha256.of(source);

        ShardedStore.Result result = ShardedStore.store(source, root, hash, "jpg");

        Path target = root.resolve(hash.substring(0, 1)).resolve(hash.substring(1, 2)).resolve(hash + ".jpg");
        assertThat(result).isEqualTo(ShardedStore.Result.COPIED);
        assertThat(target).hasContent("photo");
        assertThat(Files.getLastModifiedTime(target)).isEqualTo(modified);
        assertThat(target.getParent()).isDirectoryNotContaining("glob:**.part");
    }

    @Test
    void sameHashWithAnotherExtensionIsAlreadyPresent() throws IOException {
        Path source = Files.writeString(temp.resolve("clip.3gp"), "video");
        Path root = temp.resolve("originals");
        String hash = Sha256.of(source);
        ShardedStore.store(source, root, hash, "mp4");

        assertThat(ShardedStore.store(source, root, hash, "3gp")).isEqualTo(ShardedStore.Result.ALREADY_PRESENT);
        assertThat(ShardedStore.shardDir(root, hash)).isDirectoryContaining(p -> p.endsWith(hash + ".mp4"));
        assertThat(ShardedStore.shardDir(root, hash)).isDirectoryNotContaining(p -> p.endsWith(hash + ".3gp"));
    }

    @Test
    void fileWithoutExtensionIsFound() throws IOException {
        Path source = Files.writeString(temp.resolve("README"), "text");
        Path root = temp.resolve("unknown-type");
        String hash = Sha256.of(source);

        ShardedStore.store(source, root, hash, "");

        assertThat(ShardedStore.shardDir(root, hash).resolve(hash)).exists();
        assertThat(ShardedStore.contains(root, hash)).isTrue();
    }

    @Test
    void leftoverPartialCopyDoesNotCountAndIsReplaced() throws IOException {
        Path source = Files.writeString(temp.resolve("a.jpg"), "complete content");
        Path root = temp.resolve("originals");
        String hash = Sha256.of(source);
        Path shard = Files.createDirectories(ShardedStore.shardDir(root, hash));
        Files.writeString(shard.resolve("." + hash + ".part"), "compl");  // from an interrupted run

        assertThat(ShardedStore.contains(root, hash)).isFalse();
        assertThat(ShardedStore.store(source, root, hash, "jpg")).isEqualTo(ShardedStore.Result.COPIED);
        assertThat(shard.resolve(hash + ".jpg")).hasContent("complete content");
        assertThat(shard.resolve("." + hash + ".part")).doesNotExist();
    }

    @Test
    void missingRootContainsNothing() throws IOException {
        assertThat(ShardedStore.contains(temp.resolve("nope"), "ab12")).isFalse();
    }
}
