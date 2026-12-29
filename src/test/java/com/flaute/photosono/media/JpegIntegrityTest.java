package com.flaute.photosono.media;

import com.flaute.photosono.TestImages;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;

import static org.assertj.core.api.Assertions.assertThat;

class JpegIntegrityTest {

    @TempDir
    Path temp;

    @Test
    void completeJpegIsComplete() throws IOException {
        Path jpeg = TestImages.jpeg(temp.resolve("ok.jpg"), 640, 480);

        assertThat(JpegIntegrity.isComplete(jpeg)).isTrue();
    }

    @ParameterizedTest
    @ValueSource(doubles = {0.1, 0.5, 0.9})
    void cutOffJpegIsNotComplete(double keptFraction) throws IOException {
        Path jpeg = TestImages.jpeg(temp.resolve("cut.jpg"), 640, 480);
        TestImages.truncate(jpeg, (int) (Files.size(jpeg) * keptFraction));

        assertThat(JpegIntegrity.isComplete(jpeg)).isFalse();
    }

    @Test
    void missingOnlyTheEndMarkerIsNotComplete() throws IOException {
        Path jpeg = TestImages.jpeg(temp.resolve("cut.jpg"), 64, 64);
        TestImages.truncate(jpeg, (int) Files.size(jpeg) - 2);

        assertThat(JpegIntegrity.isComplete(jpeg)).isFalse();
    }

    @Test
    void dataAfterTheImageIsAllowed() throws IOException {
        // Motion photos (Samsung, Google) append a whole MP4 after the JPEG's end marker.
        Path jpeg = TestImages.jpeg(temp.resolve("motion.jpg"), 640, 480);
        byte[] trailer = new byte[200_000];
        trailer[0] = 0x00;
        trailer[5] = (byte) 0xFF;
        Files.write(jpeg, trailer, StandardOpenOption.APPEND);

        assertThat(JpegIntegrity.isComplete(jpeg)).isTrue();
    }

    @Test
    void otherContentIsNotAJpeg() throws IOException {
        Path png = TestImages.write(temp.resolve("x.png"), "png", 10, 10, 1);
        Path empty = Files.createFile(temp.resolve("empty.jpg"));

        assertThat(JpegIntegrity.isComplete(png)).isFalse();
        assertThat(JpegIntegrity.isComplete(empty)).isFalse();
    }
}
