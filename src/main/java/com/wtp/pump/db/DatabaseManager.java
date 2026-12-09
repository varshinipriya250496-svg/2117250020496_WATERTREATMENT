package com.wtp.pump.db;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;

/**
 * Manages the local SQLite database connection and schema initialization.
 */
public class DatabaseManager {

    private final String jdbcUrl;

    public DatabaseManager(Path dbFilePath) {
        try {
            Path parent = dbFilePath.toAbsolutePath().getParent();
            if (parent != null) {
                Files.createDirectories(parent);
            }
        } catch (IOException e) {
            throw new IllegalStateException("Failed to create database directory for " + dbFilePath, e);
        }
        this.jdbcUrl = "jdbc:sqlite:" + dbFilePath.toAbsolutePath();
        initializeSchema();
    }

    public Connection getConnection() throws SQLException {
        Connection conn = DriverManager.getConnection(jdbcUrl);
        try (Statement stmt = conn.createStatement()) {
            stmt.execute("PRAGMA journal_mode=WAL;");
            stmt.execute("PRAGMA synchronous=NORMAL;");
            stmt.execute("PRAGMA busy_timeout=3000;");
        }
        return conn;
    }

    private void initializeSchema() {
        String createSensorReadings = """
                CREATE TABLE IF NOT EXISTS sensor_readings (
                    id INTEGER PRIMARY KEY AUTOINCREMENT,
                    timestamp_ms INTEGER NOT NULL,
                    timestamp_iso TEXT NOT NULL,
                    voltage_v REAL NOT NULL,
                    current_a REAL NOT NULL,
                    temperature_c REAL NOT NULL,
                    vibration_mm_s REAL NOT NULL,
                    power_w REAL NOT NULL,
                    apparent_power_va REAL NOT NULL,
                    power_factor REAL NOT NULL,
                    source TEXT NOT NULL,
                    raw_frame TEXT
                );
                """;

        String createSensorIdx = """
                CREATE INDEX IF NOT EXISTS idx_sensor_readings_ts
                ON sensor_readings (timestamp_ms DESC);
                """;

        String createFaultRecords = """
                CREATE TABLE IF NOT EXISTS pump_fault_records (
                    id INTEGER PRIMARY KEY AUTOINCREMENT,
                    timestamp_ms INTEGER NOT NULL,
                    timestamp_iso TEXT NOT NULL,
                    fault_type TEXT NOT NULL,
                    severity TEXT NOT NULL,
                    anomaly_score REAL NOT NULL,
                    confidence_pct REAL NOT NULL,
                    health_pct REAL NOT NULL,
                    voltage_v REAL NOT NULL,
                    current_a REAL NOT NULL,
                    temperature_c REAL NOT NULL,
                    vibration_mm_s REAL NOT NULL,
                    power_w REAL NOT NULL,
                    explanation TEXT NOT NULL,
                    recommended_action TEXT NOT NULL,
                    acknowledged INTEGER NOT NULL DEFAULT 0
                );
                """;

        String createFaultIdx = """
                CREATE INDEX IF NOT EXISTS idx_fault_records_ts
                ON pump_fault_records (timestamp_ms DESC);
                """;

        String createPerformanceHistory = """
                CREATE TABLE IF NOT EXISTS pump_performance_history (
                    id INTEGER PRIMARY KEY AUTOINCREMENT,
                    timestamp_ms INTEGER NOT NULL,
                    timestamp_iso TEXT NOT NULL,
                    avg_voltage_v REAL NOT NULL,
                    avg_current_a REAL NOT NULL,
                    avg_temperature_c REAL NOT NULL,
                    avg_vibration_mm_s REAL NOT NULL,
                    avg_power_w REAL NOT NULL,
                    peak_power_w REAL NOT NULL,
                    avg_health_pct REAL NOT NULL,
                    estimated_energy_wh REAL NOT NULL,
                    sample_count INTEGER NOT NULL,
                    anomaly_count INTEGER NOT NULL,
                    confirmed_fault_count INTEGER NOT NULL
                );
                """;

        String createPerfIdx = """
                CREATE INDEX IF NOT EXISTS idx_perf_history_ts
                ON pump_performance_history (timestamp_ms DESC);
                """;

        String createSystemSettings = """
                CREATE TABLE IF NOT EXISTS system_settings (
                    setting_key TEXT PRIMARY KEY,
                    setting_value TEXT NOT NULL,
                    updated_at_iso TEXT NOT NULL
                );
                """;

        try (Connection conn = getConnection(); Statement stmt = conn.createStatement()) {
            stmt.execute(createSensorReadings);
            stmt.execute(createSensorIdx);
            stmt.execute(createFaultRecords);
            stmt.execute(createFaultIdx);
            stmt.execute(createPerformanceHistory);
            stmt.execute(createPerfIdx);
            stmt.execute(createSystemSettings);
        } catch (SQLException e) {
            throw new IllegalStateException("Failed to initialize SQLite schema", e);
        }
    }
}
