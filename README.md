# Edge AI-Based Water Treatment Plant Pump Monitoring System

A complete local desktop SCADA and Edge-AI monitoring application for water treatment plant centrifugal pumps, built with **Java 21**, **JavaFX**, **SQLite**, **jSerialComm**, and **ESP32** firmware.

---

## Key Features

- **Real-Time Industrial JavaFX Dashboard**:
  - Live KPI tiles for Supply Voltage (V), Motor Current (A), Active & Apparent Power (W / VA), Motor Temperature (°C), Vibration RMS (mm/s), and Pump Health (%).
  - 5 real-time sliding-window charts (Voltage, Current, Power, Motor Temperature, Vibration).
  - Live Alert Notification feed distinguishing `[ANOMALY]` warnings from `[CONFIRMED FAULT]` alerts.
- **Explainable Local Edge AI Engine (`com.wtp.pump.ai`)**:
  - **Preprocessing & Feature Extraction**: Physical bounds check, frozen-sensor detection, EWMA noise smoothing, sliding-window variance (`stdI`, `stdVib`), thermal rise slope (`dT/dt`), active-power model residual, and adaptive Z-score normalization (Welford's online baseline).
  - **Anomaly Detection**: Weighted multivariate standardized distance mapped to `[0.0, 1.0]` anomaly score with per-feature attribution weights.
  - **Fault Classification**: Supports `Normal Operation`, `Overheating Indication`, `Abnormal Vibration`, `Overcurrent Indication`, `Undervoltage Indication`, `Unusual Power Consumption`, and `Abnormal Sensor Readings`, explicitly separating early statistical anomalies from confirmed physical faults.
- **ESP32 Integration + Pre-Hardware Simulator (`com.wtp.pump.io`)**:
  - `jSerialComm` USB-UART receiver with XOR checksum verification (`SensorFrameParser`), live COM port selection, connection status indicator, and error counters.
  - Built-in physics-informed simulator with 8 scenarios (Normal, Gradual Overheating, Bearing/Cavitation Vibration, Impeller Jam Overcurrent, Grid Undervoltage, Dry-Run Unusual Power, Faulty Sensor `-127°C`, Auto Demo Cycle).
- **Local SQLite Persistence (`com.wtp.pump.db`)**:
  - 4 normalized tables: `sensor_readings`, `pump_fault_records`, `pump_performance_history`, and `system_settings`.
  - Historical performance graphs, searchable sensor log with CSV export, and filterable/acknowledgeable fault records.
- **Java Data Structures (`com.wtp.pump.datastructures`)**:
  - `Queue<SensorReading>` for incoming producer-consumer telemetry ingestion.
  - `ArrayList<SensorReading>` for bounded ordered history analytics.
  - `HashMap<String, Double>` and `HashMap<FaultType, FaultStats>` for O(1) live telemetry and fault summaries.

---

## Project Structure

```text
WaterTreatment/
├── pom.xml
├── README.md
├── docs/
│   └── HARDWARE_AND_SAFETY.md
├── esp32/
│   └── pump_monitor_esp32/
│       └── pump_monitor_esp32.ino
└── src/
    ├── main/
    │   ├── java/com/wtp/pump/
    │   │   ├── Launcher.java
    │   │   ├── PumpMonitorApp.java
    │   │   ├── ai/          (EdgeAiEngine, DataPreprocessor, AnomalyDetector, FaultClassifier, PumpHealthEstimator, FeatureVector)
    │   │   ├── datastructures/ (TelemetryBufferManager)
    │   │   ├── db/          (DatabaseManager, PumpRepository)
    │   │   ├── io/          (MonitoringCoordinator, SerialPortService, SensorFrameParser, PumpSimulatorService)
    │   │   ├── model/       (SensorReading, AiAnalysisResult, FaultRecord, PerformanceSnapshot, SystemSettings, enums)
    │   │   └── ui/          (DashboardView, HistoryAndFaultsView, SettingsAndHardwareView)
    │   └── resources/styles/industrial-theme.css
    └── test/
        └── java/com/wtp/pump/ (Unit tests for Edge AI, Parser, Buffer, and SQLite Repository)
```

---

## Importing & Running in Eclipse IDE (Windows)

1. Open **Eclipse IDE for Java Developers** (JDK 21+ configured).
2. Click **File → Import… → Maven → Existing Maven Projects**.
3. Browse to this folder (`WaterTreatment`) and ensure `pom.xml` is checked, then click **Finish**.
4. Wait for Eclipse `m2e` to resolve dependencies (`JavaFX 21.0.5`, `sqlite-jdbc 3.47.1.0`, `jSerialComm 2.11.0`, `JUnit 5`).
5. Right-click `src/main/java/com/wtp/pump/Launcher.java` → **Run As → Java Application**.
   - *(Using `Launcher.java` avoids needing manual JavaFX `--module-path` VM arguments in Eclipse.)*

Alternatively, from a Maven CLI:
```bash
mvn test
mvn javafx:run
```

---

## ESP32 Setup

1. Open `esp32/pump_monitor_esp32/pump_monitor_esp32.ino` in Arduino IDE.
2. Install `OneWire` and `DallasTemperature` libraries via Arduino Library Manager.
3. Read [docs/HARDWARE_AND_SAFETY.md](docs/HARDWARE_AND_SAFETY.md) before wiring sensors (uncomment `#define BENCH_LOW_VOLTAGE_TEST` for dry-run serial testing without sensors).
4. Upload to ESP32, switch the Java app header **Source** dropdown to `ESP32 Serial`, select the `COM` port, and click **Connect ESP32**.
