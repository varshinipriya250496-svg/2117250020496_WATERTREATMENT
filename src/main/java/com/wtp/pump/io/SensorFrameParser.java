package com.wtp.pump.io;

import com.wtp.pump.model.SensorReading;
import com.wtp.pump.model.TelemetrySource;

import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

/**
 * Parses and validates telemetry frames emitted by ESP32 over USB serial.
 *
 * Supported formats:
 * 1) Tagged protocol (recommended): $WTP,V=230.40,I=4.15,T=42.10,VIB=1.18[,PF=0.86]*CS
 *    where CS is a 2-hex-digit XOR checksum over characters between '$' and '*'.
 * 2) Simple CSV fallback: 230.40,4.15,42.10,1.18[,0.86]
 */
public class SensorFrameParser {

    public record ParseResult(Optional<SensorReading> reading, String errorMessage) {
        public boolean isSuccess() {
            return reading.isPresent();
        }
    }

    public ParseResult parseLine(String rawLine, double defaultPowerFactor) {
        if (rawLine == null) {
            return new ParseResult(Optional.empty(), "Null frame");
        }
        String line = rawLine.trim();
        if (line.isEmpty()) {
            return new ParseResult(Optional.empty(), "Empty frame");
        }
        // Ignore informational ESP32 diagnostic log lines prefixed with # or [INFO]
        if (line.startsWith("#") || line.startsWith("[")) {
            return new ParseResult(Optional.empty(), "Diagnostic message: " + line);
        }

        try {
            if (line.startsWith("$WTP,")) {
                return parseTaggedFrame(line, defaultPowerFactor);
            }
            return parseCsvFrame(line, defaultPowerFactor);
        } catch (Exception ex) {
            return new ParseResult(Optional.empty(), "Malformed frame '" + line + "': " + ex.getMessage());
        }
    }

    private ParseResult parseTaggedFrame(String line, double defaultPf) {
        String payload = line;
        int starIdx = line.indexOf('*');
        if (starIdx >= 0) {
            String checksumHex = line.substring(starIdx + 1).trim();
            payload = line.substring(0, starIdx);
            String bodyForCheck = line.substring(1, starIdx); // exclude '$' and '*'
            int expectedXor = computeXorChecksum(bodyForCheck);
            int actualXor;
            try {
                actualXor = Integer.parseInt(checksumHex, 16);
            } catch (NumberFormatException e) {
                return new ParseResult(Optional.empty(), "Invalid hex checksum in frame: " + line);
            }
            if (expectedXor != actualXor) {
                return new ParseResult(Optional.empty(),
                        String.format("Checksum mismatch (expected %02X, got %02X)", expectedXor, actualXor));
            }
        }

        String[] tokens = payload.split(",");
        Map<String, Double> fields = new HashMap<>();
        for (int i = 1; i < tokens.length; i++) {
            String token = tokens[i].trim();
            int eq = token.indexOf('=');
            if (eq <= 0 || eq == token.length() - 1) {
                continue;
            }
            String key = token.substring(0, eq).trim().toUpperCase();
            double val = Double.parseDouble(token.substring(eq + 1).trim());
            fields.put(key, val);
        }

        if (!fields.containsKey("V") || !fields.containsKey("I")
                || !fields.containsKey("T") || !fields.containsKey("VIB")) {
            return new ParseResult(Optional.empty(), "Missing required fields (V, I, T, VIB) in frame: " + line);
        }

        double v = fields.get("V");
        double cur = fields.get("I");
        double temp = fields.get("T");
        double vib = fields.get("VIB");
        double pf = fields.getOrDefault("PF", defaultPf);

        return validateAndBuild(v, cur, temp, vib, pf, line);
    }

    private ParseResult parseCsvFrame(String line, double defaultPf) {
        String[] parts = line.split(",");
        if (parts.length < 4 || parts.length > 6) {
            return new ParseResult(Optional.empty(), "Expected 4-5 CSV fields (V,I,T,VIB[,PF]), got " + parts.length);
        }
        double v = Double.parseDouble(parts[0].trim());
        double cur = Double.parseDouble(parts[1].trim());
        double temp = Double.parseDouble(parts[2].trim());
        double vib = Double.parseDouble(parts[3].trim());
        double pf = parts.length >= 5 ? Double.parseDouble(parts[4].trim()) : defaultPf;

        return validateAndBuild(v, cur, temp, vib, pf, line);
    }

    private ParseResult validateAndBuild(double v, double cur, double temp, double vib, double pf, String rawLine) {
        // Basic structural validation: reject NaN/Inf at parser stage or pass through extreme probe error codes (-127C)
        // so Edge AI can explicitly flag ABNORMAL_SENSOR rather than silently dropping real probe faults.
        if (Double.isNaN(pf) || Double.isInfinite(pf) || pf <= 0.0 || pf > 1.0) {
            pf = 0.85;
        }
        SensorReading reading = SensorReading.create(
                Instant.now(),
                v,
                cur,
                temp,
                vib,
                pf,
                TelemetrySource.ESP32_SERIAL,
                rawLine
        );
        return new ParseResult(Optional.of(reading), null);
    }

    public static int computeXorChecksum(String content) {
        int xor = 0;
        for (int i = 0; i < content.length(); i++) {
            xor ^= content.charAt(i);
        }
        return xor & 0xFF;
    }
}
