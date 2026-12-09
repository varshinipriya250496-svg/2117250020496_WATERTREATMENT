package com.wtp.pump;

import com.wtp.pump.datastructures.TelemetryBufferManager;
import com.wtp.pump.model.AiAnalysisResult;
import com.wtp.pump.model.DetectionSeverity;
import com.wtp.pump.model.FaultType;
import com.wtp.pump.model.OperatingState;
import com.wtp.pump.model.SensorReading;
import com.wtp.pump.model.TelemetrySource;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class TelemetryBufferManagerTest {

    @Test
    void managesQueueArrayListAndHashMapsCorrectly() {
        TelemetryBufferManager mgr = new TelemetryBufferManager(32, 60);

        SensorReading r1 = SensorReading.create(Instant.now(), 230.0, 4.1, 40.0, 1.1, 0.86, TelemetrySource.SIMULATION, "f1");
        SensorReading r2 = SensorReading.create(Instant.now(), 231.0, 4.2, 41.0, 1.2, 0.86, TelemetrySource.SIMULATION, "f2");

        assertTrue(mgr.enqueueReading(r1));
        assertTrue(mgr.enqueueReading(r2));
        assertEquals(2, mgr.getQueueDepth());

        SensorReading polled = mgr.pollNextReading();
        assertEquals(r1, polled);
        assertEquals(1, mgr.getQueueDepth());

        AiAnalysisResult ai = new AiAnalysisResult(
                Instant.now(), 95.0, 0.15, 88.0,
                OperatingState.NORMAL, DetectionSeverity.NONE, FaultType.NORMAL,
                List.of(), Map.of(), Map.of(), "ok", "none", 0
        );
        mgr.recordProcessedReading(polled, ai);

        assertEquals(1, mgr.getHistorySize());
        assertEquals(230.0, mgr.getLatestTelemetrySnapshot().get("voltage_v"), 0.01);
        assertEquals(1, mgr.getFaultInfoSnapshot().get(FaultType.NORMAL).getTotalOccurrences());
    }
}
