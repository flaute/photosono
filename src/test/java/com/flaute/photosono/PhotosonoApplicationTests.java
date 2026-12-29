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
        for (String dir : new String[]{"input", "processed", "originals", "unknown-type", "corrupted", "invalid-size"}) {
            registry.add("photosono." + dir + "-dir", () -> temp.resolve(dir).toString());
        }
        registry.add("photosono.report-file", () -> temp.resolve("photosono-report.txt").toString());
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
        assertThat(properties.minFileAge()).isEqualTo(Duration.ofMinutes(10));
    }

    @Test
    void rejectsInvalidSettings() {
        Path p = Path.of("x");
        Duration h = Duration.ofHours(1);
        assertThatThrownBy(() -> new PhotosonoProperties(p, p, p, p, p, p, p, 100, 100, Duration.ZERO, h))
                .hasMessageContaining("scan-interval");
        assertThatThrownBy(() -> new PhotosonoProperties(p, p, p, p, p, p, p, -1, 100, h, h))
                .hasMessageContaining("min-width");
        assertThatThrownBy(() -> new PhotosonoProperties(p, p, p, p, p, p, p, 100, 100, h, h.negated()))
                .hasMessageContaining("min-file-age");
        assertThatThrownBy(() -> new PhotosonoProperties(null, p, p, p, p, p, p, 100, 100, h, h))
                .hasMessageContaining("input-dir");
    }
}
