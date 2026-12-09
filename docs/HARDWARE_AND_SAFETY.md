# Hardware Integration, Isolated Sensing & Electrical Safety Guide

## 1. Electrical Safety Requirements (Mandatory)

Industrial water treatment plant pumps operate on **230 V AC (single-phase) or 415 V AC (three-phase)** power lines with high fault-current capacity, often in damp or wet environments. **Never connect an ESP32 microcontroller, USB cable, or laptop directly to mains voltage or unisolated motor terminals.**

Key safety rules:
1. **Galvanic Isolation**: Every voltage and current measurement channel MUST provide galvanic isolation between the pump power circuit and the ESP32 3.3 V logic/ADC rail.
2. **Low-Voltage Academic Benchtop Rig**: For laboratory demonstration and evaluation, use a **12 V or 24 V low-voltage submersible/centrifugal pump** (or a 12 V AC step-down isolated transformer rig) protected by an inline **fast-blow fuse** and **RCD/ELCB** on the bench power supply.
3. **3.3 V ADC Protection**: Clamp ESP32 ADC pins (`GPIO34`, `GPIO35`, `GPIO32`) with 3.3 V Zener diodes or Schottky clamping diodes (`BAT54S`) to `3V3` and `GND` so transient inductive spikes never damage the microcontroller.
4. **Water & Moisture Ingress**: Use waterproof sensor probes (`DS18B20` stainless steel sheath) and mount electronics inside an IP65-rated enclosure away from wet-well splash zones.

---

## 2. Recommended Isolated Sensing Architecture

| Parameter | Recommended Sensor | Isolation Method | ESP32 Interface |
| :--- | :--- | :--- | :--- |
| **Supply Voltage** | **ZMPT101B** AC Voltage Sensor Module (or 230V:9V step-down PT + precision resistive divider) | Onboard micro-transformer galvanic isolation | Analog `GPIO34` (ADC1_CH6), midpoint biased at ~1.65 V |
| **Motor Current** | **SCT-013-030** Split-Core Current Transformer (non-invasive clip-on) or **ACS712 / ACS724** Hall-effect sensor | Magnetic flux / Hall-effect galvanic isolation (no cut wires for CT) | Analog `GPIO35` (ADC1_CH7) via burden resistor & 1.65 V bias |
| **Motor Temperature** | **DS18B20** Waterproof Digital Probe (mounted with thermal paste onto motor stator casing) | Insulated stainless steel probe & sealed cable | Digital `GPIO4` (1-Wire bus + 4.7 kΩ pull-up to 3.3 V) |
| **Pump Vibration** | **MPU6050 / ADXL345** MEMS Accelerometer (I²C) or conditioned piezo vibration sensor | Non-conductive mounting pad on bearing housing | Analog `GPIO32` (ADC1_CH4) or I²C (`GPIO21`/`GPIO22`) |

---

## 3. ESP32-to-Java Serial Protocol

- **Port**: USB-UART (`CP2102` / `CH340` -> Windows `COMx`)
- **Settings**: `115200` baud, `8` data bits, `1` stop bit, `No` parity (`8N1`)
- **Frame Format** (with XOR checksum verification):
  ```text
  $WTP,V=230.40,I=4.15,T=42.10,VIB=1.18,PF=0.86*5A
  ```
- **Fallback Simple CSV Format** (also accepted by `SensorFrameParser`):
  ```text
  230.40,4.15,42.10,1.18
  ```
- **Checksum Calculation**: Bitwise XOR of all ASCII characters strictly between `$` and `*`, formatted as 2-digit uppercase hexadecimal.

---

## 4. Edge AI Detection Logic (Anomaly vs. Confirmed Fault)

To avoid false alarms from single-sample ADC spikes while catching genuine pump degradation early:

1. **Preprocessing & Validation (`DataPreprocessor`)**:
   - Rejects or flags non-finite values (`NaN`/`Infinity`) and out-of-range transducer codes (e.g., DS18B20 disconnected code `-127.0 °C`) as `ABNORMAL_SENSOR` so sensor failures are never misattributed as pump mechanical faults.
   - Detects frozen/stuck ADC streams (8+ identical readings during operation).
   - Smooths signal noise with an Exponentially Weighted Moving Average (EWMA) and extracts sliding-window features (`stdI`, `stdVib`, `thermalSlopeCPerMin`, `powerResidual`).
   - Normalizes variables via adaptive Z-scores updated via Welford's online algorithm **only during confirmed healthy operation**.

2. **Anomaly Scoring (`AnomalyDetector`)**:
   - Computes a weighted standardized diagonal Mahalanobis distance across voltage, current, temperature, vibration, dynamic variance, thermal slope, and active-power residual, mapped via a logistic function to `[0.0, 1.0]` with per-feature attribution weights.

3. **Anomaly vs. Confirmed Fault Discrimination (`FaultClassifier`)**:
   - **`ANOMALY_DETECTED` (Early Warning)**: Statistical deviation (`anomalyScore >= 0.42`), rising thermal slope, or brief off-nominal excursion prior to persistence confirmation.
   - **`CONFIRMED_FAULT` (Confirmed Physical Fault)**: Either sustained abnormal operation across `>= 4` consecutive samples with `anomalyScore >= 0.65`, OR hard physical limit breach corroborated across multiple samples/features.
