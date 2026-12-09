package com.wtp.pump.ai;

import com.wtp.pump.model.SensorReading;
import com.wtp.pump.model.SystemSettings;

import java.time.Duration;
import java.util.ArrayDeque;
import java.util.Deque;

/**
 * Handles sensor sanity validation, frozen-ADC detection, EWMA noise filtering,
 * sliding-window feature extraction, and adaptive Z-score normalization.
 */
public class DataPreprocessor {

    private static final int WINDOW_SIZE = 15;
    private static final int FROZEN_THRESHOLD_SAMPLES = 8;

    private static final class OnlineBaseline {
        private long count = 0;
        private double mean;
        private double m2;
        private final double minFloorStd;

        OnlineBaseline(double initialMean, double initialStd, double minFloorStd) {
            this.mean = initialMean;
            this.minFloorStd = minFloorStd;
            this.count = 20; // prior weight anchored to rated nominal pump profile
            this.m2 = initialStd * initialStd * (this.count - 1);
        }

        synchronized void reset(double initialMean, double initialStd) {
            this.count = 20;
            this.mean = initialMean;
            this.m2 = initialStd * initialStd * (this.count - 1);
        }

        synchronized void updateHealthy(double x) {
            // Bounded adaptive learning (capped prior weight at 200 so baseline stays responsive)
            if (count >= 200) {
                count = 150;
                double currentVar = m2 / (count - 1);
                m2 = currentVar * (count - 1);
            }
            count++;
            double delta = x - mean;
            mean += delta / count;
            double delta2 = x - mean;
            m2 += delta * delta2;
        }

        synchronized double getMean() {
            return mean;
        }

        synchronized double getStd() {
            double variance = count > 1 ? (m2 / (count - 1)) : (minFloorStd * minFloorStd);
            return Math.max(minFloorStd, Math.sqrt(Math.max(0.0, variance)));
        }

        synchronized double zScore(double x) {
            return (x - mean) / getStd();
        }
    }

    private final Deque<SensorReading> window = new ArrayDeque<>(WINDOW_SIZE);

    private boolean ewmaInitialized = false;
    private double ewmaV;
    private double ewmaI;
    private double ewmaT;
    private double ewmaVib;
    private double ewmaP;

    private SensorReading lastValidReading;
    private int identicalRawStreak = 0;

    private final OnlineBaseline voltageBaseline;
    private final OnlineBaseline currentBaseline;
    private final OnlineBaseline temperatureBaseline;
    private final OnlineBaseline vibrationBaseline;
    private final OnlineBaseline powerBaseline;

    public DataPreprocessor(SystemSettings settings) {
        this.voltageBaseline = new OnlineBaseline(settings.getNominalVoltageV(), 4.5, 2.5);
        this.currentBaseline = new OnlineBaseline(settings.getNominalCurrentA(), 0.25, 0.15);
        this.temperatureBaseline = new OnlineBaseline(40.0, 3.0, 2.0);
        this.vibrationBaseline = new OnlineBaseline(1.15, 0.22, 0.15);
        this.powerBaseline = new OnlineBaseline(settings.getNominalPowerWatts(), 55.0, 25.0);
    }

    public synchronized void reset(SystemSettings settings) {
        window.clear();
        ewmaInitialized = false;
        lastValidReading = null;
        identicalRawStreak = 0;
        voltageBaseline.reset(settings.getNominalVoltageV(), 4.5);
        currentBaseline.reset(settings.getNominalCurrentA(), 0.25);
        temperatureBaseline.reset(40.0, 3.0);
        vibrationBaseline.reset(1.15, 0.22);
        powerBaseline.reset(settings.getNominalPowerWatts(), 55.0);
    }

    public synchronized FeatureVector preprocessAndExtract(SensorReading reading, SystemSettings settings) {
        String validationIssue = validatePhysicalBounds(reading);
        boolean valid = validationIssue == null;

        // Check for frozen/stuck ADC readings across consecutive samples
        boolean frozen = false;
        if (valid && lastValidReading != null) {
            boolean sameValues = Math.abs(reading.voltageV() - lastValidReading.voltageV()) < 1e-4
                    && Math.abs(reading.currentA() - lastValidReading.currentA()) < 1e-4
                    && Math.abs(reading.temperatureC() - lastValidReading.temperatureC()) < 1e-4
                    && Math.abs(reading.vibrationMmPerS() - lastValidReading.vibrationMmPerS()) < 1e-4;
            if (sameValues && reading.voltageV() > 10.0) {
                identicalRawStreak++;
            } else {
                identicalRawStreak = 0;
            }
            if (identicalRawStreak >= FROZEN_THRESHOLD_SAMPLES) {
                frozen = true;
                validationIssue = "Frozen sensor stream: identical telemetry values across "
                        + identicalRawStreak + " consecutive frames";
            }
        }

        if (!valid) {
            return new FeatureVector(
                    reading.voltageV(), reading.currentA(), reading.temperatureC(),
                    reading.vibrationMmPerS(), reading.powerWatts(),
                    ewmaInitialized ? ewmaV : sanitize(reading.voltageV()),
                    ewmaInitialized ? ewmaI : sanitize(reading.currentA()),
                    ewmaInitialized ? ewmaT : sanitize(reading.temperatureC()),
                    ewmaInitialized ? ewmaVib : sanitize(reading.vibrationMmPerS()),
                    ewmaInitialized ? ewmaP : sanitize(reading.powerWatts()),
                    0, 0, 0, 0, 0, 0, 0,
                    0, 0, 0, 0, 0,
                    false, false, validationIssue
            );
        }

        lastValidReading = reading;

        // Apply EWMA smoothing to suppress transient ADC noise
        double alpha = Math.max(0.05, Math.min(0.95, settings.getEwmaAlpha()));
        if (!ewmaInitialized) {
            ewmaV = reading.voltageV();
            ewmaI = reading.currentA();
            ewmaT = reading.temperatureC();
            ewmaVib = reading.vibrationMmPerS();
            ewmaP = reading.powerWatts();
            ewmaInitialized = true;
        } else {
            ewmaV = alpha * reading.voltageV() + (1.0 - alpha) * ewmaV;
            ewmaI = alpha * reading.currentA() + (1.0 - alpha) * ewmaI;
            ewmaT = alpha * reading.temperatureC() + (1.0 - alpha) * ewmaT;
            ewmaVib = alpha * reading.vibrationMmPerS() + (1.0 - alpha) * ewmaVib;
            ewmaP = alpha * reading.powerWatts() + (1.0 - alpha) * ewmaP;
        }

        if (window.size() >= WINDOW_SIZE) {
            window.removeFirst();
        }
        window.addLast(reading);

        double stdV = computeStd(window.stream().mapToDouble(SensorReading::voltageV).toArray());
        double stdI = computeStd(window.stream().mapToDouble(SensorReading::currentA).toArray());
        double stdVib = computeStd(window.stream().mapToDouble(SensorReading::vibrationMmPerS).toArray());
        double stdP = computeStd(window.stream().mapToDouble(SensorReading::powerWatts).toArray());

        double thermalSlopeCPerMin = computeThermalSlopeCPerMin();

        // Expected power from nominal rated efficiency & voltage scaling
        double expectedPower = settings.getNominalPowerWatts()
                * (ewmaV / Math.max(1.0, settings.getNominalVoltageV()));
        double powerResidual = ewmaP - expectedPower;
        double powerRatio = ewmaP / Math.max(1.0, settings.getNominalPowerWatts());

        double zV = voltageBaseline.zScore(ewmaV);
        double zI = currentBaseline.zScore(ewmaI);
        double zT = temperatureBaseline.zScore(ewmaT);
        double zVib = vibrationBaseline.zScore(ewmaVib);
        double zP = powerBaseline.zScore(ewmaP);

        return new FeatureVector(
                reading.voltageV(),
                reading.currentA(),
                reading.temperatureC(),
                reading.vibrationMmPerS(),
                reading.powerWatts(),
                ewmaV,
                ewmaI,
                ewmaT,
                ewmaVib,
                ewmaP,
                stdV,
                stdI,
                stdVib,
                stdP,
                thermalSlopeCPerMin,
                powerResidual,
                powerRatio,
                zV,
                zI,
                zT,
                zVib,
                zP,
                true,
                frozen,
                validationIssue
        );
    }

    /**
     * Updates the adaptive healthy baseline only when the Edge AI confirms nominal operation.
     */
    public synchronized void reinforceHealthyBaseline(SensorReading reading) {
        if (validatePhysicalBounds(reading) != null) {
            return;
        }
        voltageBaseline.updateHealthy(reading.voltageV());
        currentBaseline.updateHealthy(reading.currentA());
        temperatureBaseline.updateHealthy(reading.temperatureC());
        vibrationBaseline.updateHealthy(reading.vibrationMmPerS());
        powerBaseline.updateHealthy(reading.powerWatts());
    }

    private String validatePhysicalBounds(SensorReading r) {
        if (r == null) {
            return "Null sensor reading";
        }
        if (Double.isNaN(r.voltageV()) || Double.isInfinite(r.voltageV())
                || Double.isNaN(r.currentA()) || Double.isInfinite(r.currentA())
                || Double.isNaN(r.temperatureC()) || Double.isInfinite(r.temperatureC())
                || Double.isNaN(r.vibrationMmPerS()) || Double.isInfinite(r.vibrationMmPerS())) {
            return "Non-numeric sensor sample (NaN/Infinity)";
        }
        if (r.voltageV() < 0.0 || r.voltageV() > 450.0) {
            return String.format("Voltage reading out of physical transducer range (%.2f V)", r.voltageV());
        }
        if (r.currentA() < 0.0 || r.currentA() > 50.0) {
            return String.format("Current reading out of physical CT range (%.2f A)", r.currentA());
        }
        if (r.temperatureC() <= -40.0 || r.temperatureC() > 150.0) {
            // Includes DS18B20 disconnected fault code (-127 C) or open-circuit NTC
            return String.format("Temperature sensor fault / open-circuit value (%.2f °C)", r.temperatureC());
        }
        if (r.vibrationMmPerS() < 0.0 || r.vibrationMmPerS() > 35.0) {
            return String.format("Vibration accelerometer value out of physical range (%.2f mm/s)", r.vibrationMmPerS());
        }
        return null;
    }

    private double computeThermalSlopeCPerMin() {
        if (window.size() < 4) {
            return 0.0;
        }
        SensorReading first = window.peekFirst();
        SensorReading last = window.peekLast();
        if (first == null || last == null) {
            return 0.0;
        }
        double minutes = Math.max(1.0 / 60.0, Duration.between(first.timestamp(), last.timestamp()).toMillis() / 60000.0);
        return (last.temperatureC() - first.temperatureC()) / minutes;
    }

    private static double computeStd(double[] values) {
        if (values.length < 2) {
            return 0.0;
        }
        double mean = 0.0;
        for (double v : values) {
            mean += v;
        }
        mean /= values.length;
        double sumSq = 0.0;
        for (double v : values) {
            double d = v - mean;
            sumSq += d * d;
        }
        return Math.sqrt(sumSq / (values.length - 1));
    }

    private static double sanitize(double v) {
        return Double.isFinite(v) ? v : 0.0;
    }
}
