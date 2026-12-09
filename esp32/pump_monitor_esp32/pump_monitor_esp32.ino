/*
 * Edge AI-Based Water Treatment Plant Pump Monitoring System
 * ESP32 Sensor Acquisition & Serial Telemetry Firmware
 *
 * Target Hardware: ESP32 DevKit V1 (3.3V ADC logic)
 * Serial Protocol: 115200 baud, 8N1
 * Frame Format:    $WTP,V=<volts>,I=<amps>,T=<celsius>,VIB=<mm_s>,PF=<pf>*<XOR_HEX>
 *
 * SAFETY NOTICE:
 *   NEVER connect ESP32 ADC pins directly to 230V/415V mains or industrial motor lines.
 *   Always use galvanically isolated transducers (ZMPT101B AC voltage module,
 *   SCT-013-030 split-core CT / ACS712 Hall sensor with 3.3V conditioning)
 *   or a low-voltage (12V/24V) isolated benchtop demonstration pump rig.
 */

#include <Arduino.h>
#include <OneWire.h>
#include <DallasTemperature.h>
#include <math.h>

// Uncomment BENCH_LOW_VOLTAGE_TEST when testing without real mains sensors
// #define BENCH_LOW_VOLTAGE_TEST

// Pin Definitions (ESP32 ADC1 channels - safe when WiFi is disabled or enabled)
static const int PIN_VOLTAGE_ADC   = 34;  // ZMPT101B isolated AC voltage output (0-3.3V)
static const int PIN_CURRENT_ADC   = 35;  // SCT-013-030 / ACS712 conditioned output (0-3.3V)
static const int PIN_VIBRATION_ADC = 32;  // Analog piezo / accelerometer conditioned output (0-3.3V)
static const int PIN_TEMP_ONEWIRE  = 4;   // DS18B20 waterproof probe with 4.7k pull-up to 3.3V
static const int PIN_STATUS_LED    = 2;   // Onboard status LED

// Calibration Constants (Adjust during benchtop calibration with multimeter)
static const float ADC_REF_VOLTAGE      = 3.30f;
static const float ADC_MAX_COUNTS       = 4095.0f;
static const float VOLTAGE_CALIB_GAIN   = 230.0f / 0.707f; // Tune for ZMPT101B potentiometer
static const float CURRENT_CALIB_GAIN   = 30.0f / 1.0f;    // Tune for SCT-013-030 (30A/1V) or ACS712
static const float VIB_CALIB_MM_S_GAIN  = 12.0f;           // Tune for vibration transducer sensitivity
static const float NOMINAL_POWER_FACTOR = 0.86f;

static const unsigned long SAMPLE_INTERVAL_MS = 1000UL;
static const int RMS_SAMPLES = 250;

OneWire oneWire(PIN_TEMP_ONEWIRE);
DallasTemperature tempSensors(&oneWire);

unsigned long lastEmitMs = 0;

uint8_t computeXorChecksum(const String& content) {
    uint8_t chk = 0;
    for (size_t i = 0; i < content.length(); i++) {
        chk ^= static_cast<uint8_t>(content[i]);
    }
    return chk;
}

void handleSerialCommands() {
    while (Serial.available() > 0) {
        String cmd = Serial.readStringUntil('\n');
        cmd.trim();
        if (cmd.equalsIgnoreCase("PING")) {
            Serial.println("# PONG WTP-ESP32-NODE-01 OK");
        } else if (cmd.equalsIgnoreCase("INFO")) {
            Serial.println("# ESP32 Pump Node | Protocol: $WTP,V,I,T,VIB,PF*CS | Baud: 115200");
        }
    }
}

void sampleRmsSensors(float& outVoltageRms, float& outCurrentRms, float& outVibrationRms) {
#ifdef BENCH_LOW_VOLTAGE_TEST
    // Low-voltage benchtop demo fallback if physical sensors are not yet wired
    static int tick = 0;
    tick++;
    outVoltageRms = 230.0f + sinf(tick * 0.15f) * 1.4f;
    outCurrentRms = 4.18f + cosf(tick * 0.21f) * 0.09f;
    outVibrationRms = 1.15f + fabsf(sinf(tick * 0.35f)) * 0.18f;
    return;
#else
    double sumV = 0.0, sumI = 0.0, sumVib = 0.0;
    double meanV = 0.0, meanI = 0.0, meanVib = 0.0;
    int rawV[RMS_SAMPLES];
    int rawI[RMS_SAMPLES];
    int rawVib[RMS_SAMPLES];

    for (int i = 0; i < RMS_SAMPLES; i++) {
        rawV[i] = analogRead(PIN_VOLTAGE_ADC);
        rawI[i] = analogRead(PIN_CURRENT_ADC);
        rawVib[i] = analogRead(PIN_VIBRATION_ADC);
        meanV += rawV[i];
        meanI += rawI[i];
        meanVib += rawVib[i];
        delayMicroseconds(350); // ~87.5 ms sampling window (~4.4 cycles at 50Hz)
    }
    meanV /= RMS_SAMPLES;
    meanI /= RMS_SAMPLES;
    meanVib /= RMS_SAMPLES;

    for (int i = 0; i < RMS_SAMPLES; i++) {
        double dv = ((rawV[i] - meanV) / ADC_MAX_COUNTS) * ADC_REF_VOLTAGE;
        double di = ((rawI[i] - meanI) / ADC_MAX_COUNTS) * ADC_REF_VOLTAGE;
        double dvib = ((rawVib[i] - meanVib) / ADC_MAX_COUNTS) * ADC_REF_VOLTAGE;
        sumV += dv * dv;
        sumI += di * di;
        sumVib += dvib * dvib;
    }

    double vAcRms = sqrt(sumV / RMS_SAMPLES);
    double iAcRms = sqrt(sumI / RMS_SAMPLES);
    double vibAcRms = sqrt(sumVib / RMS_SAMPLES);

    // Dead-band suppression for open-input noise floor
    outVoltageRms = (vAcRms < 0.015) ? 0.0f : static_cast<float>(vAcRms * VOLTAGE_CALIB_GAIN);
    outCurrentRms = (iAcRms < 0.010) ? 0.0f : static_cast<float>(iAcRms * CURRENT_CALIB_GAIN);
    outVibrationRms = (vibAcRms < 0.008) ? 0.05f : static_cast<float>(vibAcRms * VIB_CALIB_MM_S_GAIN);
#endif
}

float readMotorTemperatureC() {
#ifdef BENCH_LOW_VOLTAGE_TEST
    return 40.5f;
#else
    tempSensors.requestTemperatures();
    float tempC = tempSensors.getTempCByIndex(0);
    // If probe is disconnected, DallasTemperature returns DEVICE_DISCONNECTED_C (-127.0).
    // Passing -127.0 directly allows the Java Edge AI to flag ABNORMAL_SENSOR cleanly.
    return tempC;
#endif
}

void setup() {
    Serial.begin(115200);
    pinMode(PIN_STATUS_LED, OUTPUT);
    analogReadResolution(12);
    analogSetAttenuation(ADC_11db); // 0 - ~3.3V input range

    tempSensors.begin();
    delay(300);
    Serial.println("# WTP-ESP32 Pump Telemetry Node Initialized");
}

void loop() {
    handleSerialCommands();

    unsigned long now = millis();
    if (now - lastEmitMs < SAMPLE_INTERVAL_MS) {
        return;
    }
    lastEmitMs = now;

    digitalWrite(PIN_STATUS_LED, HIGH);

    float voltageV = 0.0f;
    float currentA = 0.0f;
    float vibrationMmS = 0.0f;
    sampleRmsSensors(voltageV, currentA, vibrationMmS);
    float temperatureC = readMotorTemperatureC();

    // Format payload between '$' and '*'
    char body[128];
    snprintf(body, sizeof(body), "WTP,V=%.2f,I=%.2f,T=%.2f,VIB=%.2f,PF=%.2f",
             voltageV, currentA, temperatureC, vibrationMmS, NOMINAL_POWER_FACTOR);

    String bodyStr(body);
    uint8_t checksum = computeXorChecksum(bodyStr);

    char frame[144];
    snprintf(frame, sizeof(frame), "$%s*%02X", body, checksum);
    Serial.println(frame);

    digitalWrite(PIN_STATUS_LED, LOW);
}
