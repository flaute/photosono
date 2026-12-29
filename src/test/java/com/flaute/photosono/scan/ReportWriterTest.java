package com.flaute.photosono.scan;

import com.flaute.photosono.TestSettings;
import com.flaute.photosono.config.PhotosonoProperties;
import com.flaute.photosono.process.FileProcessor.Outcome;
import com.flaute.photosono.scan.ScanReport.Problem;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;

class ReportWriterTest {

    private static final ZonedDateTime TIME = ZonedDateTime.of(2026, 12, 29, 17, 0, 0, 0, ZoneId.of("Europe/Berlin"));

    @TempDir
    Path temp;

    private PhotosonoProperties properties() {
        return TestSettings.under(temp);
    }

    @Test
    void oneLinePerScanPlusOneLinePerProblem() {
        ScanReport report = new ScanReport(TIME, true,
                Map.of(Outcome.STORED, 9, Outcome.ALREADY_STORED, 2, Outcome.CORRUPTED, 1), 3, 1,
                List.of(new Problem("holiday/IMG_3.JPG", Outcome.CORRUPTED, "JPEG is cut off")), true,
                Duration.ofMillis(4200));

        assertThat(new ReportWriter(properties()).format(report)).containsExactly(
                "2026-12-29 17:00  12 files: 9 new, 2 duplicates, 0 unknown type, 1 corrupted, 0 too small, 0 errors; "
                        + "3 still being copied, handled next scan; 1 system file (.DS_Store etc.) moved to processed (4.2s)",
                "    corrupted     holiday/IMG_3.JPG: JPEG is cut off");
    }

    @Test
    void emptyScanStillWritesALine() {
        ScanReport report = new ScanReport(TIME, true, Map.of(), 0, 0, List.of(), true, Duration.ofMillis(10));

        assertThat(new ReportWriter(properties()).format(report)).containsExactly(
                "2026-12-29 17:00  0 files: 0 new, 0 duplicates, 0 unknown type, 0 corrupted, 0 too small, 0 errors (0.0s)");
    }

    @Test
    void singularForOne() {
        ScanReport report = new ScanReport(TIME, true, Map.of(Outcome.ALREADY_STORED, 1, Outcome.ERROR, 1), 0, 0,
                List.of(), true, Duration.ZERO);

        assertThat(new ReportWriter(properties()).format(report).getFirst())
                .contains("2 files: 0 new, 1 duplicate, ").contains(", 1 error (");
    }

    @Test
    void missingInputIsReported() {
        assertThat(new ReportWriter(properties()).format(ScanReport.inputMissing(TIME)))
                .singleElement().asString().contains("not found - is the disk mounted?");
    }

    @Test
    void longProblemListsAreCut() {
        List<Problem> problems = IntStream.range(0, 25)
                .mapToObj(i -> new Problem("f" + i + ".txt", Outcome.UNKNOWN_TYPE, "not a photo or video")).toList();
        ScanReport report = new ScanReport(TIME, true, Map.of(Outcome.UNKNOWN_TYPE, 25), 0, 0, problems, true,
                Duration.ZERO);

        List<String> lines = new ReportWriter(properties()).format(report);

        assertThat(lines).hasSize(1 + ReportWriter.MAX_PROBLEMS_PER_SCAN + 1);
        assertThat(lines.getLast()).isEqualTo("    ... and 5 more (see docker logs)");
    }

    @Test
    void appendsToTheReportFile() throws IOException {
        ReportWriter writer = new ReportWriter(properties());
        ScanReport report = new ScanReport(TIME, true, Map.of(Outcome.STORED, 1), 0, 0, List.of(), true,
                Duration.ZERO);

        writer.write(report);
        writer.write(report);

        assertThat(Files.readAllLines(properties().reportFile())).hasSize(2);
    }

    @Test
    void keepsOnlyTheNewestLinesStartingAtAScan() {
        List<String> lines = new ArrayList<>();
        lines.add("old scan");
        for (int i = 0; i < ReportWriter.MAX_LINES; i++) {
            lines.add(i % 4 == 0 ? "scan " + i : "    problem " + i);
        }

        List<String> kept = ReportWriter.keepNewest(lines);

        assertThat(kept.size()).isLessThanOrEqualTo(ReportWriter.MAX_LINES);
        assertThat(kept.getFirst()).startsWith("scan ");
        assertThat(kept.getLast()).isEqualTo(lines.getLast());
    }
}
