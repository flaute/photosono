package com.flaute.photosono.process;

import com.flaute.photosono.TestImages;
import com.flaute.photosono.TestSettings;
import com.flaute.photosono.config.PhotosonoProperties;
import com.flaute.photosono.media.MediaInspector;
import com.flaute.photosono.process.FileProcessor.Outcome;
import com.flaute.photosono.process.FileProcessor.Result;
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
    private Path run;

    @BeforeEach
    void setUp() {
        use(TestSettings.under(temp));
    }

    private void use(PhotosonoProperties settings) {
        properties = settings;
        processor = new FileProcessor(properties, new MediaInspector());
        input = properties.inputDir();
        run = properties.failuresDir().resolve("2026-12-30_10-00-00");
    }

    private Result process(Path file) {
        return processor.process(file, input.relativize(file), run);
    }

    @Test
    void newPhotoIsMovedToOriginalsWithNormalizedExtension() throws IOException {
        Path photo = TestImages.jpeg(input.resolve("holiday/IMG_0001.JPEG"), 400, 300);
        byte[] content = Files.readAllBytes(photo);
        String hash = Sha256.of(photo);

        assertThat(process(photo)).isEqualTo(new Result(Outcome.STORED, null, false));
        assertThat(ShardedStore.shardDir(properties.originalsDir(), hash).resolve(hash + ".jpg")).hasBinaryContent(content);
        assertThat(photo).doesNotExist();
    }

    @Test
    void duplicateIsDeletedAndNamesTheOriginal() throws IOException {
        Path first = TestImages.jpeg(input.resolve("a/IMG_0001.jpg"), 400, 300);
        Path copy = input.resolve("b/IMG_0001 copy.JPG");
        Files.createDirectories(copy.getParent());
        Files.copy(first, copy);
        String hash = Sha256.of(first);

        process(first);
        Result result = process(copy);

        assertThat(result.outcome()).isEqualTo(Outcome.DUPLICATE);
        assertThat(result.detail()).isEqualTo("deleted, same content as " + Path.of("originals",
                hash.substring(0, 1), hash.substring(1, 2), hash + ".jpg"));
        assertThat(result.leftInInput()).isFalse();
        assertThat(copy).doesNotExist();
        assertThat(run).doesNotExist();
    }

    @Test
    void duplicateIsKeptIfTheStoredCopyIsDamaged() throws IOException {
        Path first = TestImages.jpeg(input.resolve("IMG_0001.jpg"), 400, 300);
        byte[] content = Files.readAllBytes(first);
        String hash = Sha256.of(first);
        process(first);
        Path stored = ShardedStore.shardDir(properties.originalsDir(), hash).resolve(hash + ".jpg");
        byte[] damaged = content.clone();
        damaged[damaged.length / 2] ^= 0x01;  // a flipped bit on the disk
        Files.write(stored, damaged);
        Path again = Files.write(input.resolve("IMG_0001.jpg"), content);

        Result result = process(again);

        assertThat(result.outcome()).isEqualTo(Outcome.ERROR);
        assertThat(result.detail()).contains("content differs");
        assertThat(run.resolve("error/IMG_0001.jpg")).hasBinaryContent(content);
    }

    @Test
    void wronglyNamedPhotoGetsTheExtensionOfItsContent() throws IOException {
        Path png = TestImages.write(input.resolve("screenshot.jpg"), "png", 400, 300, 1);
        String hash = Sha256.of(png);

        assertThat(process(png).outcome()).isEqualTo(Outcome.STORED);
        assertThat(ShardedStore.find(properties.originalsDir(), hash)).get().asString().endsWith(".png");
    }

    @Test
    void smallPhotoGoesToInvalidSize() throws IOException {
        Path icon = TestImages.write(input.resolve("icons/icon.png"), "png", 50, 40, 1);

        Result result = process(icon);

        assertThat(result.outcome()).isEqualTo(Outcome.INVALID_SIZE);
        assertThat(result.detail()).isEqualTo("too small: 50x40, minimum 100x100");
        assertThat(run.resolve("invalid-size/icons/icon.png")).exists();
        assertThat(properties.originalsDir()).doesNotExist();
    }

    @Test
    void zeroMinimumDisablesTheSizeCheck() throws IOException {
        use(TestSettings.under(temp, 0, 0, Duration.ZERO));
        Path tiny = TestImages.write(input.resolve("tiny.png"), "png", 1, 1, 1);

        assertThat(process(tiny).outcome()).isEqualTo(Outcome.STORED);
    }

    @Test
    void cutOffPhotoGoesToCorrupted() throws IOException {
        Path photo = TestImages.jpeg(input.resolve("IMG_0002.JPG"), 400, 300);
        TestImages.truncate(photo, (int) Files.size(photo) / 2);

        assertThat(process(photo).outcome()).isEqualTo(Outcome.CORRUPTED);
        assertThat(run.resolve("corrupted/IMG_0002.JPG")).exists();
    }

    @Test
    void foreignFileGoesToUnknownTypeUnderItsOriginalName() throws IOException {
        Path pdf = Files.writeString(Files.createDirectories(input.resolve("docs")).resolve("Invoice.PDF"), "pdf?");

        assertThat(process(pdf).outcome()).isEqualTo(Outcome.UNKNOWN_TYPE);
        assertThat(run.resolve("unknown-type/docs/Invoice.PDF")).hasContent("pdf?");
    }

    @Test
    void sameNameInTheSameRunGetsANumber() throws IOException {
        Files.createDirectories(run.resolve("unknown-type"));
        Files.writeString(run.resolve("unknown-type/notes.txt"), "earlier");
        Path notes = Files.writeString(Files.createDirectories(input).resolve("notes.txt"), "text");

        process(notes);

        assertThat(run.resolve("unknown-type/notes (1).txt")).hasContent("text");
    }

    @Test
    void fileThatDisappearsIsAnErrorLeftWhereItWas() {
        Result result = process(input.resolve("gone.jpg"));

        assertThat(result.outcome()).isEqualTo(Outcome.ERROR);
        assertThat(result.leftInInput()).isTrue();
        assertThat(result.detail()).startsWith("file disappeared");
    }
}
