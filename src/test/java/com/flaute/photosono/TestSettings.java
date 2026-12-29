package com.flaute.photosono;

import com.flaute.photosono.config.PhotosonoProperties;

import java.nio.file.Path;
import java.time.Duration;

/** Settings with every folder under one base folder, like the Docker setup. */
public final class TestSettings {

    private TestSettings() {
    }

    public static PhotosonoProperties under(Path base) {
        return under(base, 100, 100, Duration.ZERO);
    }

    public static PhotosonoProperties under(Path base, int minWidth, int minHeight, Duration minFileAge) {
        return new PhotosonoProperties(base.resolve("input"), base.resolve("processed"), base.resolve("originals"),
                base.resolve("unknown-type"), base.resolve("corrupted"), base.resolve("invalid-size"),
                base.resolve("photosono-report.txt"), minWidth, minHeight, Duration.ofHours(1), minFileAge);
    }
}
