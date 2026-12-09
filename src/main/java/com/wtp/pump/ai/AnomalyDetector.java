package com.wtp.pump.ai;

import com.wtp.pump.model.SystemSettings;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Unsupervised multivariate Edge AI anomaly detector.
 * Computes standardized diagonal Mahalanobis distance across electrical, thermal,
 * vibration, and dynamic variance features, producing an anomaly score in [0, 1]
 * along with per-feature attribution weights for explainability.
 */
public class AnomalyDetector {

    public record AnomalyOutput(
            double anomalyScore,
            double mahalanobisDistance,
            Map<String, Double> featureContributions
    ) {
    }

    public AnomalyOutput evaluate(FeatureVector fv, SystemSettings settings) {
        if (!fv.sensorValid() || fv.sensorFrozen()) {
            Map<String, Double> contrib = new LinkedHashMap<>();
            contrib.put("Sensor Integrity", 1.0);
            return new AnomalyOutput(0.95, 6.0, contrib);
        }

        // Standardized deviation terms (weighted Mahalanobis components)
        double termVoltage = 1.15 * Math.pow(Math.abs(fv.zVoltage()) / 3.0, 2);
        double termCurrent = 1.30 * Math.pow(Math.abs(fv.zCurrent()) / 2.8, 2);
        double termTemp = 1.25 * Math.pow(Math.max(0.0, fv.zTemperature()) / 3.0, 2);
        double termVib = 1.45 * Math.pow(Math.max(0.0, fv.zVibration()) / 2.8, 2);

        // Dynamic fluctuation / behavioral change terms
        double termCurrentVar = 1.10 * Math.pow(fv.stdCurrentA() / 0.45, 2);
        double termVibVar = 1.20 * Math.pow(fv.stdVibrationMmPerS() / 0.45, 2);
        double termThermalSlope = 1.15 * Math.pow(Math.max(0.0, fv.thermalSlopeCPerMin()) / 4.5, 2);

        // Power model residual (deviation from nominal hydraulic load)
        double nominalPower = Math.max(100.0, settings.getNominalPowerWatts());
        double normalizedPowerErr = Math.abs(fv.powerResidualWatts()) / (0.22 * nominalPower);
        double termPowerResidual = 1.20 * Math.pow(normalizedPowerErr, 2);

        double weightedSumSq = termVoltage + termCurrent + termTemp + termVib
                + termCurrentVar + termVibVar + termThermalSlope + termPowerResidual;

        double distance = Math.sqrt(weightedSumSq / 4.5);

        // Smooth logistic mapping: distance ~1.0 -> ~0.38, ~1.5 -> ~0.58, ~2.2 -> ~0.82
        double rawScore = 1.0 / (1.0 + Math.exp(-2.1 * (distance - 1.28)));
        double anomalyScore = Math.max(0.0, Math.min(1.0, rawScore));

        // Explainable normalized feature attributions summing to 1.0
        double total = Math.max(1e-6, weightedSumSq);
        Map<String, Double> contributions = new LinkedHashMap<>();
        contributions.put("Voltage Deviation", termVoltage / total);
        contributions.put("Current & Fluctuation", (termCurrent + termCurrentVar) / total);
        contributions.put("Thermal & Slope", (termTemp + termThermalSlope) / total);
        contributions.put("Vibration & Chatter", (termVib + termVibVar) / total);
        contributions.put("Power Residual", termPowerResidual / total);

        return new AnomalyOutput(anomalyScore, distance, contributions);
    }
}
