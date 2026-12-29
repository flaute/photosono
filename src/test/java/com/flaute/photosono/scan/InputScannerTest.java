package com.flaute.photosono.scan;

import com.flaute.photosono.TestImages;
import com.flaute.photosono.TestSettings;
import com.flaute.photosono.config.PhotosonoProperties;
import com.flaute.photosono.media.MediaInspector;
import com.flaute.photosono.process.FileProcessor;
import com.flaute.photosono.process.FileProcessor.Outcome;
import com.flaute.photosono.scan.ScanReport.Problem;
import org.junit.jupiter.api.BeforeEach;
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

    private PhotosonoProperties properties;
    private Path input;
    private Path processed;

    @BeforeEach
    void setUp() throws IOException {
        useSettings(TestSettings.under(temp));
        Files.createDirectories(input);
    }

    private void useSettings(PhotosonoProperties settings) {
        properties = settings;
        input = settings.inputDir();
        processed = settings.processedDir();
    }

    private InputScanner scanner() {
        return new InputScanner(properties, new FileProcessor(properties, new MediaInspector()));
    }

    @Test
    void sortsEveryFileAndMovesItToProcessed() throws IOException {
        TestImages.write(input.resolve("2019/a.jpg"), "jpg", 400, 300, 1);
        TestImages.write(input.resolve("2019/b.png"), "png", 400, 300, 2);
        Files.copy(input.resolve("2019/a.jpg"), input.resolve("a duplicate.JPG"));
        TestImages.write(input.resolve("deep/er/small.gif"), "gif", 20, 20, 3);
        Files.writeString(input.resolve("deep/notes.txt"), "text");
        Files.writeString(input.resolve("deep/broken.jpg"), "not a photo");

        ScanReport report = scanner().scan();

        assertThat(report.completed()).isTrue();
        assertThat(report.total()).isEqualTo(6);
        assertThat(report.count(Outcome.STORED)).isEqualTo(2);
        assertThat(report.count(Outcome.ALREADY_STORED)).isEqualTo(1);
        assertThat(report.count(Outcome.INVALID_SIZE)).isEqualTo(1);
        assertThat(report.count(Outcome.UNKNOWN_TYPE)).isEqualTo(1);
        assertThat(report.count(Outcome.CORRUPTED)).isEqualTo(1);
        assertThat(report.problems()).extracting(Problem::file)
                .containsExactlyInAnyOrder(Path.of("deep/er/small.gif").toString(), Path.of("deep/notes.txt").toString(),
                        Path.of("deep/broken.jpg").toString());

        // every input file now sits in processed under its old name and folder
        assertThat(processed.resolve("2019/a.jpg")).exists();
        assertThat(processed.resolve("a duplicate.JPG")).exists();
        assertThat(processed.resolve("deep/er/small.gif")).exists();
        try (var left = Files.walk(input)) {
            assertThat(left.filter(Files::isRegularFile)).isEmpty();
        }
    }

    @Test
    void emptiedFoldersAreRemovedOnALaterScan() throws IOException {
        TestImages.write(input.resolve("2019/summer/a.jpg"), "jpg", 400, 300, 1);
        InputScanner scanner = scanner();

        scanner.scan();
        scanner.scan();
        scanner.scan();

        assertThat(input).exists().isEmptyDirectory();
    }

    @Test
    void sameFileCopiedInAgainIsADuplicateAndGetsAFreeName() throws IOException {
        Path photo = TestImages.write(input.resolve("a.jpg"), "jpg", 400, 300, 1);
        Path keep = Files.copy(photo, temp.resolve("keep.jpg"));
        InputScanner scanner = scanner();
        scanner.scan();

        assertThat(scanner.scan().total()).isZero();

        Files.copy(keep, photo);
        ScanReport again = scanner.scan();

        assertThat(again.count(Outcome.ALREADY_STORED)).isEqualTo(1);
        assertThat(processed.resolve("a.jpg")).exists();
        assertThat(processed.resolve("a (1).jpg")).exists();
    }

    @Test
    void filesStillBeingCopiedAreLeftForTheNextScan() throws IOException {
        useSettings(TestSettings.under(temp, 100, 100, Duration.ofMinutes(10)));
        Path fresh = TestImages.write(input.resolve("just-copied.jpg"), "jpg", 400, 300, 1);

        ScanReport report = scanner().scan();

        assertThat(report.waiting()).isEqualTo(1);
        assertThat(report.total()).isZero();
        assertThat(fresh).exists();
        assertThat(properties.originalsDir()).doesNotExist();
    }

    @Test
    void junkIsMovedAwayButNotStored() throws IOException {
        TestImages.write(input.resolve("real.jpg"), "jpg", 400, 300, 1);
        Files.writeString(input.resolve("._real.jpg"), "macOS resource fork");
        Files.writeString(input.resolve(".DS_Store"), "finder");
        Files.writeString(input.resolve("Thumbs.db"), "windows");
        Path thumbnail = TestImages.write(input.resolve("@eaDir/real.jpg/SYNOPHOTO_THUMB_XL.jpg"), "jpg", 400, 300, 2);

        ScanReport report = scanner().scan();

        assertThat(report.total()).isEqualTo(1);
        assertThat(report.count(Outcome.STORED)).isEqualTo(1);
        assertThat(report.junk()).isEqualTo(3);
        assertThat(processed.resolve("._real.jpg")).exists();
        assertThat(thumbnail).exists();  // NAS thumbnail folders are left alone
    }

    @Test
    void doesNotScanOutputFoldersInsideTheInput() throws IOException {
        useSettings(TestSettings.under(temp.resolve("input")));  // everything inside the input
        TestImages.write(input.resolve("a.jpg"), "jpg", 400, 300, 1);
        InputScanner scanner = scanner();

        assertThat(scanner.scan().total()).isEqualTo(1);
        assertThat(scanner.scan().total()).isZero();
    }

    @Test
    void failedFilesStayInTheInputAndAreReported() throws IOException {
        assumeFalse("root".equals(System.getProperty("user.name")), "root can read everything");
        TestImages.write(input.resolve("ok.jpg"), "jpg", 400, 300, 1);
        Path locked = TestImages.write(input.resolve("locked.jpg"), "jpg", 400, 300, 2);
        Files.setPosixFilePermissions(locked, PosixFilePermissions.fromString("---------"));
        try {
            ScanReport report = scanner().scan();

            assertThat(report.count(Outcome.STORED)).isEqualTo(1);
            assertThat(report.problems()).containsExactly(new Problem("locked.jpg", Outcome.ERROR, "permission denied"));
            assertThat(locked).exists();
        } finally {
            Files.setPosixFilePermissions(locked, PosixFilePermissions.fromString("rw-------"));
        }
    }

    @Test
    void unreadableFolderDoesNotStopTheScan() throws IOException {
        assumeFalse("root".equals(System.getProperty("user.name")), "root can read everything");
        TestImages.write(input.resolve("a/1.jpg"), "jpg", 400, 300, 1);
        Path locked = Files.createDirectories(input.resolve("b"));
        TestImages.write(locked.resolve("2.jpg"), "jpg", 400, 300, 2);
        TestImages.write(input.resolve("c/3.jpg"), "jpg", 400, 300, 3);
        Files.setPosixFilePermissions(locked, PosixFilePermissions.fromString("---------"));
        try {
            ScanReport report = scanner().scan();

            assertThat(report.count(Outcome.STORED)).isEqualTo(2);
            assertThat(report.count(Outcome.ERROR)).isEqualTo(1);
            assertThat(report.completed()).isTrue();
        } finally {
            Files.setPosixFilePermissions(locked, PosixFilePermissions.fromString("rwx------"));
        }
    }

    @Test
    void missingInputFolderIsReportedNotThrown() throws IOException {
        Files.delete(input);

        ScanReport report = scanner().scan();

        assertThat(report.inputFound()).isFalse();
        assertThat(input).doesNotExist();  // not created: the disk may simply not be mounted
    }

    @Test
    void freeNameCountsUp() throws IOException {
        Path a = Files.writeString(temp.resolve("a.jpg"), "1");
        Files.writeString(temp.resolve("a (1).jpg"), "2");

        assertThat(InputScanner.freeName(a)).isEqualTo(temp.resolve("a (2).jpg"));
        assertThat(InputScanner.freeName(temp.resolve("README"))).isEqualTo(temp.resolve("README"));
    }
}
