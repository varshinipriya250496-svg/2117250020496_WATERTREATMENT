package com.wtp.pump.model;

/**
 * Origin of incoming telemetry frames.
 */
public enum TelemetrySource {
    SIMULATION("Simulation Engine"),
    ESP32_SERIAL("ESP32 Serial");

    private final String label;

    TelemetrySource(String label) {
        this.label = label;
    }

    public String getLabel() {
        return label;
    }
}
