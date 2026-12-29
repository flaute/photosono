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
import java.nio.file.Path;
import java.util.regex.Pattern;

/** Hashes one input file, works out where it belongs and copies it there. */
@Component
public class FileProcessor {

    private static final Logger log = LoggerFactory.getLogger(FileProcessor.class);

    /** Extensions kept for unknown-type files; anything stranger is dropped. */
    private static final Pattern SAFE_EXTENSION = Pattern.compile("[a-z0-9]{1,10}");

    public enum Outcome {
        /** New unique photo or video, copied to originals. */
        STORED,
        /** Same content was already stored by an earlier file or scan. */
        ALREADY_STORED,
        UNKNOWN_TYPE,
        CORRUPTED,
        INVALID_SIZE,
        ERROR
    }

    private final PhotosonoProperties properties;
    private final MediaInspector inspector;

    public FileProcessor(PhotosonoProperties properties, MediaInspector inspector) {
        this.properties = properties;
        this.inspector = inspector;
    }

    public Outcome process(Path file) {
        try {
            String hash = Sha256.of(file);

            // Checked before inspecting: on rescans almost every file is already stored,
            // and this keeps a file where it was first put even if the size limits change.
            for (Path dir : properties.outputDirs()) {
                if (ShardedStore.contains(dir, hash)) {
                    log.debug("Already stored: {} ({})", file, hash);
                    return Outcome.ALREADY_STORED;
                }
            }

            return switch (inspector.inspect(file)) {
                case Inspection.Unsupported(String extension) -> {
                    String kept = SAFE_EXTENSION.matcher(extension).matches() ? extension : "";
                    yield store(file, hash, kept, properties.unknownTypeDir(), Outcome.UNKNOWN_TYPE,
                            "unknown type");
                }
                case Inspection.Corrupted(var format, String reason) ->
                        store(file, hash, format.extension(), properties.corruptedDir(), Outcome.CORRUPTED, reason);
                case Inspection.Valid(var format, var dimensions) -> {
                    if (dimensions.isPresent() && isTooSmall(dimensions.get())) {
                        yield store(file, hash, format.extension(), properties.invalidSizeDir(), Outcome.INVALID_SIZE,
                                "too small: " + dimensions.get() + ", minimum " + properties.minWidth() + "x"
                                        + properties.minHeight());
                    }
                    yield store(file, hash, format.extension(), properties.originalsDir(), Outcome.STORED, null);
                }
            };
        } catch (IOException | RuntimeException e) {
            log.error("Could not process {}: {}", file, e.toString());
            log.debug("Details", e);
            return Outcome.ERROR;
        }
    }

    private boolean isTooSmall(Inspection.Dimensions dimensions) {
        return dimensions.width() < properties.minWidth() || dimensions.height() < properties.minHeight();
    }

    private Outcome store(Path file, String hash, String extension, Path root, Outcome outcome, String reason)
            throws IOException {
        if (ShardedStore.store(file, root, hash, extension) == ShardedStore.Result.ALREADY_PRESENT) {
            return Outcome.ALREADY_STORED;
        }
        Path target = ShardedStore.shardDir(root, hash);
        if (outcome == Outcome.CORRUPTED) {
            log.warn("Corrupted {} -> {}: {}", file, target, reason);
        } else if (reason != null) {
            log.info("Rejected {} -> {}: {}", file, target, reason);
        } else {
            log.info("Stored {} -> {}", file, target);
        }
        return outcome;
    }
}
