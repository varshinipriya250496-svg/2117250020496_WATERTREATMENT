package com.wtp.pump.io;

import com.wtp.pump.model.SensorReading;
import com.wtp.pump.model.SystemSettings;
import com.wtp.pump.model.TelemetrySource;

import java.time.Instant;
import java.util.Random;

/**
 * Physics-informed local pump telemetry simulator for demonstration and pre-hardware validation.
 * Generates realistic operating profiles and fault progressions rather than arbitrary random values.
 */
public class PumpSimulatorService {

    public enum SimulationScenario {
        NORMAL("Normal Operation"),
        OVERHEATING_RAMP("Gradual Overheating Ramp"),
        ABNORMAL_VIBRATION("Bearing / Cavitation Vibration"),
        OVERCURRENT_JAM("Impeller Jam (Overcurrent)"),
        UNDERVOLTAGE_SAG("Grid Undervoltage Brownout"),
        UNUSUAL_POWER_DRY_RUN("Dry-Run / Air-Lock (Unusual Power)"),
        ABNORMAL_SENSOR_FAULT("Faulty Sensor Reading (-127°C / Spike)"),
        AUTO_DEMO_CYCLE("Auto Demo Cycle (All Conditions)");

        private final String label;

        SimulationScenario(String label) {
            this.label = label;
        }

        public String getLabel() {
            return label;
        }

        @Override
        public String toString() {
            return label;
        }
    }

    private final Random random = new Random(42L);
    private volatile SimulationScenario scenario = SimulationScenario.NORMAL;
    private int tickCount = 0;
    private double simulatedTempC = 39.5;

    public synchronized void setScenario(SimulationScenario scenario) {
        if (scenario != null && scenario != this.scenario) {
            this.scenario = scenario;
            this.tickCount = 0;
            if (scenario == SimulationScenario.NORMAL || scenario == SimulationScenario.OVERHEATING_RAMP) {
                this.simulatedTempC = 40.0;
            }
        }
    }

    public SimulationScenario getScenario() {
        return scenario;
    }

    public synchronized void reset() {
        tickCount = 0;
        simulatedTempC = 39.5;
    }

    public synchronized SensorReading nextReading(SystemSettings settings) {
        tickCount++;
        SimulationScenario active = scenario;
        if (scenario == SimulationScenario.AUTO_DEMO_CYCLE) {
            active = resolveAutoCycleScenario(tickCount);
        }

        double vNominal = settings.getNominalVoltageV();
        double iNominal = settings.getNominalCurrentA();
        double pfNominal = settings.getNominalPowerFactor();

        double voltage = vNominal + gaussian(0.0, 1.3);
        double current = iNominal + gaussian(0.0, 0.08);
        double vibration = 1.12 + Math.abs(gaussian(0.0, 0.09));
        double pf = pfNominal + gaussian(0.0, 0.01);

        switch (active) {
            case NORMAL -> {
                simulatedTempC += (40.5 - simulatedTempC) * 0.12 + gaussian(0.0, 0.15);
            }
            case OVERHEATING_RAMP -> {
                // Realistic thermal buildup (cooling fan blockage / continuous overload)
                double target = Math.min(82.0, 42.0 + tickCount * 1.45);
                simulatedTempC += (target - simulatedTempC) * 0.45 + gaussian(0.0, 0.20);
                current += 0.35 + gaussian(0.0, 0.06);
                vibration += 0.18;
            }
            case ABNORMAL_VIBRATION -> {
                simulatedTempC += (46.0 - simulatedTempC) * 0.10 + gaussian(0.0, 0.18);
                // Cavitation/bearing chatter causes high RMS vibration + high variance
                double burst = (tickCount % 3 == 0) ? 1.15 : 0.45;
                vibration = 3.15 + burst + Math.abs(gaussian(0.0, 0.42));
                current += 0.30 + gaussian(0.0, 0.22);
            }
            case OVERCURRENT_JAM -> {
                simulatedTempC += (57.0 - simulatedTempC) * 0.12 + gaussian(0.0, 0.2);
                double ramp = Math.min(3.4, tickCount * 0.45);
                current = iNominal + ramp + gaussian(0.0, 0.32);
                vibration = 2.25 + Math.abs(gaussian(0.0, 0.22));
                voltage -= 4.0;
                pf = 0.78;
            }
            case UNDERVOLTAGE_SAG -> {
                simulatedTempC += (51.0 - simulatedTempC) * 0.10 + gaussian(0.0, 0.15);
                voltage = settings.getUndervoltageLimitV() - 18.0 + gaussian(0.0, 2.5);
                // Induction motor draws slightly higher current during voltage sag
                current = iNominal * 1.16 + gaussian(0.0, 0.12);
                vibration = 1.55 + Math.abs(gaussian(0.0, 0.14));
            }
            case UNUSUAL_POWER_DRY_RUN -> {
                // Pump running dry / air-locked: voltage normal, current & active power drop drastically
                simulatedTempC += (48.0 - simulatedTempC) * 0.10 + gaussian(0.0, 0.18);
                current = iNominal * 0.42 + gaussian(0.0, 0.18);
                pf = 0.48 + gaussian(0.0, 0.03);
                vibration = 2.05 + Math.abs(gaussian(0.0, 0.35));
            }
            case ABNORMAL_SENSOR_FAULT -> {
                // Simulate DS18B20 open-circuit error (-127 C) alternating with impossible CT spike
                if (tickCount % 4 == 0) {
                    voltage = 620.0; // out of physical bounds
                } else {
                    simulatedTempC = -127.0;
                }
            }
            case AUTO_DEMO_CYCLE -> {
                // handled above
            }
        }

        double clampedPf = Math.max(0.25, Math.min(0.99, pf));
        String simFrame = String.format("SIM,V=%.2f,I=%.2f,T=%.2f,VIB=%.2f,PF=%.2f",
                voltage, current, simulatedTempC, vibration, clampedPf);

        return SensorReading.create(
                Instant.now(),
                round2(voltage),
                round2(current),
                round2(simulatedTempC),
                round2(vibration),
                round2(clampedPf),
                TelemetrySource.SIMULATION,
                simFrame
        );
    }

    private SimulationScenario resolveAutoCycleScenario(int tick) {
        int phase = (tick - 1) % 72;
        if (phase < 12) return SimulationScenario.NORMAL;
        if (phase < 24) return SimulationScenario.OVERHEATING_RAMP;
        if (phase < 34) return SimulationScenario.NORMAL;
        if (phase < 44) return SimulationScenario.ABNORMAL_VIBRATION;
        if (phase < 54) return SimulationScenario.OVERCURRENT_JAM;
        if (phase < 63) return SimulationScenario.UNDERVOLTAGE_SAG;
        return SimulationScenario.UNUSUAL_POWER_DRY_RUN;
    }

    private double gaussian(double mean, double std) {
        return mean + random.nextGaussian() * std;
    }

    private static double round2(double v) {
        return Math.round(v * 100.0) / 100.0;
    }
}
