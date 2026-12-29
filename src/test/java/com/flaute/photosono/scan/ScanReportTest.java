package com.flaute.photosono.scan;

import org.junit.jupiter.api.Test;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;

class ScanReportTest {

    @Test
    void formatsDurationsReadably() {
        assertThat(ScanReport.format(Duration.ofHours(1))).isEqualTo("1h");
        assertThat(ScanReport.format(Duration.ofMinutes(90))).isEqualTo("1h30m");
        assertThat(ScanReport.format(Duration.ofHours(24))).isEqualTo("24h");
        assertThat(ScanReport.format(Duration.ofMillis(4210))).isEqualTo("4.2s");
        assertThat(ScanReport.format(Duration.ofSeconds(125))).isEqualTo("2m5s");
    }
}
