package com.wtp.pump.ai;

import com.wtp.pump.model.DetectionSeverity;
import com.wtp.pump.model.SystemSettings;

/**
 * Estimates continuous Pump Health Percentage (0 - 100%) using multi-domain stress penalties
 * and EWMA temporal smoothing to avoid erratic gauge jumps.
 */
public class PumpHealthEstimator {

    private double smoothedHealth = 98.0;
    private boolean initialized = false;

    public synchronized void reset() {
        smoothedHealth = 98.0;
        initialized = false;
    }

    public synchronized double estimateHealth(
            FeatureVector fv,
            AnomalyDetector.AnomalyOutput anomaly,
            FaultClassifier.ClassificationOutput classification,
            SystemSettings settings) {

        if (!fv.sensorValid()) {
            // Preserve previous physical health estimate while marking telemetry degraded
            return Math.max(0.0, Math.min(100.0, smoothedHealth - 2.0));
        }

        double penalty = 0.0;

        // Thermal stress penalty (0 - 30 pts)
        if (fv.smoothedTemperatureC() > 45.0) {
            double thermalSpan = Math.max(5.0, settings.getMaxTemperatureC() - 45.0);
            penalty += Math.min(32.0, 26.0 * Math.max(0.0, (fv.smoothedTemperatureC() - 45.0) / thermalSpan));
        }
        if (fv.thermalSlopeCPerMin() > 1.5) {
            penalty += Math.min(10.0, (fv.thermalSlopeCPerMin() - 1.5) * 1.8);
        }

        // Mechanical vibration penalty (0 - 30 pts)
        if (fv.smoothedVibrationMmPerS() > 1.4) {
            double vibSpan = Math.max(0.5, settings.getMaxVibrationMmPerS() - 1.4);
            penalty += Math.min(32.0, 26.0 * ((fv.smoothedVibrationMmPerS() - 1.4) / vibSpan));
        }

        // Electrical stress penalty (0 - 25 pts)
        double currentOver = Math.max(0.0, fv.smoothedCurrentA() - settings.getNominalCurrentA());
        double currentSpan = Math.max(0.3, settings.getOvercurrentLimitA() - settings.getNominalCurrentA());
        penalty += Math.min(24.0, 18.0 * (currentOver / currentSpan));

        if (fv.smoothedVoltageV() < settings.getUndervoltageLimitV() + 5.0) {
            double vDeficit = (settings.getUndervoltageLimitV() + 5.0 - fv.smoothedVoltageV()) / 25.0;
            penalty += Math.min(20.0, 16.0 * Math.max(0.0, vDeficit));
        }

        // Power anomaly & composite AI score penalty
        penalty += anomaly.anomalyScore() * 18.0;
        if (classification.severity() == DetectionSeverity.CONFIRMED_FAULT) {
            penalty += 12.0;
        }

        double instantHealth = Math.max(0.0, Math.min(100.0, 100.0 - penalty));

        if (!initialized) {
            smoothedHealth = instantHealth;
            initialized = true;
        } else {
            // Asymmetric smoothing: degrades faster than it recovers for industrial safety conservatism
            double alpha = instantHealth < smoothedHealth ? 0.35 : 0.18;
            smoothedHealth = alpha * instantHealth + (1.0 - alpha) * smoothedHealth;
        }
        return Math.round(smoothedHealth * 10.0) / 10.0;
    }
}
