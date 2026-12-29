package com.flaute.photosono;

import com.flaute.photosono.config.PhotosonoProperties;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.nio.file.Path;
import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
class PhotosonoApplicationTests {

    @TempDir
    static Path temp;

    @DynamicPropertySource
    static void folders(DynamicPropertyRegistry registry) {
        registry.add("photosono.input-dir", () -> temp.resolve("input").toString());
        registry.add("photosono.originals-dir", () -> temp.resolve("originals").toString());
        registry.add("photosono.unknown-type-dir", () -> temp.resolve("unknown-type").toString());
        registry.add("photosono.corrupted-dir", () -> temp.resolve("corrupted").toString());
        registry.add("photosono.invalid-size-dir", () -> temp.resolve("invalid-size").toString());
        registry.add("photosono.scan-interval", () -> "30m");
    }

    @Autowired
    PhotosonoProperties properties;

    @Test
    void bindsSettings() {
        assertThat(properties.inputDir()).isEqualTo(temp.resolve("input"));
        assertThat(properties.scanInterval()).isEqualTo(Duration.ofMinutes(30));
        assertThat(properties.minWidth()).isEqualTo(100);
        assertThat(properties.minHeight()).isEqualTo(100);
    }

    @Test
    void rejectsInvalidSettings() {
        Path p = Path.of("x");
        assertThatThrownBy(() -> new PhotosonoProperties(p, p, p, p, p, 100, 100, Duration.ZERO))
                .hasMessageContaining("scan-interval");
        assertThatThrownBy(() -> new PhotosonoProperties(p, p, p, p, p, -1, 100, Duration.ofHours(1)))
                .hasMessageContaining("min-width");
        assertThatThrownBy(() -> new PhotosonoProperties(null, p, p, p, p, 100, 100, Duration.ofHours(1)))
                .hasMessageContaining("input-dir");
    }
}
