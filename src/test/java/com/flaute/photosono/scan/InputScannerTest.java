package com.flaute.photosono.scan;

import com.flaute.photosono.TestImages;
import com.flaute.photosono.config.PhotosonoProperties;
import com.flaute.photosono.media.MediaInspector;
import com.flaute.photosono.process.FileProcessor;
import com.flaute.photosono.process.FileProcessor.Outcome;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeFalse;

class InputScannerTest {

    @TempDir
    Path temp;

    private InputScanner scanner(Path input, Path outputs) {
        PhotosonoProperties properties = new PhotosonoProperties(input, outputs.resolve("originals"),
                outputs.resolve("unknown-type"), outputs.resolve("corrupted"), outputs.resolve("invalid-size"),
                100, 100, Duration.ofHours(1));
        return new InputScanner(properties, new FileProcessor(properties, new MediaInspector()));
    }

    @Test
    void sortsEveryFileAndCountsOutcomes() throws IOException {
        Path input = temp.resolve("input");
        TestImages.write(input.resolve("2019/a.jpg"), "jpg", 400, 300, 1);
        TestImages.write(input.resolve("2019/b.png"), "png", 400, 300, 2);
        Files.copy(input.resolve("2019/a.jpg"), input.resolve("a duplicate.JPG"));
        TestImages.write(input.resolve("deep/er/small.gif"), "gif", 20, 20, 3);
        Files.writeString(input.resolve("deep/notes.txt"), "text");
        Files.writeString(input.resolve("deep/broken.jpg"), "not a photo");

        ScanReport report = scanner(input, temp).scan();

        assertThat(report.completed()).isTrue();
        assertThat(report.total()).isEqualTo(6);
        assertThat(report.count(Outcome.STORED)).isEqualTo(2);
        assertThat(report.count(Outcome.ALREADY_STORED)).isEqualTo(1);
        assertThat(report.count(Outcome.INVALID_SIZE)).isEqualTo(1);
        assertThat(report.count(Outcome.UNKNOWN_TYPE)).isEqualTo(1);
        assertThat(report.count(Outcome.CORRUPTED)).isEqualTo(1);
    }

    @Test
    void rescanFindsEverythingAlreadyStored() throws IOException {
        Path input = temp.resolve("input");
        TestImages.write(input.resolve("a.jpg"), "jpg", 400, 300, 1);
        Files.writeString(input.resolve("notes.txt"), "text");
        InputScanner scanner = scanner(input, temp);
        scanner.scan();

        ScanReport second = scanner.scan();

        assertThat(second.count(Outcome.ALREADY_STORED)).isEqualTo(2);
        assertThat(second.total()).isEqualTo(2);
    }

    @Test
    void skipsSystemAndNasJunk() throws IOException {
        Path input = temp.resolve("input");
        TestImages.write(input.resolve("real.jpg"), "jpg", 400, 300, 1);
        Files.writeString(input.resolve("._real.jpg"), "macOS resource fork");
        Files.writeString(input.resolve(".DS_Store"), "finder");
        Files.writeString(input.resolve("Thumbs.db"), "windows");
        TestImages.write(input.resolve("@eaDir/real.jpg/SYNOPHOTO_THUMB_XL.jpg"), "jpg", 400, 300, 2);
        TestImages.write(input.resolve(".Trashes/501/deleted.jpg"), "jpg", 400, 300, 3);

        ScanReport report = scanner(input, temp).scan();

        assertThat(report.total()).isEqualTo(1);
        assertThat(report.count(Outcome.STORED)).isEqualTo(1);
        assertThat(report.ignored()).isEqualTo(3);
    }

    @Test
    void doesNotScanOutputFoldersInsideTheInput() throws IOException {
        Path input = temp.resolve("input");
        TestImages.write(input.resolve("a.jpg"), "jpg", 400, 300, 1);
        InputScanner scanner = scanner(input, input);  // outputs live inside the input

        scanner.scan();
        ScanReport second = scanner.scan();

        assertThat(second.total()).isEqualTo(1);
    }

    @Test
    void unreadableFolderDoesNotStopTheScan() throws IOException {
        assumeFalse("root".equals(System.getProperty("user.name")), "root can read everything");
        Path input = temp.resolve("input");
        TestImages.write(input.resolve("a/1.jpg"), "jpg", 400, 300, 1);
        Path locked = Files.createDirectories(input.resolve("b"));
        TestImages.write(locked.resolve("2.jpg"), "jpg", 400, 300, 2);
        TestImages.write(input.resolve("c/3.jpg"), "jpg", 400, 300, 3);
        Files.setPosixFilePermissions(locked, PosixFilePermissions.fromString("---------"));
        try {
            ScanReport report = scanner(input, temp).scan();

            assertThat(report.count(Outcome.STORED)).isEqualTo(2);
            assertThat(report.unreadable()).isEqualTo(1);
            assertThat(report.completed()).isTrue();
        } finally {
            Files.setPosixFilePermissions(locked, PosixFilePermissions.fromString("rwx------"));
        }
    }

    @Test
    void missingInputFolderIsReportedNotThrown() {
        ScanReport report = scanner(temp.resolve("not-mounted"), temp).scan();

        assertThat(report.completed()).isFalse();
        assertThat(report.total()).isZero();
    }
}
