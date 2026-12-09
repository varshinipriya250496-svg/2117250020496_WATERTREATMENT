package com.wtp.pump.model;

import java.time.Instant;
import java.util.Collections;
import java.util.List;
import java.util.Map;

/**
 * Explainable output from the local Edge AI pipeline for a single processed telemetry cycle.
 */
public record AiAnalysisResult(
        Instant timestamp,
        double healthScorePercent,
        double anomalyScore,
        double confidencePercent,
        OperatingState operatingState,
        DetectionSeverity severity,
        FaultType primaryFault,
        List<FaultType> secondaryFaults,
        Map<String, Double> normalizedFeatures,
        Map<String, Double> featureContributions,
        String diagnosticSummary,
        String recommendedAction,
        int consecutiveAbnormalSamples
) {
    public AiAnalysisResult {
        secondaryFaults = secondaryFaults == null ? List.of() : List.copyOf(secondaryFaults);
        normalizedFeatures = normalizedFeatures == null ? Map.of() : Collections.unmodifiableMap(normalizedFeatures);
        featureContributions = featureContributions == null ? Map.of() : Collections.unmodifiableMap(featureContributions);
    }

    public boolean isAbnormal() {
        return severity != DetectionSeverity.NONE;
    }
}
