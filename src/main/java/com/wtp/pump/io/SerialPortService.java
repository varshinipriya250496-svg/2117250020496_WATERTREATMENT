package com.wtp.pump.io;

import com.fazecast.jSerialComm.SerialPort;
import com.wtp.pump.model.SensorReading;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

/**
 * Manages USB-UART serial communication with the ESP32 microcontroller via jSerialComm.
 */
public class SerialPortService {

    public enum ConnectionStatus {
        DISCONNECTED("Disconnected"),
        CONNECTING("Connecting..."),
        CONNECTED("Connected"),
        ERROR("Connection Error");

        private final String label;

        ConnectionStatus(String label) {
            this.label = label;
        }

        public String getLabel() {
            return label;
        }
    }

    public record PortDescriptor(String systemPortName, String descriptiveName) {
        @Override
        public String toString() {
            return systemPortName + " — " + descriptiveName;
        }
    }

    private final SensorFrameParser parser = new SensorFrameParser();
    private final AtomicBoolean running = new AtomicBoolean(false);

    private volatile SerialPort activePort;
    private Thread readerThread;
    private volatile ConnectionStatus status = ConnectionStatus.DISCONNECTED;
    private volatile String statusDetail = "Idle";
    private volatile long parsedFrameCount = 0;
    private volatile long malformedFrameCount = 0;
    private volatile String lastRawFrame = "";
    private volatile String lastError = "";

    public List<PortDescriptor> listAvailablePorts() {
        List<PortDescriptor> list = new ArrayList<>();
        for (SerialPort port : SerialPort.getCommPorts()) {
            list.add(new PortDescriptor(port.getSystemPortName(), port.getDescriptivePortName()));
        }
        return list;
    }

    public synchronized boolean connect(
            String portName,
            int baudRate,
            double defaultPowerFactor,
            Consumer<SensorReading> onReading,
            Consumer<String> onLogMessage,
            Consumer<ConnectionStatus> onStatusChange) {

        disconnect(onStatusChange);

        if (portName == null || portName.isBlank()) {
            updateStatus(ConnectionStatus.ERROR, "No COM port selected", onStatusChange);
            return false;
        }

        updateStatus(ConnectionStatus.CONNECTING, "Opening " + portName + " @ " + baudRate, onStatusChange);

        SerialPort port = SerialPort.getCommPort(portName);
        port.setBaudRate(baudRate);
        port.setNumDataBits(8);
        port.setNumStopBits(SerialPort.ONE_STOP_BIT);
        port.setParity(SerialPort.NO_PARITY);
        port.setComPortTimeouts(SerialPort.TIMEOUT_READ_SEMI_BLOCKING, 1500, 500);

        if (!port.openPort()) {
            lastError = "Failed to open port " + portName + " (in use or unavailable)";
            updateStatus(ConnectionStatus.ERROR, lastError, onStatusChange);
            return false;
        }

        this.activePort = port;
        this.running.set(true);
        updateStatus(ConnectionStatus.CONNECTED, "Connected to " + portName + " @ " + baudRate + " bps", onStatusChange);

        readerThread = new Thread(() -> runReadLoop(port, defaultPowerFactor, onReading, onLogMessage, onStatusChange),
                "esp32-serial-reader");
        readerThread.setDaemon(true);
        readerThread.start();
        return true;
    }

    private void runReadLoop(
            SerialPort port,
            double defaultPowerFactor,
            Consumer<SensorReading> onReading,
            Consumer<String> onLogMessage,
            Consumer<ConnectionStatus> onStatusChange) {
        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(port.getInputStream(), StandardCharsets.UTF_8))) {
            while (running.get() && port.isOpen()) {
                String line;
                try {
                    line = reader.readLine();
                } catch (Exception timeoutOrIo) {
                    if (!port.isOpen() && running.get()) {
                        lastError = "Serial port disconnected unexpectedly";
                        updateStatus(ConnectionStatus.ERROR, lastError, onStatusChange);
                        break;
                    }
                    continue;
                }

                if (line == null) {
                    continue;
                }
                lastRawFrame = line;
                SensorFrameParser.ParseResult parsed = parser.parseLine(line, defaultPowerFactor);
                if (parsed.isSuccess()) {
                    parsedFrameCount++;
                    if (onReading != null) {
                        onReading.accept(parsed.reading().orElseThrow());
                    }
                } else {
                    String err = parsed.errorMessage();
                    if (err != null && !err.startsWith("Diagnostic message") && !err.equals("Empty frame")) {
                        malformedFrameCount++;
                        lastError = err;
                    }
                    if (onLogMessage != null && err != null) {
                        onLogMessage.accept(err);
                    }
                }
            }
        } catch (Exception ex) {
            if (running.get()) {
                lastError = "Serial read loop error: " + ex.getMessage();
                updateStatus(ConnectionStatus.ERROR, lastError, onStatusChange);
            }
        } finally {
            running.set(false);
            if (port.isOpen()) {
                port.closePort();
            }
        }
    }

    public synchronized void disconnect(Consumer<ConnectionStatus> onStatusChange) {
        running.set(false);
        SerialPort port = this.activePort;
        this.activePort = null;
        if (port != null && port.isOpen()) {
            port.closePort();
        }
        if (readerThread != null && readerThread.isAlive()) {
            readerThread.interrupt();
        }
        updateStatus(ConnectionStatus.DISCONNECTED, "Serial disconnected", onStatusChange);
    }

    public boolean sendCommand(String command) {
        SerialPort port = this.activePort;
        if (port == null || !port.isOpen() || command == null) {
            return false;
        }
        byte[] bytes = (command.trim() + "\n").getBytes(StandardCharsets.UTF_8);
        int written = port.writeBytes(bytes, bytes.length);
        return written == bytes.length;
    }

    private void updateStatus(ConnectionStatus newStatus, String detail, Consumer<ConnectionStatus> callback) {
        this.status = newStatus;
        this.statusDetail = detail;
        if (callback != null) {
            callback.accept(newStatus);
        }
    }

    public ConnectionStatus getStatus() { return status; }
    public String getStatusDetail() { return statusDetail; }
    public long getParsedFrameCount() { return parsedFrameCount; }
    public long getMalformedFrameCount() { return malformedFrameCount; }
    public String getLastRawFrame() { return lastRawFrame; }
    public String getLastError() { return lastError; }
    public boolean isConnected() { return status == ConnectionStatus.CONNECTED && activePort != null && activePort.isOpen(); }
}
