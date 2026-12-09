package com.wtp.pump.model;

import java.time.Instant;

/**
 * UI alert notification item displayed in the live alert feed.
 */
public record AlertNotification(
        Instant timestamp,
        DetectionSeverity severity,
        FaultType faultType,
        String title,
        String message,
        double anomalyScore,
        double confidencePercent
) {
}
