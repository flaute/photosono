package com.flaute.photosono;

import com.flaute.photosono.config.PhotosonoProperties;

import java.nio.file.Path;
import java.time.Duration;

/**
 * Settings with the four folders under one base folder, like the Docker setup.
 */
public final class TestSettings {

    private TestSettings() {
    }

    public static PhotosonoProperties under(Path base) {
        return under(base, 100, 100, Duration.ZERO);
    }

    public static PhotosonoProperties under(Path base, int minWidth, int minHeight, Duration minFileAge) {
        return new PhotosonoProperties(base.resolve("input"), base.resolve("originals"), base.resolve("failures"),
                base.resolve("reports"), minWidth, minHeight, Duration.ofHours(1), minFileAge);
    }
}
