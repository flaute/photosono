package com.flaute.photosono.scan;

import com.flaute.photosono.process.FileProcessor.Outcome;

import java.time.Duration;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * What one run did.
 *
 * @param startedAt  when the run started; also names its failures folder and failures report
 * @param inputFound false if the input folder did not exist (disk not mounted?)
 * @param outcomes   files handled, by outcome
 * @param waiting    files left alone because they changed recently (may still be copying)
 * @param failures   every file that did not go to originals
 * @param completed  false if the run was stopped before reaching the end
 */
public record ScanReport(ZonedDateTime startedAt, boolean inputFound, Map<Outcome, Integer> outcomes, int waiting,
                         List<Failure> failures, boolean completed, Duration duration) {

    private static final DateTimeFormatter RUN_NAME = DateTimeFormatter.ofPattern("yyyy-MM-dd_HH-mm-ss");

    public ScanReport {
        outcomes = Map.copyOf(outcomes);
        failures = List.copyOf(failures);
    }

    public static ScanReport inputMissing(ZonedDateTime startedAt) {
        return new ScanReport(startedAt, false, Map.of(), 0, List.of(), false, Duration.ZERO);
    }

    /**
     * "2026-12-30_10-00-00": sorts by time, and has no characters that FAT/NTFS disks refuse.
     */
    public static String runName(ZonedDateTime startedAt) {
        return RUN_NAME.format(startedAt);
    }

    /**
     * A duration as people write it: 1h, 30m, 1h30m, 4.2s.
     */
    public static String format(Duration duration) {
        if (duration.toMinutes() == 0) {
            return String.format(Locale.ROOT, "%.1fs", duration.toMillis() / 1000.0);
        }
        return duration.toString().substring(2).toLowerCase(Locale.ROOT);
    }

    public String runName() {
        return runName(startedAt);
    }

    public int count(Outcome outcome) {
        return outcomes.getOrDefault(outcome, 0);
    }

    /**
     * A file that did not go to originals.
     *
     * @param file        path relative to the input folder
     * @param leftInInput true if it could not be moved to failures either
     */
    public record Failure(String file, Outcome outcome, String reason, boolean leftInInput) {
    }
}
