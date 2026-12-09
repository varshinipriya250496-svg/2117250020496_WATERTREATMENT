package com.wtp.pump.model;

/**
 * Supported pump operating conditions and fault classifications evaluated by the Edge AI module.
 */
public enum FaultType {
    NORMAL("Normal Operation", "All electrical, thermal, and mechanical parameters are within nominal envelope."),
    OVERHEATING("Overheating Indication", "Motor casing temperature or thermal rise slope exceeds safe operating profile."),
    ABNORMAL_VIBRATION("Abnormal Vibration", "Elevated RMS vibration or chatter indicates bearing wear, cavitation, or misalignment."),
    OVERCURRENT("Overcurrent Indication", "Motor current draw exceeds rated load, suggesting mechanical binding or impeller jam."),
    UNDERVOLTAGE("Undervoltage Indication", "Supply voltage sag below safe margin risks motor stalling and winding overheating."),
    UNUSUAL_POWER("Unusual Power Consumption", "Active power deviates from expected voltage-current load curve (dry-run or hydraulic mismatch)."),
    ABNORMAL_SENSOR("Abnormal Sensor Readings", "Out-of-range, NaN, or frozen sensor reading detected before physical fault attribution.");

    private final String displayName;
    private final String description;

    FaultType(String displayName, String description) {
        this.displayName = displayName;
        this.description = description;
    }

    public String getDisplayName() {
        return displayName;
    }

    public String getDescription() {
        return description;
    }
}
