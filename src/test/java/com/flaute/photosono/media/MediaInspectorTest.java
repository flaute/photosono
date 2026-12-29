package com.flaute.photosono.media;

import com.flaute.photosono.TestImages;
import com.flaute.photosono.media.Inspection.Dimensions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;

class MediaInspectorTest {

    private final MediaInspector inspector = new MediaInspector();

    @TempDir
    Path temp;

    @ParameterizedTest
    @CsvSource({
            "photo.JPG,  jpg,  JPEG",
            "photo.jpeg, jpg,  JPEG",
            "photo.png,  png,  PNG",
            "photo.gif,  gif,  GIF",
            "photo.bmp,  bmp,  BMP",
            "photo.tiff, tiff, TIFF"})
    void readsFormatAndSize(String name, String imageIoFormat, MediaFormat expected) throws IOException {
        Path file = TestImages.write(temp.resolve(name), imageIoFormat, 320, 200, 1);

        assertThat(inspector.inspect(file))
                .isEqualTo(new Inspection.Valid(expected, Optional.of(new Dimensions(320, 200))));
    }

    @Test
    void contentWinsOverTheFileName() throws IOException {
        Path file = TestImages.write(temp.resolve("actually-a-png.jpg"), "png", 50, 60, 1);

        assertThat(inspector.inspect(file))
                .isEqualTo(new Inspection.Valid(MediaFormat.PNG, Optional.of(new Dimensions(50, 60))));
    }

    @Test
    void foreignFileIsUnsupported() throws IOException {
        Path text = Files.writeString(temp.resolve("notes.TXT"), "just text");
        Path noExtension = Files.writeString(temp.resolve("README"), "just text");

        assertThat(inspector.inspect(text)).isEqualTo(new Inspection.Unsupported("txt"));
        assertThat(inspector.inspect(noExtension)).isEqualTo(new Inspection.Unsupported(""));
    }

    @Test
    void garbageNamedLikeAPhotoIsCorrupted() throws IOException {
        Path file = Files.writeString(temp.resolve("broken.JPEG"), "not a jpeg");

        assertThat(inspector.inspect(file)).isInstanceOfSatisfying(Inspection.Corrupted.class,
                c -> assertThat(c.format()).isEqualTo(MediaFormat.JPEG));
    }

    @Test
    void cutOffJpegIsCorrupted() throws IOException {
        Path file = TestImages.jpeg(temp.resolve("cut.jpg"), 800, 600);
        TestImages.truncate(file, (int) Files.size(file) / 2);

        assertThat(inspector.inspect(file)).isInstanceOfSatisfying(Inspection.Corrupted.class,
                c -> assertThat(c.reason()).contains("cut off"));
    }

    @Test
    void emptyFileNamedLikeAVideoIsCorrupted() throws IOException {
        Path file = Files.createFile(temp.resolve("clip.mov"));

        assertThat(inspector.inspect(file)).isInstanceOfSatisfying(Inspection.Corrupted.class,
                c -> assertThat(c.format()).isEqualTo(MediaFormat.MOV));
    }

    @Test
    void extensionsAreNormalized() {
        assertThat(MediaFormat.byExtension("JPEG")).contains(MediaFormat.JPEG);
        assertThat(MediaFormat.JPEG.extension()).isEqualTo("jpg");
        assertThat(MediaFormat.byExtension("HEIC")).contains(MediaFormat.HEIF);
        assertThat(MediaFormat.HEIF.extension()).isEqualTo("heic");
        assertThat(MediaFormat.byExtension("tiff")).contains(MediaFormat.TIFF);
        assertThat(MediaFormat.TIFF.extension()).isEqualTo("tif");
        assertThat(MediaFormat.byExtension("3gp")).contains(MediaFormat.MP4);
        assertThat(MediaFormat.byExtension("docx")).isEmpty();
    }
}
