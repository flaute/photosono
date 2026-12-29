package com.flaute.photosono.scan;

import com.flaute.photosono.config.PhotosonoProperties;
import com.flaute.photosono.process.FileProcessor.Outcome;
import com.flaute.photosono.scan.ScanReport.Problem;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

/**
 * Appends a short block per scan to the report file:
 * <pre>
 * 2026-12-29 17:00  12 files: 9 new, 2 duplicates, 0 unknown type, 1 corrupted, 0 too small, 0 errors (4.2s)
 *     corrupted     holiday/IMG_0003.JPG: JPEG is cut off (no end-of-image marker)
 * </pre>
 * Only the newest {@value #MAX_LINES} lines are kept.
 */
@Component
public class ReportWriter {

    static final int MAX_LINES = 1000;
    static final int MAX_PROBLEMS_PER_SCAN = 20;

    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");

    private final PhotosonoProperties properties;

    public ReportWriter(PhotosonoProperties properties) {
        this.properties = properties;
    }

    public void write(ScanReport report) throws IOException {
        Path file = properties.reportFile().toAbsolutePath();
        List<String> lines = new ArrayList<>();
        if (Files.exists(file)) {
            lines.addAll(Files.readAllLines(file, StandardCharsets.UTF_8));
        }
        lines.addAll(format(report));
        List<String> kept = keepNewest(lines);

        Files.createDirectories(file.getParent());
        Path temp = file.resolveSibling("." + file.getFileName() + ".tmp");
        Files.write(temp, kept, StandardCharsets.UTF_8);
        Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING);
    }

    List<String> format(ScanReport r) {
        String time = TIME.format(r.startedAt());
        if (!r.inputFound()) {
            return List.of(time + "  input folder " + properties.inputDir() + " not found - is the disk mounted?");
        }

        StringBuilder head = new StringBuilder(time).append("  ")
                .append(r.total()).append(r.total() == 1 ? " file: " : " files: ")
                .append(r.count(Outcome.STORED)).append(" new, ")
                .append(plural(r.count(Outcome.ALREADY_STORED), "duplicate")).append(", ")
                .append(r.count(Outcome.UNKNOWN_TYPE)).append(" unknown type, ")
                .append(r.count(Outcome.CORRUPTED)).append(" corrupted, ")
                .append(r.count(Outcome.INVALID_SIZE)).append(" too small, ")
                .append(plural(r.count(Outcome.ERROR), "error"));
        if (r.waiting() > 0) {
            head.append("; ").append(r.waiting()).append(" still being copied, handled next scan");
        }
        if (r.junk() > 0) {
            head.append("; ").append(plural(r.junk(), "system file")).append(" (.DS_Store etc.) moved to processed");
        }
        head.append(" (").append(ScanReport.format(r.duration()));
        head.append(r.completed() ? ")" : ", stopped early)");

        List<String> lines = new ArrayList<>();
        lines.add(head.toString());
        List<Problem> problems = r.problems();
        for (Problem p : problems.subList(0, Math.min(problems.size(), MAX_PROBLEMS_PER_SCAN))) {
            lines.add(String.format("    %-13s %s: %s", label(p.outcome()), p.file(), p.reason()));
        }
        if (problems.size() > MAX_PROBLEMS_PER_SCAN) {
            lines.add("    ... and " + (problems.size() - MAX_PROBLEMS_PER_SCAN) + " more (see docker logs)");
        }
        return lines;
    }

    private static String plural(int count, String word) {
        return count + " " + word + (count == 1 ? "" : "s");
    }

    private static String label(Outcome outcome) {
        return switch (outcome) {
            case UNKNOWN_TYPE -> "unknown type";
            case CORRUPTED -> "corrupted";
            case INVALID_SIZE -> "too small";
            case ERROR -> "error";
            case STORED -> "new";
            case ALREADY_STORED -> "duplicate";
        };
    }

    /** The last MAX_LINES lines, starting at a scan's first line rather than in the middle of its list. */
    static List<String> keepNewest(List<String> lines) {
        int from = Math.max(0, lines.size() - MAX_LINES);
        while (from > 0 && from < lines.size() && lines.get(from).startsWith(" ")) {
            from++;
        }
        return lines.subList(from, lines.size());
    }
}
