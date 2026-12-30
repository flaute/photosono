package com.flaute.photosono.scan;

import com.flaute.photosono.TestImages;
import com.flaute.photosono.TestSettings;
import com.flaute.photosono.config.PhotosonoProperties;
import com.flaute.photosono.media.MediaInspector;
import com.flaute.photosono.process.FileProcessor;
import com.flaute.photosono.process.FileProcessor.Outcome;
import com.flaute.photosono.scan.ScanReport.Failure;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.time.Duration;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeFalse;

class InputScannerTest {

    @TempDir
    Path temp;

    private PhotosonoProperties properties;
    private Path input;

    private static long filesIn(Path dir) throws IOException {
        if (!Files.exists(dir)) {
            return 0;
        }
        try (Stream<Path> files = Files.walk(dir)) {
            return files.filter(Files::isRegularFile).count();
        }
    }

    @BeforeEach
    void setUp() throws IOException {
        use(TestSettings.under(temp));
        Files.createDirectories(input);
    }

    private void use(PhotosonoProperties settings) {
        properties = settings;
        input = settings.inputDir();
    }

    private InputScanner scanner() {
        return new InputScanner(properties, new FileProcessor(properties, new MediaInspector()));
    }

    private Path runFolder(ScanReport report) {
        return properties.failuresDir().resolve(report.runName());
    }

    @Test
    void everyFileEndsUpInOriginalsOrInTheRunsFailureFolder() throws IOException {
        TestImages.write(input.resolve("2019/a.jpg"), "jpg", 400, 300, 1);
        TestImages.write(input.resolve("2019/b.png"), "png", 400, 300, 2);
        Files.copy(input.resolve("2019/a.jpg"), input.resolve("a duplicate.JPG"));
        TestImages.write(input.resolve("deep/er/small.gif"), "gif", 20, 20, 3);
        Files.writeString(input.resolve("deep/notes.txt"), "text");
        Files.writeString(input.resolve("deep/broken.jpg"), "not a photo");
        Files.writeString(input.resolve("deep/.DS_Store"), "finder");

        ScanReport report = scanner().scan();

        assertThat(report.completed()).isTrue();
        assertThat(report.count(Outcome.STORED)).isEqualTo(2);
        assertThat(report.failures()).extracting(Failure::outcome).containsExactlyInAnyOrder(Outcome.DUPLICATE,
                Outcome.INVALID_SIZE, Outcome.UNKNOWN_TYPE, Outcome.CORRUPTED, Outcome.SYSTEM_FILE);

        Path run = runFolder(report);
        assertThat(run.resolve("duplicate")).doesNotExist();  // duplicates are deleted
        assertThat(run.resolve("invalid-size/deep/er/small.gif")).exists();
        assertThat(run.resolve("unknown-type/deep/notes.txt")).exists();
        assertThat(run.resolve("corrupted/deep/broken.jpg")).exists();
        assertThat(run.resolve("system-file/deep/.DS_Store")).exists();
        assertThat(filesIn(properties.originalsDir())).isEqualTo(2);
        assertThat(filesIn(input)).isZero();
    }

    @Test
    void runWithoutFailuresCreatesNoFailureFolder() throws IOException {
        TestImages.write(input.resolve("a.jpg"), "jpg", 400, 300, 1);

        ScanReport report = scanner().scan();

        assertThat(report.failures()).isEmpty();
        assertThat(properties.failuresDir()).doesNotExist();
    }

    @Test
    void sameFileCopiedInLaterIsADuplicate() throws IOException {
        Path photo = TestImages.write(input.resolve("a.jpg"), "jpg", 400, 300, 1);
        Path keep = Files.copy(photo, temp.resolve("keep.jpg"));
        InputScanner scanner = scanner();
        scanner.scan();

        Files.copy(keep, photo);
        ScanReport again = scanner.scan();

        assertThat(again.failures()).singleElement().extracting(Failure::outcome).isEqualTo(Outcome.DUPLICATE);
    }

    @Test
    void emptyFoldersStayInTheInputForACopyThatMayNeedThem() throws IOException {
        TestImages.write(input.resolve("2019/summer/a.jpg"), "jpg", 400, 300, 1);
        Path createdByACopy = Files.createDirectories(input.resolve("2020"));  // rsync creates all folders first
        InputScanner scanner = scanner();

        assertThat(scanner.scan().count(Outcome.STORED)).isEqualTo(1);
        scanner.scan();

        assertThat(input.resolve("2019/summer")).isEmptyDirectory();
        assertThat(createdByACopy).isEmptyDirectory();
    }

    @Test
    void filesStillBeingCopiedAreLeftForTheNextRun() throws IOException {
        use(TestSettings.under(temp, 100, 100, Duration.ofMinutes(10)));
        Path fresh = TestImages.write(input.resolve("just-copied.jpg"), "jpg", 400, 300, 1);

        ScanReport report = scanner().scan();

        assertThat(report.waiting()).isEqualTo(1);
        assertThat(report.failures()).isEmpty();
        assertThat(fresh).exists();
    }

    @Test
    void nothingIsTouchedWhileACopyIsStillRunningElsewhereInTheInput() throws Exception {
        use(TestSettings.under(temp, 100, 100, Duration.ofSeconds(2)));
        Path done = TestImages.write(input.resolve("2019/done.jpg"), "jpg", 400, 300, 1);
        Thread.sleep(2500);  // done.jpg is now settled on its own
        Path justCreated = Files.createDirectories(input.resolve("2020"));  // like rsync, still copying

        ScanReport report = scanner().scan();

        assertThat(report.count(Outcome.STORED)).isZero();
        assertThat(report.waiting()).isEqualTo(1);
        assertThat(done).exists();
        assertThat(justCreated).exists();
        assertThat(properties.originalsDir()).doesNotExist();
    }

    @Test
    void filesInNasThumbnailFoldersAreSystemFiles() throws IOException {
        TestImages.write(input.resolve("@eaDir/real.jpg/SYNOPHOTO_THUMB_XL.jpg"), "jpg", 400, 300, 2);

        ScanReport report = scanner().scan();

        assertThat(report.count(Outcome.SYSTEM_FILE)).isEqualTo(1);
        assertThat(runFolder(report).resolve("system-file/@eaDir/real.jpg/SYNOPHOTO_THUMB_XL.jpg")).exists();
    }

    @Test
    void doesNotScanOutputFoldersInsideTheInput() throws IOException {
        use(TestSettings.under(temp.resolve("input")));  // everything inside the input
        TestImages.write(input.resolve("a.jpg"), "jpg", 400, 300, 1);
        Files.writeString(input.resolve("notes.txt"), "text");
        InputScanner scanner = scanner();

        assertThat(scanner.scan().count(Outcome.STORED)).isEqualTo(1);
        ScanReport second = scanner.scan();

        assertThat(second.count(Outcome.STORED)).isZero();
        assertThat(second.failures()).isEmpty();
    }

    @Test
    void unreadableFolderStaysInTheInputAndIsReported() throws IOException {
        assumeFalse("root".equals(System.getProperty("user.name")), "root can read everything");
        TestImages.write(input.resolve("a/1.jpg"), "jpg", 400, 300, 1);
        Path locked = Files.createDirectories(input.resolve("b"));
        TestImages.write(locked.resolve("2.jpg"), "jpg", 400, 300, 2);
        TestImages.write(input.resolve("c/3.jpg"), "jpg", 400, 300, 3);
        Files.setPosixFilePermissions(locked, PosixFilePermissions.fromString("---------"));
        try {
            ScanReport report = scanner().scan();

            assertThat(report.count(Outcome.STORED)).isEqualTo(2);
            assertThat(report.failures()).containsExactly(
                    new Failure("b", Outcome.ERROR, "permission denied, left in input", true));
            assertThat(report.completed()).isTrue();
        } finally {
            Files.setPosixFilePermissions(locked, PosixFilePermissions.fromString("rwx------"));
        }
    }

    @Test
    void unreadableFileIsMovedToErrors() throws IOException {
        assumeFalse("root".equals(System.getProperty("user.name")), "root can read everything");
        Path locked = TestImages.write(input.resolve("locked.jpg"), "jpg", 400, 300, 2);
        Files.setPosixFilePermissions(locked, PosixFilePermissions.fromString("---------"));

        ScanReport report = scanner().scan();

        assertThat(report.failures()).containsExactly(
                new Failure("locked.jpg", Outcome.ERROR, "permission denied", false));
        Path moved = runFolder(report).resolve("error/locked.jpg");
        assertThat(moved).exists();
        Files.setPosixFilePermissions(moved, PosixFilePermissions.fromString("rw-------"));
    }

    @Test
    void missingInputFolderIsReportedNotCreated() throws IOException {
        Files.delete(input);

        ScanReport report = scanner().scan();

        assertThat(report.inputFound()).isFalse();
        assertThat(input).doesNotExist();
    }
}
