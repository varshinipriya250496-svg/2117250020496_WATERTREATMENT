package com.wtp.pump.model;

import java.time.Instant;

/**
 * Immutable telemetry reading captured from ESP32 serial hardware or the physics simulator.
 */
public record SensorReading(
        long id,
        Instant timestamp,
        double voltageV,
        double currentA,
        double temperatureC,
        double vibrationMmPerS,
        double powerWatts,
        double apparentPowerVA,
        double powerFactor,
        TelemetrySource source,
        String rawFrame
) {
    public static SensorReading create(
            Instant timestamp,
            double voltageV,
            double currentA,
            double temperatureC,
            double vibrationMmPerS,
            double powerFactor,
            TelemetrySource source,
            String rawFrame) {
        double apparent = Math.max(0.0, voltageV) * Math.max(0.0, currentA);
        double active = apparent * Math.max(0.0, Math.min(1.0, powerFactor));
        return new SensorReading(
                0L,
                timestamp,
                voltageV,
                currentA,
                temperatureC,
                vibrationMmPerS,
                active,
                apparent,
                powerFactor,
                source,
                rawFrame
        );
    }

    public SensorReading withId(long assignedId) {
        return new SensorReading(
                assignedId,
                timestamp,
                voltageV,
                currentA,
                temperatureC,
                vibrationMmPerS,
                powerWatts,
                apparentPowerVA,
                powerFactor,
                source,
                rawFrame
        );
    }
}
