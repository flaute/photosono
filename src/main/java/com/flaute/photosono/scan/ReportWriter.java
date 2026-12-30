package com.flaute.photosono.scan;

import com.flaute.photosono.config.PhotosonoProperties;
import com.flaute.photosono.process.FileProcessor.Outcome;
import com.flaute.photosono.scan.ScanReport.Failure;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Writes the reports of a run into the reports folder:
 * <ul>
 *     <li>{@code photosono-report.txt}: one line per run with the counts (newest {@value #MAX_LINES} kept)</li>
 *     <li>{@code <run>-failures.txt}: every file of that run that did not go to originals, with the reason</li>
 * </ul>
 */
@Component
public class ReportWriter {

    static final String SUMMARY_FILE = "photosono-report.txt";
    static final int MAX_LINES = 1000;

    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private final PhotosonoProperties properties;

    public ReportWriter(PhotosonoProperties properties) {
        this.properties = properties;
    }

    private static String plural(int count, String word) {
        return count + " " + word + (count == 1 ? "" : "s");
    }

    private static void writeAtomically(Path file, List<String> lines) throws IOException {
        Path temp = file.resolveSibling("." + file.getFileName() + ".tmp");
        Files.write(temp, lines, StandardCharsets.UTF_8);
        Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING);
    }

    /**
     * Writes the reports; does nothing if the input folder was missing (the disk is probably not mounted).
     */
    public void write(ScanReport report) throws IOException {
        if (!report.inputFound()) {
            return;
        }
        Path dir = properties.reportsDir();
        Files.createDirectories(dir);

        Optional<String> failuresFile = Optional.empty();
        if (!report.failures().isEmpty()) {
            String name = report.runName() + "-failures.txt";
            writeAtomically(dir.resolve(name), failuresList(report));
            failuresFile = Optional.of(name);
        }

        Path summary = dir.resolve(SUMMARY_FILE);
        List<String> lines = new ArrayList<>();
        if (Files.exists(summary)) {
            lines.addAll(Files.readAllLines(summary, StandardCharsets.UTF_8));
        }
        lines.add(summaryLine(report, failuresFile));
        writeAtomically(summary, lines.subList(Math.max(0, lines.size() - MAX_LINES), lines.size()));
    }

    String summaryLine(ScanReport r, Optional<String> failuresFile) {
        int failures = r.failures().size();
        StringBuilder line = new StringBuilder(TIME.format(r.startedAt())).append("  ")
                .append(r.count(Outcome.STORED)).append(" to originals, ")
                .append(plural(failures, "failure"));
        if (failures > 0) {
            line.append(": ")
                    .append(plural(r.count(Outcome.DUPLICATE), "duplicate")).append(", ")
                    .append(r.count(Outcome.UNKNOWN_TYPE)).append(" unknown type, ")
                    .append(r.count(Outcome.CORRUPTED)).append(" corrupted, ")
                    .append(r.count(Outcome.INVALID_SIZE)).append(" too small, ")
                    .append(plural(r.count(Outcome.SYSTEM_FILE), "system file")).append(", ")
                    .append(plural(r.count(Outcome.ERROR), "error"));
            failuresFile.ifPresent(name -> line.append(" -> ").append(name));
        }
        if (r.waiting() > 0) {
            line.append("; ").append(r.waiting()).append(" still being copied, handled next run");
        }
        line.append(" (").append(ScanReport.format(r.duration()));
        line.append(r.completed() ? ")" : ", stopped early)");
        return line.toString();
    }

    List<String> failuresList(ScanReport r) {
        List<String> lines = new ArrayList<>();
        lines.add("photosono run " + TIME.format(r.startedAt()) + ": " + plural(r.failures().size(), "failure"));
        lines.add("Moved to " + properties.failuresDir().getFileName() + "/" + r.runName()
                + "/<category>/<path below>, except duplicates (deleted) and where it says \"left in input\".");
        lines.add("");
        for (Failure f : r.failures()) {
            lines.add(String.format("%-13s %s  -  %s", f.outcome().folder(), f.file(), f.reason()));
        }
        return lines;
    }
}
