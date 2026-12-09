package com.wtp.pump.model;

/**
 * Explicitly distinguishes early statistical/behavioral anomalies from confirmed physical pump faults.
 */
public enum DetectionSeverity {
    NONE("Nominal"),
    ANOMALY_DETECTED("Early Anomaly Detected"),
    CONFIRMED_FAULT("Confirmed Physical Fault");

    private final String label;

    DetectionSeverity(String label) {
        this.label = label;
    }

    public String getLabel() {
        return label;
    }
}
