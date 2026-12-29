package com.flaute.photosono.scan;

import com.flaute.photosono.config.PhotosonoProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.SchedulingConfigurer;
import org.springframework.scheduling.config.ScheduledTaskRegistrar;
import org.springframework.stereotype.Component;

/**
 * Runs a scan right after startup and then again {@code scan-interval} after each scan
 * has finished, so scans never overlap.
 */
@Component
public class ScanScheduler implements SchedulingConfigurer {

    private static final Logger log = LoggerFactory.getLogger(ScanScheduler.class);

    private final InputScanner scanner;
    private final PhotosonoProperties properties;

    public ScanScheduler(InputScanner scanner, PhotosonoProperties properties) {
        this.scanner = scanner;
        this.properties = properties;
    }

    @Override
    public void configureTasks(ScheduledTaskRegistrar registrar) {
        log.info("Scanning {} every {} (counted from the end of each scan)", properties.inputDir(),
                ScanReport.format(properties.scanInterval()));
        registrar.addFixedDelayTask(this::runScan, properties.scanInterval());
    }

    private void runScan() {
        try {
            scanner.scan();
        } catch (RuntimeException e) {
            log.error("Scan failed; retrying in {}", ScanReport.format(properties.scanInterval()), e);
        }
    }
}
