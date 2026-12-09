package com.wtp.pump.ai;

import com.wtp.pump.model.AiAnalysisResult;
import com.wtp.pump.model.DetectionSeverity;
import com.wtp.pump.model.SensorReading;
import com.wtp.pump.model.SystemSettings;

/**
 * Facade for the local Edge AI pipeline:
 * SensorReading -> DataPreprocessor (Validation + EWMA + Normalization + Feature Extraction)
 *               -> AnomalyDetector (Multivariate Standardized Distance + Attribution)
 *               -> FaultClassifier (Prototype Scoring + Anomaly vs Fault Discrimination)
 *               -> PumpHealthEstimator (Continuous Health Index)
 */
public class EdgeAiEngine {

    private final DataPreprocessor preprocessor;
    private final AnomalyDetector anomalyDetector;
    private final FaultClassifier faultClassifier;
    private final PumpHealthEstimator healthEstimator;

    public EdgeAiEngine(SystemSettings settings) {
        this.preprocessor = new DataPreprocessor(settings);
        this.anomalyDetector = new AnomalyDetector();
        this.faultClassifier = new FaultClassifier();
        this.healthEstimator = new PumpHealthEstimator();
    }

    public synchronized void reset(SystemSettings settings) {
        preprocessor.reset(settings);
        faultClassifier.reset();
        healthEstimator.reset();
    }

    public synchronized AiAnalysisResult analyze(SensorReading reading, SystemSettings settings) {
        FeatureVector fv = preprocessor.preprocessAndExtract(reading, settings);
        AnomalyDetector.AnomalyOutput anomaly = anomalyDetector.evaluate(fv, settings);
        FaultClassifier.ClassificationOutput classification = faultClassifier.classify(fv, anomaly, settings);
        double healthPct = healthEstimator.estimateHealth(fv, anomaly, classification, settings);

        // Adaptive online baseline update only during verified normal operation
        if (classification.severity() == DetectionSeverity.NONE && anomaly.anomalyScore() < 0.30) {
            preprocessor.reinforceHealthyBaseline(reading);
        }

        return new AiAnalysisResult(
                reading.timestamp(),
                healthPct,
                Math.round(anomaly.anomalyScore() * 1000.0) / 1000.0,
                Math.round(classification.confidencePercent() * 10.0) / 10.0,
                classification.operatingState(),
                classification.severity(),
                classification.primaryFault(),
                classification.secondaryFaults(),
                fv.toNormalizedMap(),
                anomaly.featureContributions(),
                classification.diagnosticSummary(),
                classification.recommendedAction(),
                classification.consecutiveAbnormalSamples()
        );
    }
}
