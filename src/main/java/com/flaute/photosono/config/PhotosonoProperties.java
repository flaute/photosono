package com.flaute.photosono.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.nio.file.Path;
import java.time.Duration;
import java.util.List;

/**
 * Settings under the {@code photosono.*} prefix. Each one can also be set with an
 * environment variable such as {@code PHOTOSONO_INPUT_DIR}.
 *
 * @param inputDir     folder you copy photos into; every handled file is moved out of it
 * @param originalsDir unique photos and videos, stored as {@code a/9/a9f3….ext}
 * @param failuresDir  everything that did not go to originals, as {@code <run>/<category>/<original path>}
 * @param reportsDir   {@code photosono-report.txt} (one line per run) and {@code <run>-failures.txt}
 * @param minWidth     minimum width in pixels; 0 disables the check
 * @param minHeight    minimum height in pixels; 0 disables the check
 * @param scanInterval pause between the end of one run and the start of the next
 * @param minFileAge   files changed more recently than this are left for the next run,
 *                     because they may still be being copied
 */
@ConfigurationProperties("photosono")
public record PhotosonoProperties(
        Path inputDir,
        Path originalsDir,
        Path failuresDir,
        Path reportsDir,
        int minWidth,
        int minHeight,
        Duration scanInterval,
        Duration minFileAge) {

    public PhotosonoProperties {
        require(inputDir, "input-dir");
        require(originalsDir, "originals-dir");
        require(failuresDir, "failures-dir");
        require(reportsDir, "reports-dir");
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

    private static void require(Object value, String name) {
        if (value == null) {
            throw new IllegalArgumentException("photosono." + name + " must be set");
        }
    }

    /**
     * Every folder photosono writes to; never scanned even if it lies inside the input.
     */
    public List<Path> outputDirs() {
        return List.of(originalsDir, failuresDir, reportsDir);
    }
}
