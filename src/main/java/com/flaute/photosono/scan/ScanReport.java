package com.flaute.photosono.scan;

import com.flaute.photosono.process.FileProcessor.Outcome;

import java.time.Duration;
import java.util.EnumMap;
import java.util.Locale;
import java.util.Map;

/**
 * Counts for one scan.
 *
 * @param outcomes      files processed, by outcome
 * @param ignored       junk files skipped (._*, .DS_Store, Thumbs.db, …)
 * @param unreadable    files or folders that could not even be listed or opened
 * @param completed     false if the scan was stopped before reaching the end
 */
public record ScanReport(Map<Outcome, Integer> outcomes, int ignored, int unreadable, boolean completed,
                         Duration duration) {

    public ScanReport {
        outcomes = Map.copyOf(outcomes);
    }

    public static ScanReport notStarted() {
        return new ScanReport(new EnumMap<>(Outcome.class), 0, 0, false, Duration.ZERO);
    }

    public int count(Outcome outcome) {
        return outcomes.getOrDefault(outcome, 0);
    }

    /** A duration as people write it: 1h, 30m, 1h30m, 4.2s. */
    public static String format(Duration duration) {
        if (duration.toMinutes() == 0) {
            return String.format(Locale.ROOT, "%.1fs", duration.toMillis() / 1000.0);
        }
        return duration.toString().substring(2).toLowerCase(Locale.ROOT);
    }

    public int total() {
        return outcomes.values().stream().mapToInt(Integer::intValue).sum();
    }
}
