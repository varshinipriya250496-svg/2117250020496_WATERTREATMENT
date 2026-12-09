package com.wtp.pump;

import com.wtp.pump.ai.EdgeAiEngine;
import com.wtp.pump.model.AiAnalysisResult;
import com.wtp.pump.model.DetectionSeverity;
import com.wtp.pump.model.FaultType;
import com.wtp.pump.model.OperatingState;
import com.wtp.pump.model.SensorReading;
import com.wtp.pump.model.SystemSettings;
import com.wtp.pump.model.TelemetrySource;
import org.junit.jupiter.api.Test;

import java.time.Instant;

import static org.junit.jupiter.api.Assertions.*;

class EdgeAiEngineTest {

    private SensorReading makeReading(Instant ts, double v, double i, double t, double vib, double pf) {
        return SensorReading.create(ts, v, i, t, vib, pf, TelemetrySource.SIMULATION, "test");
    }

    @Test
    void normalOperationRemainsHealthyAndNominal() {
        SystemSettings settings = new SystemSettings();
        EdgeAiEngine engine = new EdgeAiEngine(settings);
        Instant t0 = Instant.now();

        AiAnalysisResult last = null;
        for (int k = 0; k < 6; k++) {
            last = engine.analyze(makeReading(t0.plusSeconds(k), 230.0, 4.2, 40.0, 1.15, 0.86), settings);
        }

        assertNotNull(last);
        assertEquals(DetectionSeverity.NONE, last.severity());
        assertEquals(FaultType.NORMAL, last.primaryFault());
        assertEquals(OperatingState.NORMAL, last.operatingState());
        assertTrue(last.healthScorePercent() >= 85.0);
        assertTrue(last.anomalyScore() < 0.42);
    }

    @Test
    void distinguishesEarlyAnomalyFromConfirmedOverheatingFault() {
        SystemSettings settings = new SystemSettings();
        EdgeAiEngine engine = new EdgeAiEngine(settings);
        Instant t0 = Instant.now();

        // Warm up baseline
        for (int k = 0; k < 4; k++) {
            engine.analyze(makeReading(t0.plusSeconds(k), 230.0, 4.2, 40.0, 1.15, 0.86), settings);
        }

        // First moderate overheating sample -> should be EARLY ANOMALY, not yet CONFIRMED FAULT
        AiAnalysisResult early = engine.analyze(
                makeReading(t0.plusSeconds(5), 230.0, 4.5, 58.0, 1.25, 0.86), settings);
        assertEquals(DetectionSeverity.ANOMALY_DETECTED, early.severity());
        assertEquals(FaultType.OVERHEATING, early.primaryFault());

        // Sustained high temperature across persistence window -> CONFIRMED PHYSICAL FAULT
        AiAnalysisResult confirmed = early;
        for (int k = 6; k <= 12; k++) {
            confirmed = engine.analyze(
                    makeReading(t0.plusSeconds(k), 230.0, 4.7, 72.0 + (k - 6) * 0.8, 1.35, 0.86), settings);
        }
        assertEquals(DetectionSeverity.CONFIRMED_FAULT, confirmed.severity());
        assertEquals(FaultType.OVERHEATING, confirmed.primaryFault());
        assertEquals(OperatingState.FAULT_CRITICAL, confirmed.operatingState());
    }

    @Test
    void detectsAbnormalVibrationOvercurrentUndervoltageAndUnusualPower() {
        SystemSettings settings = new SystemSettings();
        Instant t0 = Instant.now();

        // Abnormal Vibration
        EdgeAiEngine vibEngine = new EdgeAiEngine(settings);
        AiAnalysisResult vibRes = null;
        for (int k = 0; k < 7; k++) {
            vibRes = vibEngine.analyze(makeReading(t0.plusSeconds(k), 230.0, 4.3, 43.0, 4.4 + (k % 2), 0.86), settings);
        }
        assertEquals(FaultType.ABNORMAL_VIBRATION, vibRes.primaryFault());
        assertEquals(DetectionSeverity.CONFIRMED_FAULT, vibRes.severity());

        // Overcurrent
        EdgeAiEngine curEngine = new EdgeAiEngine(settings);
        AiAnalysisResult curRes = null;
        for (int k = 0; k < 7; k++) {
            curRes = curEngine.analyze(makeReading(t0.plusSeconds(k), 228.0, 7.6, 46.0, 1.4, 0.84), settings);
        }
        assertEquals(FaultType.OVERCURRENT, curRes.primaryFault());
        assertEquals(DetectionSeverity.CONFIRMED_FAULT, curRes.severity());

        // Undervoltage
        EdgeAiEngine vEngine = new EdgeAiEngine(settings);
        AiAnalysisResult vRes = null;
        for (int k = 0; k < 7; k++) {
            vRes = vEngine.analyze(makeReading(t0.plusSeconds(k), 182.0, 4.4, 44.0, 1.3, 0.85), settings);
        }
        assertEquals(FaultType.UNDERVOLTAGE, vRes.primaryFault());
        assertEquals(DetectionSeverity.CONFIRMED_FAULT, vRes.severity());

        // Unusual Power (Dry-run: voltage normal, current & PF collapsed)
        EdgeAiEngine pEngine = new EdgeAiEngine(settings);
        AiAnalysisResult pRes = null;
        for (int k = 0; k < 7; k++) {
            pRes = pEngine.analyze(makeReading(t0.plusSeconds(k), 230.0, 1.7, 43.0, 1.4, 0.48), settings);
        }
        assertEquals(FaultType.UNUSUAL_POWER, pRes.primaryFault());
        assertEquals(DetectionSeverity.CONFIRMED_FAULT, pRes.severity());
    }

    @Test
    void flagsOutOfBoundsSensorAsAbnormalSensor() {
        SystemSettings settings = new SystemSettings();
        EdgeAiEngine engine = new EdgeAiEngine(settings);

        AiAnalysisResult res = engine.analyze(
                makeReading(Instant.now(), 230.0, 4.2, -127.0, 1.2, 0.86), settings);
        assertEquals(FaultType.ABNORMAL_SENSOR, res.primaryFault());
        assertEquals(OperatingState.SENSOR_FAULT, res.operatingState());
    }
}
