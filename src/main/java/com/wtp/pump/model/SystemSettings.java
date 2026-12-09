package com.wtp.pump.model;

/**
 * Persisted system configuration, pump nominal ratings, Edge AI hyperparameters, and serial settings.
 */
public class SystemSettings {
    private double nominalVoltageV = 230.0;
    private double undervoltageLimitV = 202.0;
    private double overvoltageLimitV = 252.0;

    private double nominalCurrentA = 4.2;
    private double overcurrentLimitA = 5.6;

    private double nominalPowerFactor = 0.86;
    private double maxTemperatureC = 65.0;
    private double warningTemperatureC = 55.0;
    private double maxVibrationMmPerS = 3.5;
    private double warningVibrationMmPerS = 2.4;

    private double ewmaAlpha = 0.35;
    private double anomalyScoreThreshold = 0.42;
    private double faultScoreThreshold = 0.65;
    private int faultPersistenceSamples = 4;

    private int samplingIntervalMs = 1000;
    private int serialBaudRate = 115200;
    private String preferredComPort = "";

    public SystemSettings copy() {
        SystemSettings s = new SystemSettings();
        s.nominalVoltageV = this.nominalVoltageV;
        s.undervoltageLimitV = this.undervoltageLimitV;
        s.overvoltageLimitV = this.overvoltageLimitV;
        s.nominalCurrentA = this.nominalCurrentA;
        s.overcurrentLimitA = this.overcurrentLimitA;
        s.nominalPowerFactor = this.nominalPowerFactor;
        s.maxTemperatureC = this.maxTemperatureC;
        s.warningTemperatureC = this.warningTemperatureC;
        s.maxVibrationMmPerS = this.maxVibrationMmPerS;
        s.warningVibrationMmPerS = this.warningVibrationMmPerS;
        s.ewmaAlpha = this.ewmaAlpha;
        s.anomalyScoreThreshold = this.anomalyScoreThreshold;
        s.faultScoreThreshold = this.faultScoreThreshold;
        s.faultPersistenceSamples = this.faultPersistenceSamples;
        s.samplingIntervalMs = this.samplingIntervalMs;
        s.serialBaudRate = this.serialBaudRate;
        s.preferredComPort = this.preferredComPort;
        return s;
    }

    public double getNominalPowerWatts() {
        return nominalVoltageV * nominalCurrentA * nominalPowerFactor;
    }

    public double getNominalVoltageV() { return nominalVoltageV; }
    public void setNominalVoltageV(double nominalVoltageV) { this.nominalVoltageV = nominalVoltageV; }

    public double getUndervoltageLimitV() { return undervoltageLimitV; }
    public void setUndervoltageLimitV(double undervoltageLimitV) { this.undervoltageLimitV = undervoltageLimitV; }

    public double getOvervoltageLimitV() { return overvoltageLimitV; }
    public void setOvervoltageLimitV(double overvoltageLimitV) { this.overvoltageLimitV = overvoltageLimitV; }

    public double getNominalCurrentA() { return nominalCurrentA; }
    public void setNominalCurrentA(double nominalCurrentA) { this.nominalCurrentA = nominalCurrentA; }

    public double getOvercurrentLimitA() { return overcurrentLimitA; }
    public void setOvercurrentLimitA(double overcurrentLimitA) { this.overcurrentLimitA = overcurrentLimitA; }

    public double getNominalPowerFactor() { return nominalPowerFactor; }
    public void setNominalPowerFactor(double nominalPowerFactor) { this.nominalPowerFactor = nominalPowerFactor; }

    public double getMaxTemperatureC() { return maxTemperatureC; }
    public void setMaxTemperatureC(double maxTemperatureC) { this.maxTemperatureC = maxTemperatureC; }

    public double getWarningTemperatureC() { return warningTemperatureC; }
    public void setWarningTemperatureC(double warningTemperatureC) { this.warningTemperatureC = warningTemperatureC; }

    public double getMaxVibrationMmPerS() { return maxVibrationMmPerS; }
    public void setMaxVibrationMmPerS(double maxVibrationMmPerS) { this.maxVibrationMmPerS = maxVibrationMmPerS; }

    public double getWarningVibrationMmPerS() { return warningVibrationMmPerS; }
    public void setWarningVibrationMmPerS(double warningVibrationMmPerS) { this.warningVibrationMmPerS = warningVibrationMmPerS; }

    public double getEwmaAlpha() { return ewmaAlpha; }
    public void setEwmaAlpha(double ewmaAlpha) { this.ewmaAlpha = ewmaAlpha; }

    public double getAnomalyScoreThreshold() { return anomalyScoreThreshold; }
    public void setAnomalyScoreThreshold(double anomalyScoreThreshold) { this.anomalyScoreThreshold = anomalyScoreThreshold; }

    public double getFaultScoreThreshold() { return faultScoreThreshold; }
    public void setFaultScoreThreshold(double faultScoreThreshold) { this.faultScoreThreshold = faultScoreThreshold; }

    public int getFaultPersistenceSamples() { return faultPersistenceSamples; }
    public void setFaultPersistenceSamples(int faultPersistenceSamples) { this.faultPersistenceSamples = faultPersistenceSamples; }

    public int getSamplingIntervalMs() { return samplingIntervalMs; }
    public void setSamplingIntervalMs(int samplingIntervalMs) { this.samplingIntervalMs = samplingIntervalMs; }

    public int getSerialBaudRate() { return serialBaudRate; }
    public void setSerialBaudRate(int serialBaudRate) { this.serialBaudRate = serialBaudRate; }

    public String getPreferredComPort() { return preferredComPort; }
    public void setPreferredComPort(String preferredComPort) { this.preferredComPort = preferredComPort; }
}
