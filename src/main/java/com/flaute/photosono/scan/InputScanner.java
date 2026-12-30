package com.flaute.photosono.scan;

import com.flaute.photosono.config.PhotosonoProperties;
import com.flaute.photosono.process.FileProcessor;
import com.flaute.photosono.process.FileProcessor.Outcome;
import com.flaute.photosono.scan.ScanReport.Failure;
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
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * One run over the input folder: every settled file is moved either to originals or to
 * {@code failures/<run>/<category>/<original path>}, so the input empties out.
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
        ZonedDateTime startedAt = ZonedDateTime.now().truncatedTo(ChronoUnit.SECONDS);
        Path input = properties.inputDir().toAbsolutePath().normalize();
        if (!Files.isDirectory(input)) {
            log.warn("Input folder {} does not exist; is the disk mounted? Nothing done.", input);
            return ScanReport.inputMissing(startedAt);
        }

        long start = System.nanoTime();
        Instant settledBefore = Instant.now().minus(properties.minFileAge());
        Activity activity = activity(input);
        if (activity.lastChange().isAfter(settledBefore)) {
            log.info("Input changed {} ago (a copy is probably still running); {} files left for a later run",
                    ScanReport.format(Duration.between(activity.lastChange(), Instant.now())), activity.files());
            return new ScanReport(startedAt, true, Map.of(), activity.files(), List.of(), true,
                    Duration.ofNanos(System.nanoTime() - start));
        }

        Path runFailures = properties.failuresDir().resolve(ScanReport.runName(startedAt));
        log.info("Run {} started on {}", ScanReport.runName(startedAt), input);
        Visitor visitor = new Visitor(input, runFailures, settledBefore);
        try {
            Files.walkFileTree(input, visitor);
        } catch (IOException | RuntimeException e) {
            log.error("Run stopped early: {}", e.toString());
            visitor.completed = false;
        }

        ScanReport report = new ScanReport(startedAt, true, visitor.outcomes, visitor.waiting, visitor.failures,
                visitor.completed, Duration.ofNanos(System.nanoTime() - start));
        log.info("Run {} {} in {}: {} to originals, {} failures, {} still being copied",
                ScanReport.runName(startedAt), report.completed() ? "finished" : "stopped early",
                ScanReport.format(report.duration()), report.count(Outcome.STORED), report.failures().size(),
                report.waiting());
        return report;
    }

    private record Activity(Instant lastChange, int files) {
    }

    /**
     * The latest change anywhere in the input (files, hidden temp files and folders) and the number of
     * files. A copy tool like rsync keeps changing something until it is done, so as long as the input
     * as a whole has not been quiet for min-file-age, nothing in it is touched: moving files or
     * removing folders under a running copy makes it fail.
     */
    private Activity activity(Path input) {
        List<Path> outputDirs = absoluteOutputDirs();
        Instant[] lastChange = {Instant.EPOCH};
        int[] files = {0};
        try {
            Files.walkFileTree(input, new SimpleFileVisitor<>() {
                @Override
                public FileVisitResult preVisitDirectory(Path dir, BasicFileAttributes attrs) {
                    if (!dir.equals(input) && outputDirs.contains(dir)) {
                        return FileVisitResult.SKIP_SUBTREE;
                    }
                    note(dir, attrs);
                    return FileVisitResult.CONTINUE;
                }

                @Override
                public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) {
                    note(file, attrs);
                    if (attrs.isRegularFile()) {
                        files[0]++;
                    }
                    return FileVisitResult.CONTINUE;
                }

                @Override
                public FileVisitResult visitFileFailed(Path file, IOException e) {
                    return FileVisitResult.CONTINUE;  // reported by the run itself
                }

                private void note(Path path, BasicFileAttributes attrs) {
                    Instant changed = changeTime(path, attrs);
                    if (changed.isAfter(lastChange[0])) {
                        lastChange[0] = changed;
                    }
                }
            });
        } catch (IOException e) {
            log.warn("Could not check the input for recent changes: {}", e.toString());
        }
        return new Activity(lastChange[0], files[0]);
    }

    private List<Path> absoluteOutputDirs() {
        return properties.outputDirs().stream().map(p -> p.toAbsolutePath().normalize()).toList();
    }

    /**
     * When something last wrote to a file or folder. The change time (ctime) is used where available:
     * unlike the modified time, copy tools cannot set it to the past.
     */
    private static Instant changeTime(Path path, BasicFileAttributes attrs) {
        try {
            return ((FileTime) Files.getAttribute(path, "unix:ctime", LinkOption.NOFOLLOW_LINKS)).toInstant();
        } catch (UnsupportedOperationException | IllegalArgumentException | IOException e) {
            return attrs.lastModifiedTime().toInstant();  // no change time on this file system
        }
    }

    private final class Visitor extends SimpleFileVisitor<Path> {
        private final Path root;
        private final Path runFailures;
        private final Instant settledBefore;
        private final List<Path> outputDirs;
        private final Map<Outcome, Integer> outcomes = new EnumMap<>(Outcome.class);
        private final List<Failure> failures = new ArrayList<>();
        private int waiting;
        private boolean completed = true;

        Visitor(Path root, Path runFailures, Instant settledBefore) {
            this.root = root;
            this.runFailures = runFailures;
            this.settledBefore = settledBefore;
            this.outputDirs = absoluteOutputDirs();
        }

        @Override
        public FileVisitResult preVisitDirectory(Path dir, BasicFileAttributes attrs) {
            if (!dir.equals(root) && outputDirs.contains(dir)) {
                log.debug("Skipping output folder inside the input: {}", dir);
                return FileVisitResult.SKIP_SUBTREE;
            }
            return FileVisitResult.CONTINUE;
        }

        @Override
        public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) {
            if (Thread.currentThread().isInterrupted()) {
                log.info("Run interrupted (shutting down)");
                completed = false;
                return FileVisitResult.TERMINATE;
            }
            if (!attrs.isRegularFile()) {
                return FileVisitResult.CONTINUE;
            }
            if (!isSettled(file, attrs)) {
                log.debug("Still changing, left for the next run: {}", file);
                waiting++;
                return FileVisitResult.CONTINUE;
            }

            Path relative = root.relativize(file);
            FileProcessor.Result result = JunkFilter.isJunk(relative)
                    ? processor.fail(file, relative, runFailures, Outcome.SYSTEM_FILE, "system file")
                    : processor.process(file, relative, runFailures);
            record(relative, result.outcome(), result.detail(), result.leftInInput());
            return FileVisitResult.CONTINUE;
        }

        @Override
        public FileVisitResult visitFileFailed(Path file, IOException e) {
            log.error("Cannot read {}: {}", file, e.toString());
            record(root.relativize(file), Outcome.ERROR, FileProcessor.describe(e) + ", left in input", true);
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

        private void record(Path relative, Outcome outcome, String detail, boolean leftInInput) {
            outcomes.merge(outcome, 1, Integer::sum);
            if (outcome != Outcome.STORED) {
                failures.add(new Failure(relative.toString(), outcome, detail, leftInInput));
            }
        }

        /**
         * Checked again per file: something may have arrived after the run started.
         */
        private boolean isSettled(Path path, BasicFileAttributes attrs) {
            return !changeTime(path, attrs).isAfter(settledBefore);
        }

        private void deleteIfEmptyAndSettled(Path dir) {
            try {
                if (!isSettled(dir, Files.readAttributes(dir, BasicFileAttributes.class))) {
                    return;  // something was just added or removed; look again next run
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
}
