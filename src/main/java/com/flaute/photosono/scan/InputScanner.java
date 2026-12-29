package com.flaute.photosono.scan;

import com.flaute.photosono.config.PhotosonoProperties;
import com.flaute.photosono.process.FileProcessor;
import com.flaute.photosono.process.FileProcessor.Outcome;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.time.Duration;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/** Walks the input folder once and hands every file to the {@link FileProcessor}. */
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
        Path input = properties.inputDir().toAbsolutePath().normalize();
        if (!Files.isDirectory(input)) {
            log.warn("Input folder {} does not exist or is not a folder; nothing to scan", input);
            return ScanReport.notStarted();
        }

        log.info("Scan of {} started", input);
        long start = System.nanoTime();
        Visitor visitor = new Visitor(input);
        try {
            Files.walkFileTree(input, visitor);
        } catch (IOException | RuntimeException e) {
            log.error("Scan of {} stopped early: {}", input, e.toString());
            visitor.completed = false;
        }

        ScanReport report = new ScanReport(visitor.outcomes, visitor.ignored, visitor.unreadable, visitor.completed,
                Duration.ofNanos(System.nanoTime() - start));
        logSummary(report);
        return report;
    }

    private final class Visitor extends SimpleFileVisitor<Path> {
        private final Path root;
        private final List<Path> outputDirs;
        private final Map<Outcome, Integer> outcomes = new EnumMap<>(Outcome.class);
        private int ignored;
        private int unreadable;
        private boolean completed = true;

        Visitor(Path root) {
            this.root = root;
            this.outputDirs = properties.outputDirs().stream().map(p -> p.toAbsolutePath().normalize()).toList();
        }

        @Override
        public FileVisitResult preVisitDirectory(Path dir, BasicFileAttributes attrs) {
            if (dir.equals(root)) {
                return FileVisitResult.CONTINUE;
            }
            if (outputDirs.contains(dir)) {
                log.debug("Skipping output folder inside the input: {}", dir);
                return FileVisitResult.SKIP_SUBTREE;
            }
            if (JunkFilter.isJunkDir(dir)) {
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
            if (JunkFilter.isJunkFile(file)) {
                log.debug("Ignoring {}", file);
                ignored++;
                return FileVisitResult.CONTINUE;
            }
            outcomes.merge(processor.process(file), 1, Integer::sum);
            return FileVisitResult.CONTINUE;
        }

        @Override
        public FileVisitResult visitFileFailed(Path file, IOException e) {
            log.error("Cannot read {}: {}", file, e.toString());
            unreadable++;
            return FileVisitResult.CONTINUE;
        }

        @Override
        public FileVisitResult postVisitDirectory(Path dir, IOException e) {
            if (e != null) {
                log.error("Error while reading folder {}: {}", dir, e.toString());
                unreadable++;
            }
            return FileVisitResult.CONTINUE;
        }
    }

    private static void logSummary(ScanReport r) {
        log.info("Scan {} in {}: {} files | new: {} | already stored: {} | unknown type: {} | corrupted: {} "
                        + "| too small: {} | ignored junk: {}",
                r.completed() ? "finished" : "stopped early", ScanReport.format(r.duration()), r.total(),
                r.count(Outcome.STORED), r.count(Outcome.ALREADY_STORED), r.count(Outcome.UNKNOWN_TYPE),
                r.count(Outcome.CORRUPTED), r.count(Outcome.INVALID_SIZE), r.ignored());
        int errors = r.count(Outcome.ERROR) + r.unreadable();
        if (errors > 0) {
            log.error("{} files or folders could not be processed; see the errors above. They will be retried on "
                    + "the next scan.", errors);
        }
    }
}
