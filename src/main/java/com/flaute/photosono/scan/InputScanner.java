package com.flaute.photosono.scan;

import com.flaute.photosono.config.PhotosonoProperties;
import com.flaute.photosono.process.FileProcessor;
import com.flaute.photosono.process.FileProcessor.Outcome;
import com.flaute.photosono.scan.ScanReport.Problem;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.file.DirectoryStream;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.nio.file.attribute.FileTime;
import java.time.Duration;
import java.time.Instant;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * Walks the input folder once: hands every settled file to the {@link FileProcessor}, then moves
 * it to the processed folder (keeping its name and subfolders) so the input empties out.
 * Files that fail stay in the input and are retried on the next scan.
 */
@Component
public class InputScanner {

    private static final Logger log = LoggerFactory.getLogger(InputScanner.class);

    private final PhotosonoProperties properties;
    private final FileProcessor processor;

    public InputScanner(PhotosonoProperties properties, FileProcessor processor) {
        this.properties = properties;
        this.processor = processor;
    }

    public synchronized ScanReport scan() {
        ZonedDateTime startedAt = ZonedDateTime.now();
        Path input = properties.inputDir().toAbsolutePath().normalize();
        if (!Files.isDirectory(input)) {
            log.warn("Input folder {} does not exist; is the disk mounted? Nothing scanned.", input);
            return ScanReport.inputMissing(startedAt);
        }

        log.info("Scan of {} started", input);
        long start = System.nanoTime();
        Visitor visitor = new Visitor(input, Instant.now().minus(properties.minFileAge()));
        try {
            Files.walkFileTree(input, visitor);
        } catch (IOException | RuntimeException e) {
            log.error("Scan of {} stopped early: {}", input, e.toString());
            visitor.completed = false;
        }

        ScanReport report = new ScanReport(startedAt, true, visitor.outcomes, visitor.waiting, visitor.junk,
                visitor.problems, visitor.completed, Duration.ofNanos(System.nanoTime() - start));
        logSummary(report);
        return report;
    }

    private final class Visitor extends SimpleFileVisitor<Path> {
        private final Path root;
        private final Instant settledBefore;
        private final List<Path> outputDirs;
        private final Map<Outcome, Integer> outcomes = new EnumMap<>(Outcome.class);
        private final List<Problem> problems = new ArrayList<>();
        private int waiting;
        private int junk;
        private boolean completed = true;

        Visitor(Path root, Instant settledBefore) {
            this.root = root;
            this.settledBefore = settledBefore;
            this.outputDirs = properties.outputDirs().stream().map(p -> p.toAbsolutePath().normalize()).toList();
        }

        @Override
        public FileVisitResult preVisitDirectory(Path dir, BasicFileAttributes attrs) {
            if (dir.equals(root)) {
                return FileVisitResult.CONTINUE;
            }
            if (outputDirs.contains(dir) || JunkFilter.isJunkDir(dir)) {
                log.debug("Skipping folder {}", dir);
                return FileVisitResult.SKIP_SUBTREE;
            }
            return FileVisitResult.CONTINUE;
        }

        @Override
        public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) {
            if (Thread.currentThread().isInterrupted()) {
                log.info("Scan interrupted (shutting down)");
                completed = false;
                return FileVisitResult.TERMINATE;
            }
            if (!attrs.isRegularFile()) {
                return FileVisitResult.CONTINUE;
            }
            if (!isSettled(file, attrs)) {
                log.debug("Still changing, left for the next scan: {}", file);
                waiting++;
                return FileVisitResult.CONTINUE;
            }
            if (JunkFilter.isJunkFile(file)) {
                if (moveToProcessed(file) == null) {
                    junk++;
                }
                return FileVisitResult.CONTINUE;
            }

            FileProcessor.Result result = processor.process(file);
            Outcome outcome = result.outcome();
            String reason = result.detail();
            if (outcome != Outcome.ERROR) {
                String moveError = moveToProcessed(file);
                if (moveError != null) {
                    // The content is safely stored; the next scan will find it already stored and retry the move.
                    outcome = Outcome.ERROR;
                    reason = "handled, but could not be moved to processed: " + moveError;
                }
            }
            outcomes.merge(outcome, 1, Integer::sum);
            if (outcome != Outcome.STORED && outcome != Outcome.ALREADY_STORED) {
                problems.add(new Problem(root.relativize(file).toString(), outcome, reason));
            }
            return FileVisitResult.CONTINUE;
        }

        @Override
        public FileVisitResult visitFileFailed(Path file, IOException e) {
            log.error("Cannot read {}: {}", file, e.toString());
            outcomes.merge(Outcome.ERROR, 1, Integer::sum);
            problems.add(new Problem(root.relativize(file).toString(), Outcome.ERROR, FileProcessor.describe(e)));
            return FileVisitResult.CONTINUE;
        }

        @Override
        public FileVisitResult postVisitDirectory(Path dir, IOException e) {
            if (e != null) {
                log.error("Error while reading folder {}: {}", dir, e.toString());
            } else if (!dir.equals(root)) {
                deleteIfEmptyAndSettled(dir);
            }
            return FileVisitResult.CONTINUE;
        }

        /**
         * Files are settled when nothing has written to them for min-file-age. The change time (ctime)
         * is used where available: unlike the modified time, copy tools cannot set it to the past.
         */
        private boolean isSettled(Path path, BasicFileAttributes attrs) {
            Instant lastChange = attrs.lastModifiedTime().toInstant();
            try {
                lastChange = ((FileTime) Files.getAttribute(path, "unix:ctime", LinkOption.NOFOLLOW_LINKS)).toInstant();
            } catch (UnsupportedOperationException | IllegalArgumentException | IOException ignored) {
                // no change time on this file system: the modified time has to do
            }
            return !lastChange.isAfter(settledBefore);
        }

        /** Moves an input file to the processed folder; returns null on success, else the reason. */
        private String moveToProcessed(Path file) {
            try {
                Path target = freeName(properties.processedDir().resolve(root.relativize(file).toString()));
                Files.createDirectories(target.getParent());
                Files.move(file, target);
                log.debug("Moved {} -> {}", file, target);
                return null;
            } catch (IOException e) {
                log.error("Could not move {} to {}: {}", file, properties.processedDir(), e.toString());
                return FileProcessor.describe(e);
            }
        }

        private void deleteIfEmptyAndSettled(Path dir) {
            try {
                if (!isSettled(dir, Files.readAttributes(dir, BasicFileAttributes.class))) {
                    return;  // something was just added or removed; look again next scan
                }
                try (DirectoryStream<Path> entries = Files.newDirectoryStream(dir)) {
                    if (entries.iterator().hasNext()) {
                        return;
                    }
                }
                Files.delete(dir);
                log.debug("Removed empty folder {}", dir);
            } catch (IOException e) {
                log.debug("Could not remove folder {}: {}", dir, e.toString());
            }
        }
    }

    /** {@code path}, or "name (1).ext", "name (2).ext" … if a file of that name is already there. */
    static Path freeName(Path path) {
        if (!Files.exists(path, LinkOption.NOFOLLOW_LINKS)) {
            return path;
        }
        String name = path.getFileName().toString();
        int dot = name.lastIndexOf('.');
        String base = dot > 0 ? name.substring(0, dot) : name;
        String extension = dot > 0 ? name.substring(dot) : "";
        for (int i = 1; ; i++) {
            Path candidate = path.resolveSibling(base + " (" + i + ")" + extension);
            if (!Files.exists(candidate, LinkOption.NOFOLLOW_LINKS)) {
                return candidate;
            }
        }
    }

    private static void logSummary(ScanReport r) {
        log.info("Scan {} in {}: {} files | new: {} | already stored: {} | unknown type: {} | corrupted: {} "
                        + "| too small: {} | errors: {} | still copying: {}",
                r.completed() ? "finished" : "stopped early", ScanReport.format(r.duration()), r.total(),
                r.count(Outcome.STORED), r.count(Outcome.ALREADY_STORED), r.count(Outcome.UNKNOWN_TYPE),
                r.count(Outcome.CORRUPTED), r.count(Outcome.INVALID_SIZE), r.count(Outcome.ERROR), r.waiting());
    }
}
