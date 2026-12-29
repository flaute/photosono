package com.flaute.photosono.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.nio.file.Path;
import java.time.Duration;
import java.util.List;

/**
 * Settings under the {@code photosono.*} prefix. Each one can also be set with an
 * environment variable such as {@code PHOTOSONO_INPUT_DIR}.
 *
 * @param inputDir       folder that is scanned recursively; it is only ever read
 * @param originalsDir   unique photos and videos, stored as {@code a/9/a9f3….ext}
 * @param unknownTypeDir files that are not a supported photo or video
 * @param corruptedDir   supported files that cannot be read or are cut off
 * @param invalidSizeDir photos and videos smaller than minWidth × minHeight
 * @param minWidth       minimum width in pixels; 0 disables the check
 * @param minHeight      minimum height in pixels; 0 disables the check
 * @param scanInterval   pause between the end of one scan and the start of the next
 */
@ConfigurationProperties("photosono")
public record PhotosonoProperties(
        Path inputDir,
        Path originalsDir,
        Path unknownTypeDir,
        Path corruptedDir,
        Path invalidSizeDir,
        int minWidth,
        int minHeight,
        Duration scanInterval) {

    public PhotosonoProperties {
        require(inputDir, "input-dir");
        require(originalsDir, "originals-dir");
        require(unknownTypeDir, "unknown-type-dir");
        require(corruptedDir, "corrupted-dir");
        require(invalidSizeDir, "invalid-size-dir");
        require(scanInterval, "scan-interval");
        if (minWidth < 0 || minHeight < 0) {
            throw new IllegalArgumentException("photosono.min-width and photosono.min-height must not be negative");
        }
        if (scanInterval.isNegative() || scanInterval.isZero()) {
            throw new IllegalArgumentException("photosono.scan-interval must be positive, e.g. 1h or 30m");
        }
    }

    /** All folders photosono writes to. */
    public List<Path> outputDirs() {
        return List.of(originalsDir, unknownTypeDir, corruptedDir, invalidSizeDir);
    }

    private static void require(Object value, String name) {
        if (value == null) {
            throw new IllegalArgumentException("photosono." + name + " must be set");
        }
    }
}
