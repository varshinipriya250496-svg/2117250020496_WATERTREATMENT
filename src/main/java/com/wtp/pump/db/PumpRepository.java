package com.wtp.pump.db;

import com.wtp.pump.model.DetectionSeverity;
import com.wtp.pump.model.FaultRecord;
import com.wtp.pump.model.FaultType;
import com.wtp.pump.model.PerformanceSnapshot;
import com.wtp.pump.model.SensorReading;
import com.wtp.pump.model.SystemSettings;
import com.wtp.pump.model.TelemetrySource;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * SQLite Data Access Object supporting sensor readings, fault/anomaly records,
 * pump performance history, system settings, filtering, and search.
 */
public class PumpRepository {

    private final DatabaseManager db;

    public PumpRepository(DatabaseManager db) {
        this.db = db;
    }

    public long insertSensorReading(SensorReading r) {
        String sql = """
                INSERT INTO sensor_readings (
                    timestamp_ms, timestamp_iso, voltage_v, current_a, temperature_c,
                    vibration_mm_s, power_w, apparent_power_va, power_factor, source, raw_frame
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """;
        try (Connection conn = db.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            ps.setLong(1, r.timestamp().toEpochMilli());
            ps.setString(2, r.timestamp().toString());
            ps.setDouble(3, r.voltageV());
            ps.setDouble(4, r.currentA());
            ps.setDouble(5, r.temperatureC());
            ps.setDouble(6, r.vibrationMmPerS());
            ps.setDouble(7, r.powerWatts());
            ps.setDouble(8, r.apparentPowerVA());
            ps.setDouble(9, r.powerFactor());
            ps.setString(10, r.source().name());
            ps.setString(11, r.rawFrame());
            ps.executeUpdate();
            try (ResultSet keys = ps.getGeneratedKeys()) {
                return keys.next() ? keys.getLong(1) : -1L;
            }
        } catch (SQLException e) {
            throw new IllegalStateException("Failed to insert sensor reading", e);
        }
    }

    public List<SensorReading> searchSensorReadings(
            Instant from,
            Instant to,
            TelemetrySource sourceFilter,
            String searchKeyword,
            int limit) {
        StringBuilder sql = new StringBuilder("""
                SELECT id, timestamp_ms, timestamp_iso, voltage_v, current_a, temperature_c,
                       vibration_mm_s, power_w, apparent_power_va, power_factor, source, raw_frame
                FROM sensor_readings
                WHERE 1=1
                """);
        List<Object> params = new ArrayList<>();

        if (from != null) {
            sql.append(" AND timestamp_ms >= ?");
            params.add(from.toEpochMilli());
        }
        if (to != null) {
            sql.append(" AND timestamp_ms <= ?");
            params.add(to.toEpochMilli());
        }
        if (sourceFilter != null) {
            sql.append(" AND source = ?");
            params.add(sourceFilter.name());
        }
        if (searchKeyword != null && !searchKeyword.isBlank()) {
            sql.append(" AND (timestamp_iso LIKE ? OR source LIKE ? OR COALESCE(raw_frame, '') LIKE ?)");
            String like = "%" + searchKeyword.trim() + "%";
            params.add(like);
            params.add(like);
            params.add(like);
        }
        sql.append(" ORDER BY timestamp_ms DESC LIMIT ?");
        params.add(Math.max(1, limit));

        List<SensorReading> results = new ArrayList<>();
        try (Connection conn = db.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql.toString())) {
            for (int i = 0; i < params.size(); i++) {
                ps.setObject(i + 1, params.get(i));
            }
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    results.add(mapSensorReading(rs));
                }
            }
        } catch (SQLException e) {
            throw new IllegalStateException("Failed to query sensor readings", e);
        }
        return results;
    }

    public long insertFaultRecord(FaultRecord f) {
        String sql = """
                INSERT INTO pump_fault_records (
                    timestamp_ms, timestamp_iso, fault_type, severity, anomaly_score,
                    confidence_pct, health_pct, voltage_v, current_a, temperature_c,
                    vibration_mm_s, power_w, explanation, recommended_action, acknowledged
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """;
        try (Connection conn = db.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            ps.setLong(1, f.timestamp().toEpochMilli());
            ps.setString(2, f.timestamp().toString());
            ps.setString(3, f.faultType().name());
            ps.setString(4, f.severity().name());
            ps.setDouble(5, f.anomalyScore());
            ps.setDouble(6, f.confidencePercent());
            ps.setDouble(7, f.healthScorePercent());
            ps.setDouble(8, f.voltageV());
            ps.setDouble(9, f.currentA());
            ps.setDouble(10, f.temperatureC());
            ps.setDouble(11, f.vibrationMmPerS());
            ps.setDouble(12, f.powerWatts());
            ps.setString(13, f.explanation());
            ps.setString(14, f.recommendedAction());
            ps.setInt(15, f.acknowledged() ? 1 : 0);
            ps.executeUpdate();
            try (ResultSet keys = ps.getGeneratedKeys()) {
                return keys.next() ? keys.getLong(1) : -1L;
            }
        } catch (SQLException e) {
            throw new IllegalStateException("Failed to insert fault record", e);
        }
    }

    public List<FaultRecord> filterFaultRecords(
            FaultType faultTypeFilter,
            DetectionSeverity severityFilter,
            Boolean acknowledgedFilter,
            String keyword,
            int limit) {
        StringBuilder sql = new StringBuilder("""
                SELECT id, timestamp_ms, timestamp_iso, fault_type, severity, anomaly_score,
                       confidence_pct, health_pct, voltage_v, current_a, temperature_c,
                       vibration_mm_s, power_w, explanation, recommended_action, acknowledged
                FROM pump_fault_records
                WHERE 1=1
                """);
        List<Object> params = new ArrayList<>();

        if (faultTypeFilter != null) {
            sql.append(" AND fault_type = ?");
            params.add(faultTypeFilter.name());
        }
        if (severityFilter != null) {
            sql.append(" AND severity = ?");
            params.add(severityFilter.name());
        }
        if (acknowledgedFilter != null) {
            sql.append(" AND acknowledged = ?");
            params.add(acknowledgedFilter ? 1 : 0);
        }
        if (keyword != null && !keyword.isBlank()) {
            sql.append(" AND (explanation LIKE ? OR recommended_action LIKE ? OR fault_type LIKE ? OR timestamp_iso LIKE ?)");
            String like = "%" + keyword.trim() + "%";
            params.add(like);
            params.add(like);
            params.add(like);
            params.add(like);
        }
        sql.append(" ORDER BY timestamp_ms DESC LIMIT ?");
        params.add(Math.max(1, limit));

        List<FaultRecord> results = new ArrayList<>();
        try (Connection conn = db.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql.toString())) {
            for (int i = 0; i < params.size(); i++) {
                ps.setObject(i + 1, params.get(i));
            }
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    results.add(mapFaultRecord(rs));
                }
            }
        } catch (SQLException e) {
            throw new IllegalStateException("Failed to filter fault records", e);
        }
        return results;
    }

    public void acknowledgeFault(long id) {
        String sql = "UPDATE pump_fault_records SET acknowledged = 1 WHERE id = ?";
        try (Connection conn = db.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, id);
            ps.executeUpdate();
        } catch (SQLException e) {
            throw new IllegalStateException("Failed to acknowledge fault " + id, e);
        }
    }

    public void acknowledgeAllFaults() {
        String sql = "UPDATE pump_fault_records SET acknowledged = 1 WHERE acknowledged = 0";
        try (Connection conn = db.getConnection(); Statement stmt = conn.createStatement()) {
            stmt.executeUpdate(sql);
        } catch (SQLException e) {
            throw new IllegalStateException("Failed to acknowledge all faults", e);
        }
    }

    public long insertPerformanceSnapshot(PerformanceSnapshot p) {
        String sql = """
                INSERT INTO pump_performance_history (
                    timestamp_ms, timestamp_iso, avg_voltage_v, avg_current_a, avg_temperature_c,
                    avg_vibration_mm_s, avg_power_w, peak_power_w, avg_health_pct,
                    estimated_energy_wh, sample_count, anomaly_count, confirmed_fault_count
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """;
        try (Connection conn = db.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            ps.setLong(1, p.timestamp().toEpochMilli());
            ps.setString(2, p.timestamp().toString());
            ps.setDouble(3, p.avgVoltageV());
            ps.setDouble(4, p.avgCurrentA());
            ps.setDouble(5, p.avgTemperatureC());
            ps.setDouble(6, p.avgVibrationMmPerS());
            ps.setDouble(7, p.avgPowerWatts());
            ps.setDouble(8, p.peakPowerWatts());
            ps.setDouble(9, p.avgHealthPercent());
            ps.setDouble(10, p.estimatedEnergyWh());
            ps.setInt(11, p.sampleCount());
            ps.setInt(12, p.anomalyCount());
            ps.setInt(13, p.confirmedFaultCount());
            ps.executeUpdate();
            try (ResultSet keys = ps.getGeneratedKeys()) {
                return keys.next() ? keys.getLong(1) : -1L;
            }
        } catch (SQLException e) {
            throw new IllegalStateException("Failed to insert performance snapshot", e);
        }
    }

    public List<PerformanceSnapshot> getPerformanceHistory(int limit) {
        String sql = """
                SELECT id, timestamp_ms, timestamp_iso, avg_voltage_v, avg_current_a, avg_temperature_c,
                       avg_vibration_mm_s, avg_power_w, peak_power_w, avg_health_pct,
                       estimated_energy_wh, sample_count, anomaly_count, confirmed_fault_count
                FROM pump_performance_history
                ORDER BY timestamp_ms DESC
                LIMIT ?
                """;
        List<PerformanceSnapshot> list = new ArrayList<>();
        try (Connection conn = db.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, Math.max(1, limit));
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    list.add(new PerformanceSnapshot(
                            rs.getLong("id"),
                            Instant.ofEpochMilli(rs.getLong("timestamp_ms")),
                            rs.getDouble("avg_voltage_v"),
                            rs.getDouble("avg_current_a"),
                            rs.getDouble("avg_temperature_c"),
                            rs.getDouble("avg_vibration_mm_s"),
                            rs.getDouble("avg_power_w"),
                            rs.getDouble("peak_power_w"),
                            rs.getDouble("avg_health_pct"),
                            rs.getDouble("estimated_energy_wh"),
                            rs.getInt("sample_count"),
                            rs.getInt("anomaly_count"),
                            rs.getInt("confirmed_fault_count")
                    ));
                }
            }
        } catch (SQLException e) {
            throw new IllegalStateException("Failed to fetch performance history", e);
        }
        return list;
    }

    public SystemSettings loadSettings() {
        SystemSettings s = new SystemSettings();
        Map<String, String> raw = new HashMap<>();
        String sql = "SELECT setting_key, setting_value FROM system_settings";
        try (Connection conn = db.getConnection();
             Statement stmt = conn.createStatement();
             ResultSet rs = stmt.executeQuery(sql)) {
            while (rs.next()) {
                raw.put(rs.getString("setting_key"), rs.getString("setting_value"));
            }
        } catch (SQLException e) {
            throw new IllegalStateException("Failed to load system settings", e);
        }

        if (raw.isEmpty()) {
            saveSettings(s);
            return s;
        }

        s.setNominalVoltageV(parseDouble(raw.get("nominalVoltageV"), s.getNominalVoltageV()));
        s.setUndervoltageLimitV(parseDouble(raw.get("undervoltageLimitV"), s.getUndervoltageLimitV()));
        s.setOvervoltageLimitV(parseDouble(raw.get("overvoltageLimitV"), s.getOvervoltageLimitV()));
        s.setNominalCurrentA(parseDouble(raw.get("nominalCurrentA"), s.getNominalCurrentA()));
        s.setOvercurrentLimitA(parseDouble(raw.get("overcurrentLimitA"), s.getOvercurrentLimitA()));
        s.setNominalPowerFactor(parseDouble(raw.get("nominalPowerFactor"), s.getNominalPowerFactor()));
        s.setWarningTemperatureC(parseDouble(raw.get("warningTemperatureC"), s.getWarningTemperatureC()));
        s.setMaxTemperatureC(parseDouble(raw.get("maxTemperatureC"), s.getMaxTemperatureC()));
        s.setWarningVibrationMmPerS(parseDouble(raw.get("warningVibrationMmPerS"), s.getWarningVibrationMmPerS()));
        s.setMaxVibrationMmPerS(parseDouble(raw.get("maxVibrationMmPerS"), s.getMaxVibrationMmPerS()));
        s.setEwmaAlpha(parseDouble(raw.get("ewmaAlpha"), s.getEwmaAlpha()));
        s.setAnomalyScoreThreshold(parseDouble(raw.get("anomalyScoreThreshold"), s.getAnomalyScoreThreshold()));
        s.setFaultScoreThreshold(parseDouble(raw.get("faultScoreThreshold"), s.getFaultScoreThreshold()));
        s.setFaultPersistenceSamples(parseInt(raw.get("faultPersistenceSamples"), s.getFaultPersistenceSamples()));
        s.setSamplingIntervalMs(parseInt(raw.get("samplingIntervalMs"), s.getSamplingIntervalMs()));
        s.setSerialBaudRate(parseInt(raw.get("serialBaudRate"), s.getSerialBaudRate()));
        s.setPreferredComPort(raw.getOrDefault("preferredComPort", s.getPreferredComPort()));
        return s;
    }

    public void saveSettings(SystemSettings s) {
        Map<String, String> entries = new HashMap<>();
        entries.put("nominalVoltageV", Double.toString(s.getNominalVoltageV()));
        entries.put("undervoltageLimitV", Double.toString(s.getUndervoltageLimitV()));
        entries.put("overvoltageLimitV", Double.toString(s.getOvervoltageLimitV()));
        entries.put("nominalCurrentA", Double.toString(s.getNominalCurrentA()));
        entries.put("overcurrentLimitA", Double.toString(s.getOvercurrentLimitA()));
        entries.put("nominalPowerFactor", Double.toString(s.getNominalPowerFactor()));
        entries.put("warningTemperatureC", Double.toString(s.getWarningTemperatureC()));
        entries.put("maxTemperatureC", Double.toString(s.getMaxTemperatureC()));
        entries.put("warningVibrationMmPerS", Double.toString(s.getWarningVibrationMmPerS()));
        entries.put("maxVibrationMmPerS", Double.toString(s.getMaxVibrationMmPerS()));
        entries.put("ewmaAlpha", Double.toString(s.getEwmaAlpha()));
        entries.put("anomalyScoreThreshold", Double.toString(s.getAnomalyScoreThreshold()));
        entries.put("faultScoreThreshold", Double.toString(s.getFaultScoreThreshold()));
        entries.put("faultPersistenceSamples", Integer.toString(s.getFaultPersistenceSamples()));
        entries.put("samplingIntervalMs", Integer.toString(s.getSamplingIntervalMs()));
        entries.put("serialBaudRate", Integer.toString(s.getSerialBaudRate()));
        entries.put("preferredComPort", s.getPreferredComPort() == null ? "" : s.getPreferredComPort());

        String sql = """
                INSERT INTO system_settings (setting_key, setting_value, updated_at_iso)
                VALUES (?, ?, ?)
                ON CONFLICT(setting_key) DO UPDATE SET
                    setting_value = excluded.setting_value,
                    updated_at_iso = excluded.updated_at_iso
                """;
        String nowIso = Instant.now().toString();
        try (Connection conn = db.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            conn.setAutoCommit(false);
            for (Map.Entry<String, String> e : entries.entrySet()) {
                ps.setString(1, e.getKey());
                ps.setString(2, e.getValue());
                ps.setString(3, nowIso);
                ps.addBatch();
            }
            ps.executeBatch();
            conn.commit();
        } catch (SQLException e) {
            throw new IllegalStateException("Failed to save system settings", e);
        }
    }

    public long countReadings() {
        return queryCount("SELECT COUNT(*) FROM sensor_readings");
    }

    public long countFaults(DetectionSeverity severity) {
        if (severity == null) {
            return queryCount("SELECT COUNT(*) FROM pump_fault_records");
        }
        String sql = "SELECT COUNT(*) FROM pump_fault_records WHERE severity = ?";
        try (Connection conn = db.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, severity.name());
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getLong(1) : 0L;
            }
        } catch (SQLException e) {
            throw new IllegalStateException("Failed to count faults", e);
        }
    }

    private long queryCount(String sql) {
        try (Connection conn = db.getConnection();
             Statement stmt = conn.createStatement();
             ResultSet rs = stmt.executeQuery(sql)) {
            return rs.next() ? rs.getLong(1) : 0L;
        } catch (SQLException e) {
            throw new IllegalStateException("Failed to count rows", e);
        }
    }

    private static SensorReading mapSensorReading(ResultSet rs) throws SQLException {
        return new SensorReading(
                rs.getLong("id"),
                Instant.ofEpochMilli(rs.getLong("timestamp_ms")),
                rs.getDouble("voltage_v"),
                rs.getDouble("current_a"),
                rs.getDouble("temperature_c"),
                rs.getDouble("vibration_mm_s"),
                rs.getDouble("power_w"),
                rs.getDouble("apparent_power_va"),
                rs.getDouble("power_factor"),
                TelemetrySource.valueOf(rs.getString("source")),
                rs.getString("raw_frame")
        );
    }

    private static FaultRecord mapFaultRecord(ResultSet rs) throws SQLException {
        return new FaultRecord(
                rs.getLong("id"),
                Instant.ofEpochMilli(rs.getLong("timestamp_ms")),
                FaultType.valueOf(rs.getString("fault_type")),
                DetectionSeverity.valueOf(rs.getString("severity")),
                rs.getDouble("anomaly_score"),
                rs.getDouble("confidence_pct"),
                rs.getDouble("health_pct"),
                rs.getDouble("voltage_v"),
                rs.getDouble("current_a"),
                rs.getDouble("temperature_c"),
                rs.getDouble("vibration_mm_s"),
                rs.getDouble("power_w"),
                rs.getString("explanation"),
                rs.getString("recommended_action"),
                rs.getInt("acknowledged") == 1
        );
    }

    private static double parseDouble(String s, double fallback) {
        if (s == null) return fallback;
        try {
            return Double.parseDouble(s);
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    private static int parseInt(String s, int fallback) {
        if (s == null) return fallback;
        try {
            return Integer.parseInt(s);
        } catch (NumberFormatException e) {
            return fallback;
        }
    }
}
