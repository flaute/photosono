package com.flaute.photosono.scan;

import com.flaute.photosono.process.FileProcessor.Outcome;

import java.time.Duration;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * What one scan did.
 *
 * @param startedAt  when the scan started
 * @param inputFound false if the input folder did not exist (disk not mounted?)
 * @param outcomes   files handled, by outcome
 * @param waiting    files left alone because they changed recently (may still be copying)
 * @param junk       system files (._*, .DS_Store, Thumbs.db …) moved to processed unhandled
 * @param problems   files that were rejected or failed, with the reason
 * @param completed  false if the scan was stopped before reaching the end
 */
public record ScanReport(ZonedDateTime startedAt, boolean inputFound, Map<Outcome, Integer> outcomes, int waiting,
                         int junk, List<Problem> problems, boolean completed, Duration duration) {

    /** A file that was not stored as a new original or duplicate. {@code file} is relative to the input. */
    public record Problem(String file, Outcome outcome, String reason) {
    }

    public ScanReport {
        outcomes = Map.copyOf(outcomes);
        problems = List.copyOf(problems);
    }

    public static ScanReport inputMissing(ZonedDateTime startedAt) {
        return new ScanReport(startedAt, false, Map.of(), 0, 0, List.of(), false, Duration.ZERO);
    }

    public int count(Outcome outcome) {
        return outcomes.getOrDefault(outcome, 0);
    }

    /** Files handled (any outcome, including errors); excludes waiting and junk files. */
    public int total() {
        return outcomes.values().stream().mapToInt(Integer::intValue).sum();
    }

    /** A duration as people write it: 1h, 30m, 1h30m, 4.2s. */
    public static String format(Duration duration) {
        if (duration.toMinutes() == 0) {
            return String.format(Locale.ROOT, "%.1fs", duration.toMillis() / 1000.0);
        }
        return duration.toString().substring(2).toLowerCase(Locale.ROOT);
    }
}
