package com.flaute.photosono.process;

import com.flaute.photosono.TestImages;
import com.flaute.photosono.config.PhotosonoProperties;
import com.flaute.photosono.media.MediaInspector;
import com.flaute.photosono.process.FileProcessor.Outcome;
import com.flaute.photosono.store.Sha256;
import com.flaute.photosono.store.ShardedStore;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;

class FileProcessorTest {

    @TempDir
    Path temp;

    private PhotosonoProperties properties;
    private FileProcessor processor;
    private Path input;

    @BeforeEach
    void setUp() {
        input = temp.resolve("input");
        properties = new PhotosonoProperties(input, temp.resolve("originals"), temp.resolve("unknown-type"),
                temp.resolve("corrupted"), temp.resolve("invalid-size"), 100, 100, Duration.ofHours(1));
        processor = new FileProcessor(properties, new MediaInspector());
    }

    @Test
    void newPhotoIsStoredByHashWithNormalizedExtension() throws IOException {
        Path photo = TestImages.jpeg(input.resolve("holiday/IMG_0001.JPEG"), 400, 300);
        String hash = Sha256.of(photo);

        assertThat(processor.process(photo)).isEqualTo(Outcome.STORED);
        assertThat(stored(properties.originalsDir(), hash, "jpg")).hasSameBinaryContentAs(photo);
        assertThat(photo).exists();  // input is never changed
    }

    @Test
    void identicalCopyIsNotStoredTwice() throws IOException {
        Path first = TestImages.jpeg(input.resolve("a/IMG_0001.jpg"), 400, 300);
        Path copy = input.resolve("b/IMG_0001 copy.JPG");
        Files.createDirectories(copy.getParent());
        Files.copy(first, copy);

        assertThat(processor.process(first)).isEqualTo(Outcome.STORED);
        assertThat(processor.process(copy)).isEqualTo(Outcome.ALREADY_STORED);
        assertThat(processor.process(first)).isEqualTo(Outcome.ALREADY_STORED);
    }

    @Test
    void wronglyNamedPhotoGetsTheExtensionOfItsContent() throws IOException {
        Path png = TestImages.write(input.resolve("screenshot.jpg"), "png", 400, 300, 1);

        assertThat(processor.process(png)).isEqualTo(Outcome.STORED);
        assertThat(stored(properties.originalsDir(), Sha256.of(png), "png")).exists();
    }

    @Test
    void smallPhotoGoesToInvalidSize() throws IOException {
        Path icon = TestImages.write(input.resolve("icon.png"), "png", 99, 300, 1);

        assertThat(processor.process(icon)).isEqualTo(Outcome.INVALID_SIZE);
        assertThat(stored(properties.invalidSizeDir(), Sha256.of(icon), "png")).exists();
        assertThat(properties.originalsDir()).doesNotExist();
    }

    @Test
    void zeroMinimumDisablesTheSizeCheck() throws IOException {
        properties = new PhotosonoProperties(input, temp.resolve("originals"), temp.resolve("unknown-type"),
                temp.resolve("corrupted"), temp.resolve("invalid-size"), 0, 0, Duration.ofHours(1));
        processor = new FileProcessor(properties, new MediaInspector());
        Path tiny = TestImages.write(input.resolve("tiny.png"), "png", 1, 1, 1);

        assertThat(processor.process(tiny)).isEqualTo(Outcome.STORED);
    }

    @Test
    void cutOffPhotoGoesToCorrupted() throws IOException {
        Path photo = TestImages.jpeg(input.resolve("IMG_0002.JPG"), 400, 300);
        TestImages.truncate(photo, (int) Files.size(photo) / 2);

        assertThat(processor.process(photo)).isEqualTo(Outcome.CORRUPTED);
        assertThat(stored(properties.corruptedDir(), Sha256.of(photo), "jpg")).exists();
    }

    @Test
    void foreignFileGoesToUnknownTypeKeepingItsExtension() throws IOException {
        Path pdf = Files.writeString(Files.createDirectories(input).resolve("Invoice.PDF"), "not really a pdf");
        Path weird = Files.writeString(input.resolve("notes.t x t"), "text");

        assertThat(processor.process(pdf)).isEqualTo(Outcome.UNKNOWN_TYPE);
        assertThat(processor.process(weird)).isEqualTo(Outcome.UNKNOWN_TYPE);
        assertThat(stored(properties.unknownTypeDir(), Sha256.of(pdf), "pdf")).exists();
        assertThat(ShardedStore.shardDir(properties.unknownTypeDir(), Sha256.of(weird)).resolve(Sha256.of(weird)))
                .exists();
    }

    @Test
    void fileAlreadyInARejectFolderIsNotSortedAgain() throws IOException {
        Path icon = TestImages.write(input.resolve("icon.png"), "png", 50, 50, 1);
        assertThat(processor.process(icon)).isEqualTo(Outcome.INVALID_SIZE);

        // Even after lowering the limit, the file stays where it was first put.
        properties = new PhotosonoProperties(input, temp.resolve("originals"), temp.resolve("unknown-type"),
                temp.resolve("corrupted"), temp.resolve("invalid-size"), 10, 10, Duration.ofHours(1));
        processor = new FileProcessor(properties, new MediaInspector());

        assertThat(processor.process(icon)).isEqualTo(Outcome.ALREADY_STORED);
        assertThat(properties.originalsDir()).doesNotExist();
    }

    @Test
    void missingFileIsAnError() {
        assertThat(processor.process(input.resolve("gone.jpg"))).isEqualTo(Outcome.ERROR);
    }

    private static Path stored(Path root, String hash, String extension) {
        return ShardedStore.shardDir(root, hash).resolve(hash + "." + extension);
    }
}
