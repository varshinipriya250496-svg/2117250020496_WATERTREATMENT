package com.wtp.pump.ai;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Engineered feature vector extracted from raw and sliding-window pump telemetry.
 */
public record FeatureVector(
        double rawVoltageV,
        double rawCurrentA,
        double rawTemperatureC,
        double rawVibrationMmPerS,
        double rawPowerWatts,

        double smoothedVoltageV,
        double smoothedCurrentA,
        double smoothedTemperatureC,
        double smoothedVibrationMmPerS,
        double smoothedPowerWatts,

        double stdVoltageV,
        double stdCurrentA,
        double stdVibrationMmPerS,
        double stdPowerWatts,

        double thermalSlopeCPerMin,
        double powerResidualWatts,
        double powerRatioToNominal,

        double zVoltage,
        double zCurrent,
        double zTemperature,
        double zVibration,
        double zPower,

        boolean sensorValid,
        boolean sensorFrozen,
        String sensorValidationIssue
) {
    public Map<String, Double> toNormalizedMap() {
        Map<String, Double> map = new LinkedHashMap<>();
        map.put("z_voltage", zVoltage);
        map.put("z_current", zCurrent);
        map.put("z_temperature", zTemperature);
        map.put("z_vibration", zVibration);
        map.put("z_power", zPower);
        map.put("std_current_a", stdCurrentA);
        map.put("std_vibration_mm_s", stdVibrationMmPerS);
        map.put("thermal_slope_c_min", thermalSlopeCPerMin);
        map.put("power_ratio", powerRatioToNominal);
        return map;
    }
}
