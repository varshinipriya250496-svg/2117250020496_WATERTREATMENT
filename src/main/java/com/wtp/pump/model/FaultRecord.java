package com.wtp.pump.model;

import java.time.Instant;

/**
 * Persisted anomaly or confirmed fault event record stored in SQLite.
 */
public record FaultRecord(
        long id,
        Instant timestamp,
        FaultType faultType,
        DetectionSeverity severity,
        double anomalyScore,
        double confidencePercent,
        double healthScorePercent,
        double voltageV,
        double currentA,
        double temperatureC,
        double vibrationMmPerS,
        double powerWatts,
        String explanation,
        String recommendedAction,
        boolean acknowledged
) {
}
