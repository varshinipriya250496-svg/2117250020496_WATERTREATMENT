package com.wtp.pump.ai;

import com.wtp.pump.model.DetectionSeverity;
import com.wtp.pump.model.FaultType;
import com.wtp.pump.model.OperatingState;
import com.wtp.pump.model.SystemSettings;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * Explainable local fault classifier combining normalized prototype evidence with
 * physical domain constraints and temporal persistence filtering.
 *
 * Clearly distinguishes early statistical/behavioral anomalies (ANOMALY_DETECTED)
 * from confirmed physical pump faults (CONFIRMED_FAULT).
 */
public class FaultClassifier {

    public record ClassificationOutput(
            OperatingState operatingState,
            DetectionSeverity severity,
            FaultType primaryFault,
            List<FaultType> secondaryFaults,
            double confidencePercent,
            String diagnosticSummary,
            String recommendedAction,
            int consecutiveAbnormalSamples
    ) {
    }

    private int consecutiveAbnormalCount = 0;
    private FaultType lastCandidateFault = FaultType.NORMAL;
    private int sameFaultStreak = 0;

    public synchronized void reset() {
        consecutiveAbnormalCount = 0;
        lastCandidateFault = FaultType.NORMAL;
        sameFaultStreak = 0;
    }

    public synchronized ClassificationOutput classify(
            FeatureVector fv,
            AnomalyDetector.AnomalyOutput anomaly,
            SystemSettings settings) {

        // 1. Sensor Integrity Guard (never blame physical pump if sensor itself is invalid/frozen)
        if (!fv.sensorValid() || fv.sensorFrozen()) {
            consecutiveAbnormalCount++;
            sameFaultStreak = (lastCandidateFault == FaultType.ABNORMAL_SENSOR) ? sameFaultStreak + 1 : 1;
            lastCandidateFault = FaultType.ABNORMAL_SENSOR;

            DetectionSeverity sev = sameFaultStreak >= 2
                    ? DetectionSeverity.CONFIRMED_FAULT
                    : DetectionSeverity.ANOMALY_DETECTED;

            return new ClassificationOutput(
                    OperatingState.SENSOR_FAULT,
                    sev,
                    FaultType.ABNORMAL_SENSOR,
                    List.of(),
                    94.0,
                    "Sensor integrity issue: " + fv.sensorValidationIssue(),
                    "Inspect ESP32 ADC wiring, probe connector, and power supply before trusting telemetry.",
                    consecutiveAbnormalCount
            );
        }

        // 2. Score each physical fault prototype in normalized feature space [0.0, 1.0+]
        Map<FaultType, Double> faultScores = new EnumMap<>(FaultType.class);

        // Undervoltage evidence
        double undervoltageMargin = (settings.getUndervoltageLimitV() - fv.smoothedVoltageV())
                / Math.max(10.0, settings.getNominalVoltageV() - settings.getUndervoltageLimitV());
        double undervoltageScore = Math.max(
                clamp01(0.45 + 0.55 * undervoltageMargin),
                clamp01((-fv.zVoltage() - 2.2) / 3.0)
        );
        if (fv.smoothedVoltageV() > settings.getUndervoltageLimitV() + 8.0 && fv.zVoltage() > -2.0) {
            undervoltageScore *= 0.25;
        }
        faultScores.put(FaultType.UNDERVOLTAGE, undervoltageScore);

        // Overcurrent evidence (current magnitude + current instability)
        double overcurrentMargin = (fv.smoothedCurrentA() - settings.getNominalCurrentA())
                / Math.max(0.4, settings.getOvercurrentLimitA() - settings.getNominalCurrentA());
        double overcurrentScore = clamp01(0.55 * overcurrentMargin + 0.30 * Math.max(0.0, fv.zCurrent() - 1.5) / 3.0
                + 0.20 * clamp01(fv.stdCurrentA() / 0.8));
        if (fv.smoothedCurrentA() < settings.getNominalCurrentA() + 0.45 && fv.stdCurrentA() < 0.55) {
            overcurrentScore *= 0.25;
        }
        faultScores.put(FaultType.OVERCURRENT, overcurrentScore);

        // Overheating evidence (absolute casing temp + rising thermal slope dT/dt)
        double tempWarn = settings.getWarningTemperatureC();
        double tempMax = settings.getMaxTemperatureC();
        double tempRatio = (fv.smoothedTemperatureC() - 42.0) / Math.max(5.0, tempMax - 42.0);
        double slopeEvidence = clamp01(Math.max(0.0, fv.thermalSlopeCPerMin()) / 6.0);
        double overheatingScore = clamp01(0.65 * tempRatio + 0.35 * slopeEvidence);
        if (fv.smoothedTemperatureC() < tempWarn - 4.0 && fv.thermalSlopeCPerMin() < 2.5) {
            overheatingScore *= 0.25;
        }
        faultScores.put(FaultType.OVERHEATING, overheatingScore);

        // Abnormal vibration evidence (RMS vibration + vibration chatter variance)
        double vibWarn = settings.getWarningVibrationMmPerS();
        double vibMax = settings.getMaxVibrationMmPerS();
        double vibRatio = (fv.smoothedVibrationMmPerS() - 1.3) / Math.max(0.5, vibMax - 1.3);
        double vibChatter = clamp01(fv.stdVibrationMmPerS() / 0.75);
        double vibrationScore = clamp01(0.68 * vibRatio + 0.32 * vibChatter);
        if (fv.smoothedVibrationMmPerS() < vibWarn - 0.35 && fv.stdVibrationMmPerS() < 0.40) {
            vibrationScore *= 0.25;
        }
        faultScores.put(FaultType.ABNORMAL_VIBRATION, vibrationScore);

        // Unusual power consumption evidence (large residual or abnormal power ratio without pure V sag)
        double nominalPower = Math.max(100.0, settings.getNominalPowerWatts());
        double residualPct = Math.abs(fv.powerResidualWatts()) / nominalPower;
        double unusualPowerScore = clamp01((residualPct - 0.14) / 0.30);
        // Dry-run detection: voltage is healthy, current & power dropped significantly below 60% nominal
        boolean dryRunSignature = fv.smoothedVoltageV() > settings.getUndervoltageLimitV()
                && fv.powerRatioToNominal() < 0.62
                && fv.smoothedVoltageV() > 150.0;
        if (dryRunSignature) {
            unusualPowerScore = Math.max(unusualPowerScore, clamp01(0.70 + (0.62 - fv.powerRatioToNominal())));
        }
        faultScores.put(FaultType.UNUSUAL_POWER, unusualPowerScore);

        // Rank candidate faults above minimal evidence threshold (0.38)
        List<Map.Entry<FaultType, Double>> ranked = faultScores.entrySet().stream()
                .filter(e -> e.getValue() >= 0.38)
                .sorted(Map.Entry.<FaultType, Double>comparingByValue(Comparator.reverseOrder()))
                .toList();

        boolean isAnomalous = anomaly.anomalyScore() >= settings.getAnomalyScoreThreshold() || !ranked.isEmpty();

        if (!isAnomalous) {
            consecutiveAbnormalCount = 0;
            sameFaultStreak = 0;
            lastCandidateFault = FaultType.NORMAL;
            double normalConfidence = clampPercent((1.0 - anomaly.anomalyScore()) * 100.0);
            return new ClassificationOutput(
                    OperatingState.NORMAL,
                    DetectionSeverity.NONE,
                    FaultType.NORMAL,
                    List.of(),
                    normalConfidence,
                    String.format("Nominal pump operation (Anomaly Score %.2f, Health %.1f%%).",
                            anomaly.anomalyScore(), (1.0 - anomaly.anomalyScore()) * 100.0),
                    "No corrective action required. Continue routine monitoring.",
                    0
            );
        }

        FaultType primary = ranked.isEmpty() ? inferDominantFaultFromContributions(fv) : ranked.get(0).getKey();
        double primaryScore = ranked.isEmpty() ? anomaly.anomalyScore() : ranked.get(0).getValue();

        List<FaultType> secondaries = new ArrayList<>();
        for (int i = 1; i < ranked.size(); i++) {
            secondaries.add(ranked.get(i).getKey());
        }

        consecutiveAbnormalCount++;
        sameFaultStreak = (primary == lastCandidateFault) ? sameFaultStreak + 1 : 1;
        lastCandidateFault = primary;

        // 3. Distinguish Early Anomaly vs Confirmed Physical Pump Fault
        boolean hardLimitBreach = isHardPhysicalLimitBreached(fv, settings);
        boolean sustained = consecutiveAbnormalCount >= settings.getFaultPersistenceSamples()
                && anomaly.anomalyScore() >= settings.getFaultScoreThreshold();
        boolean corroboratedCritical = hardLimitBreach && (sameFaultStreak >= 2 || secondaries.size() >= 1);

        DetectionSeverity severity;
        OperatingState operatingState;
        if (sustained || corroboratedCritical) {
            severity = DetectionSeverity.CONFIRMED_FAULT;
            operatingState = OperatingState.FAULT_CRITICAL;
        } else {
            severity = DetectionSeverity.ANOMALY_DETECTED;
            operatingState = OperatingState.ANOMALY_WARNING;
        }

        double confidence = clampPercent(45.0 + 35.0 * primaryScore + 20.0 * Math.min(1.0, sameFaultStreak / 4.0));

        String summary = buildSummary(severity, primary, secondaries, fv, anomaly, consecutiveAbnormalCount);
        String action = buildRecommendation(severity, primary);

        return new ClassificationOutput(
                operatingState,
                severity,
                primary,
                secondaries,
                confidence,
                summary,
                action,
                consecutiveAbnormalCount
        );
    }

    private boolean isHardPhysicalLimitBreached(FeatureVector fv, SystemSettings s) {
        return fv.smoothedTemperatureC() >= s.getMaxTemperatureC()
                || fv.smoothedVibrationMmPerS() >= s.getMaxVibrationMmPerS()
                || fv.smoothedCurrentA() >= s.getOvercurrentLimitA()
                || fv.smoothedVoltageV() <= s.getUndervoltageLimitV() - 8.0
                || fv.powerRatioToNominal() <= 0.50
                || fv.powerRatioToNominal() >= 1.42;
    }

    private FaultType inferDominantFaultFromContributions(FeatureVector fv) {
        if (fv.thermalSlopeCPerMin() > 2.5 || fv.zTemperature() > 2.0) return FaultType.OVERHEATING;
        if (fv.zVibration() > 2.0 || fv.stdVibrationMmPerS() > 0.5) return FaultType.ABNORMAL_VIBRATION;
        if (fv.zCurrent() > 2.0 || fv.stdCurrentA() > 0.5) return FaultType.OVERCURRENT;
        if (fv.zVoltage() < -2.0) return FaultType.UNDERVOLTAGE;
        return FaultType.UNUSUAL_POWER;
    }

    private String buildSummary(
            DetectionSeverity severity,
            FaultType primary,
            List<FaultType> secondaries,
            FeatureVector fv,
            AnomalyDetector.AnomalyOutput anomaly,
            int streak) {
        String prefix = severity == DetectionSeverity.CONFIRMED_FAULT
                ? "CONFIRMED PHYSICAL FAULT"
                : "EARLY ANOMALY DETECTED";
        String secText = secondaries.isEmpty() ? "" : " | Secondary: " + secondaries.get(0).getDisplayName();
        return String.format(
                "%s: %s%s (Score %.2f, Streak %d samples, T=%.1f°C, dT/dt=%.1f°C/m, Vib=%.2f mm/s, I=%.2f A, V=%.1f V)",
                prefix, primary.getDisplayName(), secText, anomaly.anomalyScore(), streak,
                fv.smoothedTemperatureC(), fv.thermalSlopeCPerMin(),
                fv.smoothedVibrationMmPerS(), fv.smoothedCurrentA(), fv.smoothedVoltageV()
        );
    }

    private String buildRecommendation(DetectionSeverity severity, FaultType primary) {
        if (severity == DetectionSeverity.ANOMALY_DETECTED) {
            return switch (primary) {
                case OVERHEATING -> "Monitor motor cooling airflow and ambient temperature; prepare load inspection if rise continues.";
                case ABNORMAL_VIBRATION -> "Early mechanical vibration drift detected; schedule bearing and coupling alignment check.";
                case OVERCURRENT -> "Elevated current fluctuation observed; inspect suction screen for partial clogging.";
                case UNDERVOLTAGE -> "Supply voltage dipping toward lower margin; monitor plant bus voltage stability.";
                case UNUSUAL_POWER -> "Power consumption deviates from hydraulic baseline; verify discharge valve and suction head.";
                case ABNORMAL_SENSOR -> "Transient sensor spike detected; verify transducer wiring if it persists.";
                case NORMAL -> "Continue normal monitoring.";
            };
        }
        return switch (primary) {
            case OVERHEATING -> "CRITICAL: Reduce pump load or switch to standby pump; inspect cooling fan and winding insulation.";
            case ABNORMAL_VIBRATION -> "CRITICAL: Isolate pump to prevent bearing seizure or shaft damage; inspect impeller for cavitation.";
            case OVERCURRENT -> "CRITICAL: Check for impeller jam, seized bearing, or phase imbalance; verify thermal overload relay.";
            case UNDERVOLTAGE -> "CRITICAL: Shed non-essential load or transfer to backup feeder; low voltage risks stator burn-out.";
            case UNUSUAL_POWER -> "CRITICAL: Possible dry-running / air-lock or closed discharge valve; verify wet-well water level immediately.";
            case ABNORMAL_SENSOR -> "CRITICAL: Sensor failure confirmed; switch pump monitoring to manual verification and replace sensor.";
            case NORMAL -> "Continue normal monitoring.";
        };
    }

    private static double clamp01(double v) {
        return Math.max(0.0, Math.min(1.0, v));
    }

    private static double clampPercent(double v) {
        return Math.max(5.0, Math.min(99.5, v));
    }
}
