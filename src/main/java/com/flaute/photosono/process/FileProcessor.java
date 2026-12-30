package com.flaute.photosono.process;

import com.flaute.photosono.config.PhotosonoProperties;
import com.flaute.photosono.media.Inspection;
import com.flaute.photosono.media.MediaInspector;
import com.flaute.photosono.store.Sha256;
import com.flaute.photosono.store.ShardedStore;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.file.AccessDeniedException;
import java.nio.file.FileSystemException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.util.Optional;

/**
 * Moves one input file to where it belongs: a new unique photo or video to originals, a duplicate
 * of a stored file is deleted, anything else goes to {@code failures/<run>/<category>/<original path>}.
 */
@Component
public class FileProcessor {

    private static final Logger log = LoggerFactory.getLogger(FileProcessor.class);
    private final PhotosonoProperties properties;
    private final MediaInspector inspector;

    public FileProcessor(PhotosonoProperties properties, MediaInspector inspector) {
        this.properties = properties;
        this.inspector = inspector;
    }

    /**
     * {@code path}, or "name (1).ext", "name (2).ext" … if a file of that name is already there.
     */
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

    /**
     * A short, readable reason for the report, e.g. "permission denied".
     */
    public static String describe(Exception e) {
        return switch (e) {
            case AccessDeniedException ignored -> "permission denied";
            case NoSuchFileException ignored -> "file disappeared";
            case FileSystemException fse when fse.getReason() != null -> fse.getReason();
            default -> e.getMessage() != null ? e.getMessage() : e.getClass().getSimpleName();
        };
    }

    /**
     * @param relative    the file's path relative to the input folder; kept under failures
     * @param runFailures {@code failures/<run>} for this run
     */
    public Result process(Path file, Path relative, Path runFailures) {
        try {
            String hash = Sha256.of(file);

            Optional<Path> existing = ShardedStore.find(properties.originalsDir(), hash);
            if (existing.isPresent()) {
                return deleteDuplicate(file, relative, runFailures, existing.get());
            }

            return switch (inspector.inspect(file)) {
                case Inspection.Unsupported ignored -> fail(file, relative, runFailures, Outcome.UNKNOWN_TYPE, "not a photo or video");
                case Inspection.Corrupted(var format, String reason) -> fail(file, relative, runFailures, Outcome.CORRUPTED, reason);
                case Inspection.Valid(var format, var dimensions) -> {
                    if (dimensions.isPresent() && isTooSmall(dimensions.get())) {
                        yield fail(file, relative, runFailures, Outcome.INVALID_SIZE, "too small: "
                                + dimensions.get() + ", minimum " + properties.minWidth() + "x" + properties.minHeight());
                    }
                    Path stored = ShardedStore.moveIn(file, properties.originalsDir(), hash, format.extension());
                    log.info("Stored {} -> {}", relative, stored);
                    yield new Result(Outcome.STORED, null, false);
                }
            };
        } catch (IOException | RuntimeException e) {
            log.error("Could not process {}: {}", file, e.toString());
            log.debug("Details", e);
            return fail(file, relative, runFailures, Outcome.ERROR, describe(e));
        }
    }

    /**
     * Deletes a file whose content is already in originals. It is compared byte for byte first: if
     * the stored copy has been damaged on the disk, the incoming file may be the only good one left,
     * so it goes to failures/…/error instead.
     */
    private Result deleteDuplicate(Path file, Path relative, Path runFailures, Path stored) throws IOException {
        String original = describeStored(stored);
        if (Files.mismatch(file, stored) != -1) {
            return fail(file, relative, runFailures, Outcome.ERROR, "same hash as " + original
                    + ", but that file's content differs (damaged?); check it");
        }
        try {
            Files.delete(file);
        } catch (IOException e) {
            log.error("Could not delete duplicate {}: {}", relative, e.toString());
            return new Result(Outcome.ERROR, "duplicate of " + original + "; could not be deleted ("
                    + describe(e) + "), left in input", true);
        }
        log.debug("duplicate deleted: {} (same content as {})", relative, original);
        return new Result(Outcome.DUPLICATE, "deleted, same content as " + original, false);
    }

    /**
     * Moves a file to {@code failures/<run>/<category>/<relative path>}. If even that fails, the
     * file stays in the input and the result is an ERROR saying so.
     */
    public Result fail(Path file, Path relative, Path runFailures, Outcome outcome, String reason) {
        try {
            Path target = freeName(runFailures.resolve(outcome.folder()).resolve(relative.toString()));
            Files.createDirectories(target.getParent());
            Files.move(file, target);
            if (outcome == Outcome.SYSTEM_FILE) {
                log.debug("{}: {} ({})", outcome.folder(), relative, reason);
            } else {
                log.warn("{}: {} ({})", outcome.folder(), relative, reason);
            }
            return new Result(outcome, reason, false);
        } catch (IOException | RuntimeException e) {
            String why = outcome == Outcome.ERROR ? reason : outcome.folder() + ", " + reason;
            log.error("Could not move {} to {}: {}", relative, runFailures, e.toString());
            return new Result(Outcome.ERROR, why + "; could not be moved (" + describe(e) + "), left in input",
                    true);
        }
    }

    private String describeStored(Path stored) {
        Path parent = properties.originalsDir().toAbsolutePath().getParent();
        Path absolute = stored.toAbsolutePath();
        return parent == null ? absolute.toString() : parent.relativize(absolute).toString();
    }

    private boolean isTooSmall(Inspection.Dimensions dimensions) {
        return dimensions.width() < properties.minWidth() || dimensions.height() < properties.minHeight();
    }

    public enum Outcome {
        /**
         * New unique photo or video, moved to originals.
         */
        STORED("originals"),
        /**
         * Same content is already in originals; the file is deleted, not moved to failures.
         */
        DUPLICATE("duplicate"),
        UNKNOWN_TYPE("unknown-type"),
        CORRUPTED("corrupted"),
        INVALID_SIZE("invalid-size"),
        /**
         * .DS_Store, ._*, Thumbs.db and the like.
         */
        SYSTEM_FILE("system-file"),
        /**
         * Could not be handled; moved to failures/…/error if possible, otherwise left in the input.
         */
        ERROR("error");

        private final String folder;

        Outcome(String folder) {
            this.folder = folder;
        }

        /**
         * The category folder under failures/&lt;run&gt;/, also used as the label in the reports.
         */
        public String folder() {
            return folder;
        }
    }

    /**
     * What happened to a file.
     *
     * @param detail      why it failed, or null for STORED
     * @param leftInInput true if the file could not be moved and is still in the input
     */
    public record Result(Outcome outcome, String detail, boolean leftInInput) {
    }
}
