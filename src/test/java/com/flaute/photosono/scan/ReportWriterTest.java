package com.flaute.photosono.scan;

import com.flaute.photosono.TestSettings;
import com.flaute.photosono.config.PhotosonoProperties;
import com.flaute.photosono.process.FileProcessor.Outcome;
import com.flaute.photosono.scan.ScanReport.Failure;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;

class ReportWriterTest {

    private static final ZonedDateTime TIME = ZonedDateTime.of(2026, 12, 30, 10, 0, 5, 0, ZoneId.of("Europe/Berlin"));
    private static final List<Failure> FAILURES = List.of(
            new Failure("phone/IMG_1.jpg", Outcome.DUPLICATE, "same content as originals/a/9/a9f3.jpg", false),
            new Failure("phone/IMG_2.jpg", Outcome.DUPLICATE, "same content as originals/b/1/b1c4.jpg", false),
            new Failure("cut-off.jpg", Outcome.CORRUPTED, "JPEG is cut off", false));
    @TempDir
    Path temp;

    private static ScanReport report(Map<Outcome, Integer> outcomes, int waiting, List<Failure> failures) {
        return new ScanReport(TIME, true, outcomes, waiting, failures, true, Duration.ofMillis(4200));
    }

    private PhotosonoProperties properties() {
        return TestSettings.under(temp);
    }

    @Test
    void summaryCountsOriginalsAndFailuresAndNamesTheFailuresFile() {
        ScanReport r = report(Map.of(Outcome.STORED, 45, Outcome.DUPLICATE, 2, Outcome.CORRUPTED, 1), 3, FAILURES);

        assertThat(new ReportWriter(properties()).summaryLine(r, Optional.of("2026-12-30_10-00-05-failures.txt")))
                .isEqualTo("2026-12-30 10:00:05  45 to originals, 3 failures: 2 duplicates, 0 unknown type, "
                        + "1 corrupted, 0 too small, 0 system files, 0 errors -> 2026-12-30_10-00-05-failures.txt; "
                        + "3 still being copied, handled next run (4.2s)");
    }

    @Test
    void emptyRunIsOneShortLine() {
        assertThat(new ReportWriter(properties()).summaryLine(report(Map.of(), 0, List.of()), Optional.empty()))
                .isEqualTo("2026-12-30 10:00:05  0 to originals, 0 failures (4.2s)");
    }

    @Test
    void failuresListHasEveryFileWithItsReason() {
        ScanReport r = report(Map.of(Outcome.DUPLICATE, 2, Outcome.CORRUPTED, 1), 0, FAILURES);

        assertThat(new ReportWriter(properties()).failuresList(r)).containsExactly(
                "photosono run 2026-12-30 10:00:05: 3 failures",
                "Moved to failures/2026-12-30_10-00-05/<category>/<path below>, except duplicates (deleted) and where it says \"left in input\".",
                "",
                "duplicate     phone/IMG_1.jpg  -  same content as originals/a/9/a9f3.jpg",
                "duplicate     phone/IMG_2.jpg  -  same content as originals/b/1/b1c4.jpg",
                "corrupted     cut-off.jpg  -  JPEG is cut off");
    }

    @Test
    void writesSummaryAndATimestampedFailuresFile() throws IOException {
        ReportWriter writer = new ReportWriter(properties());
        Path reports = properties().reportsDir();

        writer.write(report(Map.of(Outcome.STORED, 1), 0, List.of()));
        writer.write(report(Map.of(Outcome.DUPLICATE, 2, Outcome.CORRUPTED, 1), 0, FAILURES));

        assertThat(Files.readAllLines(reports.resolve("photosono-report.txt"))).hasSize(2)
                .last().asString().endsWith("-> 2026-12-30_10-00-05-failures.txt (4.2s)");
        assertThat(reports.resolve("2026-12-30_10-00-05-failures.txt")).exists();
        try (var files = Files.list(reports)) {
            assertThat(files).hasSize(2);
        }
    }

    @Test
    void nothingIsWrittenWhenTheInputIsMissing() throws IOException {
        new ReportWriter(properties()).write(ScanReport.inputMissing(TIME));

        assertThat(properties().reportsDir()).doesNotExist();
    }

    @Test
    void summaryKeepsTheNewestLines() throws IOException {
        Path reports = Files.createDirectories(properties().reportsDir());
        Files.write(reports.resolve("photosono-report.txt"),
                java.util.stream.IntStream.range(0, ReportWriter.MAX_LINES).mapToObj(i -> "old " + i).toList());

        new ReportWriter(properties()).write(report(Map.of(), 0, List.of()));

        List<String> lines = Files.readAllLines(reports.resolve("photosono-report.txt"));
        assertThat(lines).hasSize(ReportWriter.MAX_LINES);
        assertThat(lines.getFirst()).isEqualTo("old 1");
        assertThat(lines.getLast()).startsWith("2026-12-30 10:00:05  0 to originals");
    }
}
