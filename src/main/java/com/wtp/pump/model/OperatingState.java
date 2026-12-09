package com.wtp.pump.model;

/**
 * High-level operating status of the water treatment plant pump.
 */
public enum OperatingState {
    STOPPED("Stopped / Idle"),
    NORMAL("Normal Operation"),
    ANOMALY_WARNING("Anomaly Detected"),
    FAULT_CRITICAL("Confirmed Fault"),
    SENSOR_FAULT("Sensor Fault");

    private final String displayName;

    OperatingState(String displayName) {
        this.displayName = displayName;
    }

    public String getDisplayName() {
        return displayName;
    }
}
