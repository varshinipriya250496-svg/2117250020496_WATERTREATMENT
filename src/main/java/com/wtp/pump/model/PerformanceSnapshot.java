package com.wtp.pump.model;

import java.time.Instant;

/**
 * Aggregated pump performance history snapshot stored periodically in SQLite.
 */
public record PerformanceSnapshot(
        long id,
        Instant timestamp,
        double avgVoltageV,
        double avgCurrentA,
        double avgTemperatureC,
        double avgVibrationMmPerS,
        double avgPowerWatts,
        double peakPowerWatts,
        double avgHealthPercent,
        double estimatedEnergyWh,
        int sampleCount,
        int anomalyCount,
        int confirmedFaultCount
) {
}
