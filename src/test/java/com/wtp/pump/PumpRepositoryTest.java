package com.wtp.pump;

import com.wtp.pump.db.DatabaseManager;
import com.wtp.pump.db.PumpRepository;
import com.wtp.pump.model.DetectionSeverity;
import com.wtp.pump.model.FaultRecord;
import com.wtp.pump.model.FaultType;
import com.wtp.pump.model.PerformanceSnapshot;
import com.wtp.pump.model.SensorReading;
import com.wtp.pump.model.SystemSettings;
import com.wtp.pump.model.TelemetrySource;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.time.Instant;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class PumpRepositoryTest {

    @Test
    void persistsAndQueriesAllFourSqliteTables(@TempDir Path tempDir) {
        DatabaseManager db = new DatabaseManager(tempDir.resolve("test_pump.db"));
        PumpRepository repo = new PumpRepository(db);

        // 1. Settings
        SystemSettings s = repo.loadSettings();
        s.setNominalVoltageV(235.0);
        repo.saveSettings(s);
        assertEquals(235.0, repo.loadSettings().getNominalVoltageV(), 0.01);

        // 2. Sensor readings
        SensorReading r = SensorReading.create(Instant.now(), 234.5, 4.15, 41.0, 1.12, 0.86, TelemetrySource.ESP32_SERIAL, "$WTP,TEST");
        long rId = repo.insertSensorReading(r);
        assertTrue(rId > 0);
        List<SensorReading> foundReadings = repo.searchSensorReadings(null, null, TelemetrySource.ESP32_SERIAL, "WTP,TEST", 10);
        assertEquals(1, foundReadings.size());

        // 3. Fault records + filter + acknowledge
        FaultRecord f = new FaultRecord(
                0L, Instant.now(), FaultType.OVERHEATING, DetectionSeverity.CONFIRMED_FAULT,
                0.85, 92.0, 58.0, 230.0, 4.6, 70.0, 1.3, 910.0,
                "Overheating test", "Inspect cooling fan", false
        );
        long fId = repo.insertFaultRecord(f);
        assertTrue(fId > 0);
        List<FaultRecord> unack = repo.filterFaultRecords(FaultType.OVERHEATING, DetectionSeverity.CONFIRMED_FAULT, false, "cooling", 10);
        assertEquals(1, unack.size());
        repo.acknowledgeFault(fId);
        assertEquals(0, repo.filterFaultRecords(FaultType.OVERHEATING, DetectionSeverity.CONFIRMED_FAULT, false, null, 10).size());

        // 4. Performance snapshots
        PerformanceSnapshot snap = new PerformanceSnapshot(0L, Instant.now(), 230.0, 4.2, 42.0, 1.15, 830.0, 860.0, 96.0, 2.5, 10, 0, 0);
        long pId = repo.insertPerformanceSnapshot(snap);
        assertTrue(pId > 0);
        assertEquals(1, repo.getPerformanceHistory(10).size());
    }
}
