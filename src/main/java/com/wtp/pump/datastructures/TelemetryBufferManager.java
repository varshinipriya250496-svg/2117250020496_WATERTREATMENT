package com.wtp.pump.datastructures;

import com.wtp.pump.model.AiAnalysisResult;
import com.wtp.pump.model.DetectionSeverity;
import com.wtp.pump.model.FaultType;
import com.wtp.pump.model.SensorReading;

import java.time.Instant;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.LinkedList;
import java.util.List;
import java.util.Map;
import java.util.Queue;

/**
 * Central in-memory telemetry buffer explicitly utilizing:
 * - {@link Queue} for incoming raw sensor frames awaiting Edge AI processing.
 * - {@link ArrayList} for bounded ordered sensor reading history.
 * - {@link HashMap} for latest sensor/AI metrics and fault statistics lookup.
 */
public class TelemetryBufferManager {

    public static final class FaultStats {
        private int totalOccurrences;
        private int anomalyOccurrences;
        private int confirmedFaultOccurrences;
        private double peakConfidencePercent;
        private Instant lastDetectedAt;

        public synchronized void record(DetectionSeverity severity, double confidencePercent, Instant timestamp) {
            totalOccurrences++;
            if (severity == DetectionSeverity.ANOMALY_DETECTED) {
                anomalyOccurrences++;
            } else if (severity == DetectionSeverity.CONFIRMED_FAULT) {
                confirmedFaultOccurrences++;
            }
            if (confidencePercent > peakConfidencePercent) {
                peakConfidencePercent = confidencePercent;
            }
            lastDetectedAt = timestamp;
        }

        public synchronized int getTotalOccurrences() { return totalOccurrences; }
        public synchronized int getAnomalyOccurrences() { return anomalyOccurrences; }
        public synchronized int getConfirmedFaultOccurrences() { return confirmedFaultOccurrences; }
        public synchronized double getPeakConfidencePercent() { return peakConfidencePercent; }
        public synchronized Instant getLastDetectedAt() { return lastDetectedAt; }
    }

    private final int maxQueueCapacity;
    private final int maxHistoryCapacity;

    // 1. Queue for incoming sensor readings (producer-consumer ingestion buffer)
    private final Queue<SensorReading> incomingQueue = new LinkedList<>();

    // 2. ArrayList for ordered sensor history (time-series window for analytics & charts)
    private final ArrayList<SensorReading> sensorHistory = new ArrayList<>();

    // 3. HashMap for O(1) lookup of latest sensor & derived AI values
    private final HashMap<String, Double> latestTelemetryMap = new HashMap<>();

    // 4. HashMap for fault information and occurrence tracking
    private final HashMap<FaultType, FaultStats> faultInfoMap = new HashMap<>();

    public TelemetryBufferManager(int maxQueueCapacity, int maxHistoryCapacity) {
        this.maxQueueCapacity = Math.max(32, maxQueueCapacity);
        this.maxHistoryCapacity = Math.max(60, maxHistoryCapacity);
        for (FaultType type : FaultType.values()) {
            faultInfoMap.put(type, new FaultStats());
        }
    }

    public synchronized boolean enqueueReading(SensorReading reading) {
        if (reading == null) {
            return false;
        }
        if (incomingQueue.size() >= maxQueueCapacity) {
            incomingQueue.poll(); // drop oldest backlogged frame to keep telemetry real-time
        }
        return incomingQueue.offer(reading);
    }

    public synchronized SensorReading pollNextReading() {
        return incomingQueue.poll();
    }

    public synchronized int getQueueDepth() {
        return incomingQueue.size();
    }

    public synchronized void recordProcessedReading(SensorReading reading, AiAnalysisResult analysis) {
        if (sensorHistory.size() >= maxHistoryCapacity) {
            sensorHistory.remove(0);
        }
        sensorHistory.add(reading);

        latestTelemetryMap.put("voltage_v", reading.voltageV());
        latestTelemetryMap.put("current_a", reading.currentA());
        latestTelemetryMap.put("temperature_c", reading.temperatureC());
        latestTelemetryMap.put("vibration_mm_s", reading.vibrationMmPerS());
        latestTelemetryMap.put("power_w", reading.powerWatts());
        latestTelemetryMap.put("apparent_power_va", reading.apparentPowerVA());
        latestTelemetryMap.put("power_factor", reading.powerFactor());

        if (analysis != null) {
            latestTelemetryMap.put("health_pct", analysis.healthScorePercent());
            latestTelemetryMap.put("anomaly_score", analysis.anomalyScore());
            latestTelemetryMap.put("confidence_pct", analysis.confidencePercent());

            FaultStats stats = faultInfoMap.computeIfAbsent(analysis.primaryFault(), k -> new FaultStats());
            stats.record(analysis.severity(), analysis.confidencePercent(), analysis.timestamp());
        }
    }

    public synchronized List<SensorReading> getSensorHistorySnapshot() {
        return new ArrayList<>(sensorHistory);
    }

    public synchronized List<SensorReading> getRecentReadings(int limit) {
        int size = sensorHistory.size();
        if (size == 0 || limit <= 0) {
            return List.of();
        }
        int from = Math.max(0, size - limit);
        return new ArrayList<>(sensorHistory.subList(from, size));
    }

    public synchronized int getHistorySize() {
        return sensorHistory.size();
    }

    public synchronized Map<String, Double> getLatestTelemetrySnapshot() {
        return new HashMap<>(latestTelemetryMap);
    }

    public synchronized Map<FaultType, FaultStats> getFaultInfoSnapshot() {
        return new EnumMap<>(faultInfoMap);
    }

    public synchronized void clearSession() {
        incomingQueue.clear();
        sensorHistory.clear();
        latestTelemetryMap.clear();
        for (FaultType type : FaultType.values()) {
            faultInfoMap.put(type, new FaultStats());
        }
    }
}
