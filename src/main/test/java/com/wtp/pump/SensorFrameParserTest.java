package com.wtp.pump;

import com.wtp.pump.io.SensorFrameParser;
import com.wtp.pump.model.SensorReading;
import com.wtp.pump.model.TelemetrySource;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class SensorFrameParserTest {

    @Test
    void parsesValidTaggedFrameWithChecksum() {
        SensorFrameParser parser = new SensorFrameParser();
        String body = "WTP,V=231.50,I=4.18,T=41.20,VIB=1.22,PF=0.86";
        int chk = SensorFrameParser.computeXorChecksum(body);
        String frame = String.format("$%s*%02X", body, chk);

        SensorFrameParser.ParseResult result = parser.parseLine(frame, 0.85);
        assertTrue(result.isSuccess());
        SensorReading r = result.reading().orElseThrow();
        assertEquals(231.50, r.voltageV(), 0.01);
        assertEquals(4.18, r.currentA(), 0.01);
        assertEquals(41.20, r.temperatureC(), 0.01);
        assertEquals(1.22, r.vibrationMmPerS(), 0.01);
        assertEquals(TelemetrySource.ESP32_SERIAL, r.source());
    }

    @Test
    void rejectsTamperedChecksumAndAcceptsCsvFallback() {
        SensorFrameParser parser = new SensorFrameParser();

        SensorFrameParser.ParseResult badChk = parser.parseLine("$WTP,V=230.0,I=4.2,T=40.0,VIB=1.1*FF", 0.85);
        assertFalse(badChk.isSuccess());
        assertTrue(badChk.errorMessage().contains("Checksum mismatch"));

        SensorFrameParser.ParseResult csv = parser.parseLine("229.8,4.10,40.5,1.15", 0.85);
        assertTrue(csv.isSuccess());
        assertEquals(229.8, csv.reading().orElseThrow().voltageV(), 0.01);
    }
}
