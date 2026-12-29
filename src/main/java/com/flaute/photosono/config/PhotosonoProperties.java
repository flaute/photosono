package com.flaute.photosono.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.nio.file.Path;
import java.time.Duration;
import java.util.List;

/**
 * Settings under the {@code photosono.*} prefix. Each one can also be set with an
 * environment variable such as {@code PHOTOSONO_INPUT_DIR}.
 *
 * @param inputDir       folder you copy photos into; handled files are moved out of it
 * @param processedDir   handled input files end up here, under their original names, for you to delete
 * @param originalsDir   unique photos and videos, stored as {@code a/9/a9f3….ext}
 * @param unknownTypeDir files that are not a supported photo or video
 * @param corruptedDir   supported files that cannot be read or are cut off
 * @param invalidSizeDir photos and videos smaller than minWidth × minHeight
 * @param reportFile     short text report, one block per scan
 * @param minWidth       minimum width in pixels; 0 disables the check
 * @param minHeight      minimum height in pixels; 0 disables the check
 * @param scanInterval   pause between the end of one scan and the start of the next
 * @param minFileAge     files changed more recently than this are left for the next scan,
 *                       because they may still be being copied
 */
@ConfigurationProperties("photosono")
public record PhotosonoProperties(
        Path inputDir,
        Path processedDir,
        Path originalsDir,
        Path unknownTypeDir,
        Path corruptedDir,
        Path invalidSizeDir,
        Path reportFile,
        int minWidth,
        int minHeight,
        Duration scanInterval,
        Duration minFileAge) {

    public PhotosonoProperties {
        require(inputDir, "input-dir");
        require(processedDir, "processed-dir");
        require(originalsDir, "originals-dir");
        require(unknownTypeDir, "unknown-type-dir");
        require(corruptedDir, "corrupted-dir");
        require(invalidSizeDir, "invalid-size-dir");
        require(reportFile, "report-file");
        require(scanInterval, "scan-interval");
        require(minFileAge, "min-file-age");
        if (minWidth < 0 || minHeight < 0) {
            throw new IllegalArgumentException("photosono.min-width and photosono.min-height must not be negative");
        }
        if (scanInterval.isNegative() || scanInterval.isZero()) {
            throw new IllegalArgumentException("photosono.scan-interval must be positive, e.g. 1h or 30m");
        }
        if (minFileAge.isNegative()) {
            throw new IllegalArgumentException("photosono.min-file-age must not be negative");
        }
    }

    /** The folders files are sorted into; a hash found in any of them counts as already stored. */
    public List<Path> storeDirs() {
        return List.of(originalsDir, unknownTypeDir, corruptedDir, invalidSizeDir);
    }

    /** Every folder photosono writes to; never scanned even if it lies inside the input. */
    public List<Path> outputDirs() {
        return List.of(processedDir, originalsDir, unknownTypeDir, corruptedDir, invalidSizeDir);
    }

    private static void require(Object value, String name) {
        if (value == null) {
            throw new IllegalArgumentException("photosono." + name + " must be set");
        }
    }
}
