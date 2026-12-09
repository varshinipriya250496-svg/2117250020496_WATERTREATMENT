package com.wtp.pump.io;

import com.wtp.pump.ai.EdgeAiEngine;
import com.wtp.pump.datastructures.TelemetryBufferManager;
import com.wtp.pump.db.PumpRepository;
import com.wtp.pump.model.AiAnalysisResult;
import com.wtp.pump.model.AlertNotification;
import com.wtp.pump.model.DetectionSeverity;
import com.wtp.pump.model.FaultRecord;
import com.wtp.pump.model.FaultType;
import com.wtp.pump.model.PerformanceSnapshot;
import com.wtp.pump.model.SensorReading;
import com.wtp.pump.model.SystemSettings;
import com.wtp.pump.model.TelemetrySource;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

/**
 * Coordinates telemetry acquisition (Simulation or ESP32 Serial), queue ingestion,
 * Edge AI evaluation, SQLite persistence, and UI listener callbacks.
 */
public class MonitoringCoordinator {

    public record TelemetryUpdateEvent(
            SensorReading reading,
            AiAnalysisResult analysis,
            AlertNotification newAlert
    ) {
    }

    private final PumpRepository repository;
    private final TelemetryBufferManager bufferManager;
    private final EdgeAiEngine aiEngine;
    private final PumpSimulatorService simulatorService;
    private final SerialPortService serialService;

    private volatile SystemSettings settings;
    private volatile TelemetrySource activeSource = TelemetrySource.SIMULATION;
    private volatile boolean monitoringActive = false;

    private final ScheduledExecutorService scheduler = Executors.newScheduledThreadPool(2, r -> {
        Thread t = new Thread(r, "wtp-monitor-worker");
        t.setDaemon(true);
        return t;
    });

    private ScheduledFuture<?> simulationTask;
    private ScheduledFuture<?> processingTask;

    private Consumer<TelemetryUpdateEvent> telemetryListener;
    private Consumer<SerialPortService.ConnectionStatus> serialStatusListener;
    private Consumer<String> serialLogListener;

    // Performance snapshot accumulator
    private final List<SensorReading> perfWindowReadings = new ArrayList<>();
    private final List<AiAnalysisResult> perfWindowResults = new ArrayList<>();
    private double cumulativeEnergyWh = 0.0;

    // Alert/Fault persistence debouncing
    private DetectionSeverity lastPersistedSeverity = DetectionSeverity.NONE;
    private FaultType lastPersistedFault = FaultType.NORMAL;
    private int samplesSinceLastFaultLog = 0;

    public MonitoringCoordinator(PumpRepository repository) {
        this.repository = repository;
        this.settings = repository.loadSettings();
        this.bufferManager = new TelemetryBufferManager(256, 600);
        this.aiEngine = new EdgeAiEngine(settings);
        this.simulatorService = new PumpSimulatorService();
        this.serialService = new SerialPortService();
    }

    public void setTelemetryListener(Consumer<TelemetryUpdateEvent> listener) {
        this.telemetryListener = listener;
    }

    public void setSerialStatusListener(Consumer<SerialPortService.ConnectionStatus> listener) {
        this.serialStatusListener = listener;
    }

    public void setSerialLogListener(Consumer<String> listener) {
        this.serialLogListener = listener;
    }

    public synchronized void startMonitoring() {
        if (monitoringActive) {
            return;
        }
        monitoringActive = true;
        int intervalMs = Math.max(250, settings.getSamplingIntervalMs());

        if (activeSource == TelemetrySource.SIMULATION) {
            startSimulationLoop(intervalMs);
        }

        processingTask = scheduler.scheduleAtFixedRate(
                this::processQueuedReadingsSafely,
                50,
                Math.min(250, intervalMs / 2),
                TimeUnit.MILLISECONDS
        );
    }

    public synchronized void stopMonitoring() {
        monitoringActive = false;
        if (simulationTask != null) {
            simulationTask.cancel(false);
            simulationTask = null;
        }
        if (processingTask != null) {
            processingTask.cancel(false);
            processingTask = null;
        }
    }

    public synchronized void setSourceMode(TelemetrySource source) {
        if (source == null || source == this.activeSource) {
            return;
        }
        this.activeSource = source;
        if (simulationTask != null) {
            simulationTask.cancel(false);
            simulationTask = null;
        }
        if (source == TelemetrySource.SIMULATION) {
            serialService.disconnect(serialStatusListener);
            if (monitoringActive) {
                startSimulationLoop(Math.max(250, settings.getSamplingIntervalMs()));
            }
        }
    }

    public boolean connectSerial(String portName) {
        setSourceMode(TelemetrySource.ESP32_SERIAL);
        boolean ok = serialService.connect(
                portName,
                settings.getSerialBaudRate(),
                settings.getNominalPowerFactor(),
                bufferManager::enqueueReading,
                serialLogListener,
                serialStatusListener
        );
        if (ok) {
            settings.setPreferredComPort(portName);
            repository.saveSettings(settings);
            if (!monitoringActive) {
                startMonitoring();
            }
        }
        return ok;
    }

    public void disconnectSerial() {
        serialService.disconnect(serialStatusListener);
    }

    private void startSimulationLoop(int intervalMs) {
        if (simulationTask != null) {
            simulationTask.cancel(false);
        }
        simulationTask = scheduler.scheduleAtFixedRate(() -> {
            if (!monitoringActive || activeSource != TelemetrySource.SIMULATION) {
                return;
            }
            SensorReading reading = simulatorService.nextReading(settings);
            bufferManager.enqueueReading(reading);
        }, 0, intervalMs, TimeUnit.MILLISECONDS);
    }

    private void processQueuedReadingsSafely() {
        try {
            SensorReading next;
            while ((next = bufferManager.pollNextReading()) != null) {
                processSingleReading(next);
            }
        } catch (Exception ex) {
            if (serialLogListener != null) {
                serialLogListener.accept("Processing error: " + ex.getMessage());
            }
        }
    }

    private synchronized void processSingleReading(SensorReading reading) {
        AiAnalysisResult analysis = aiEngine.analyze(reading, settings);
        bufferManager.recordProcessedReading(reading, analysis);

        long insertedId = repository.insertSensorReading(reading);
        SensorReading persistedReading = insertedId > 0 ? reading.withId(insertedId) : reading;

        // Track energy & periodic 10-sample performance snapshot
        double hoursStep = Math.max(0.25, settings.getSamplingIntervalMs() / 1000.0) / 3600.0;
        cumulativeEnergyWh += reading.powerWatts() * hoursStep;
        perfWindowReadings.add(persistedReading);
        perfWindowResults.add(analysis);
        if (perfWindowReadings.size() >= 10) {
            persistPerformanceSnapshot();
        }

        // Persist fault/anomaly record when abnormal state starts, escalates, or persists
        AlertNotification alert = null;
        if (analysis.isAbnormal()) {
            samplesSinceLastFaultLog++;
            boolean stateChanged = analysis.severity() != lastPersistedSeverity
                    || analysis.primaryFault() != lastPersistedFault;
            boolean periodicReminder = samplesSinceLastFaultLog >= 12;

            if (stateChanged || periodicReminder) {
                FaultRecord record = new FaultRecord(
                        0L,
                        analysis.timestamp(),
                        analysis.primaryFault(),
                        analysis.severity(),
                        analysis.anomalyScore(),
                        analysis.confidencePercent(),
                        analysis.healthScorePercent(),
                        persistedReading.voltageV(),
                        persistedReading.currentA(),
                        persistedReading.temperatureC(),
                        persistedReading.vibrationMmPerS(),
                        persistedReading.powerWatts(),
                        analysis.diagnosticSummary(),
                        analysis.recommendedAction(),
                        false
                );
                repository.insertFaultRecord(record);
                samplesSinceLastFaultLog = 0;

                String title = (analysis.severity() == DetectionSeverity.CONFIRMED_FAULT ? "[CONFIRMED FAULT] " : "[ANOMALY] ")
                        + analysis.primaryFault().getDisplayName();
                alert = new AlertNotification(
                        analysis.timestamp(),
                        analysis.severity(),
                        analysis.primaryFault(),
                        title,
                        analysis.diagnosticSummary(),
                        analysis.anomalyScore(),
                        analysis.confidencePercent()
                );
            }
            lastPersistedSeverity = analysis.severity();
            lastPersistedFault = analysis.primaryFault();
        } else {
            lastPersistedSeverity = DetectionSeverity.NONE;
            lastPersistedFault = FaultType.NORMAL;
            samplesSinceLastFaultLog = 0;
        }

        if (telemetryListener != null) {
            telemetryListener.accept(new TelemetryUpdateEvent(persistedReading, analysis, alert));
        }
    }

    private void persistPerformanceSnapshot() {
        int count = perfWindowReadings.size();
        if (count == 0) return;

        double sumV = 0, sumI = 0, sumT = 0, sumVib = 0, sumP = 0, peakP = 0, sumH = 0;
        int anomalies = 0, faults = 0;

        for (int i = 0; i < count; i++) {
            SensorReading r = perfWindowReadings.get(i);
            AiAnalysisResult a = perfWindowResults.get(i);
            sumV += r.voltageV();
            sumI += r.currentA();
            sumT += r.temperatureC();
            sumVib += r.vibrationMmPerS();
            sumP += r.powerWatts();
            if (r.powerWatts() > peakP) peakP = r.powerWatts();
            sumH += a.healthScorePercent();
            if (a.severity() == DetectionSeverity.ANOMALY_DETECTED) anomalies++;
            if (a.severity() == DetectionSeverity.CONFIRMED_FAULT) faults++;
        }

        PerformanceSnapshot snapshot = new PerformanceSnapshot(
                0L,
                Instant.now(),
                round2(sumV / count),
                round2(sumI / count),
                round2(sumT / count),
                round2(sumVib / count),
                round2(sumP / count),
                round2(peakP),
                round2(sumH / count),
                round2(cumulativeEnergyWh),
                count,
                anomalies,
                faults
        );
        repository.insertPerformanceSnapshot(snapshot);
        perfWindowReadings.clear();
        perfWindowResults.clear();
    }

    public synchronized void updateSettings(SystemSettings updated) {
        this.settings = updated.copy();
        repository.saveSettings(this.settings);
        aiEngine.reset(this.settings);
        if (monitoringActive && activeSource == TelemetrySource.SIMULATION) {
            startSimulationLoop(Math.max(250, this.settings.getSamplingIntervalMs()));
        }
    }

    public synchronized void recalibrateAiBaseline() {
        aiEngine.reset(this.settings);
    }

    public void shutdown() {
        stopMonitoring();
        serialService.disconnect(null);
        scheduler.shutdownNow();
    }

    public SystemSettings getSettings() { return settings; }
    public TelemetrySource getActiveSource() { return activeSource; }
    public boolean isMonitoringActive() { return monitoringActive; }
    public TelemetryBufferManager getBufferManager() { return bufferManager; }
    public PumpSimulatorService getSimulatorService() { return simulatorService; }
    public SerialPortService getSerialService() { return serialService; }
    public PumpRepository getRepository() { return repository; }

    private static double round2(double v) {
        return Math.round(v * 100.0) / 100.0;
    }
}
