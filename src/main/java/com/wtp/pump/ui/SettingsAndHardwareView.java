package com.wtp.pump.ui;

import com.wtp.pump.datastructures.TelemetryBufferManager;
import com.wtp.pump.io.MonitoringCoordinator;
import com.wtp.pump.io.SerialPortService;
import com.wtp.pump.model.FaultType;
import com.wtp.pump.model.SystemSettings;
import javafx.beans.property.SimpleStringProperty;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;

import java.util.Map;

/**
 * Threshold configuration, Edge AI tuning, live Java data-structure diagnostics,
 * ESP32 serial frame inspector, and low-voltage electrical safety reference.
 */
public class SettingsAndHardwareView {

    public record FaultStatRow(String fault, String total, String anomalies, String confirmed, String peakConf) {}

    private final MonitoringCoordinator coordinator;

    private final TextField txtNomVoltage = new TextField();
    private final TextField txtUnderVoltage = new TextField();
    private final TextField txtNomCurrent = new TextField();
    private final TextField txtOverCurrent = new TextField();
    private final TextField txtPowerFactor = new TextField();
    private final TextField txtWarnTemp = new TextField();
    private final TextField txtMaxTemp = new TextField();
    private final TextField txtWarnVib = new TextField();
    private final TextField txtMaxVib = new TextField();
    private final TextField txtEwmaAlpha = new TextField();
    private final TextField txtAnomalyThresh = new TextField();
    private final TextField txtFaultThresh = new TextField();
    private final TextField txtPersistence = new TextField();
    private final TextField txtIntervalMs = new TextField();
    private final TextField txtBaudRate = new TextField();

    // Live diagnostics labels
    private final Label lblQueueDepth = new Label("0");
    private final Label lblHistorySize = new Label("0");
    private final Label lblTelemetryKeys = new Label("{}");
    private final Label lblSerialStats = new Label("Parsed: 0 | Malformed: 0");
    private final Label lblLastFrame = new Label("No frame received yet");
    private final TextArea txtSerialLog = new TextArea();
    private final ObservableList<FaultStatRow> faultStatRows = FXCollections.observableArrayList();

    private final Node root;

    public SettingsAndHardwareView(MonitoringCoordinator coordinator) {
        this.coordinator = coordinator;
        this.root = buildLayout();
        loadFieldsFromSettings(coordinator.getSettings());
    }

    public Node getRoot() {
        return root;
    }

    @SuppressWarnings("unchecked")
    private Node buildLayout() {
        // Left: Settings & Thresholds Form
        Label settingsHeader = new Label("PUMP RATINGS, EDGE AI & SERIAL CONFIGURATION (PERSISTED IN SQLITE)");
        settingsHeader.getStyleClass().add("section-title");

        GridPane form = new GridPane();
        form.setHgap(10);
        form.setVgap(8);

        int row = 0;
        addField(form, row++, "Nominal Voltage (V):", txtNomVoltage, "Undervoltage Limit (V):", txtUnderVoltage);
        addField(form, row++, "Nominal Current (A):", txtNomCurrent, "Overcurrent Limit (A):", txtOverCurrent);
        addField(form, row++, "Nominal Power Factor:", txtPowerFactor, "Sampling Interval (ms):", txtIntervalMs);
        addField(form, row++, "Warning Temp (°C):", txtWarnTemp, "Max Temp (°C):", txtMaxTemp);
        addField(form, row++, "Warning Vibration (mm/s):", txtWarnVib, "Max Vibration (mm/s):", txtMaxVib);
        addField(form, row++, "EWMA Alpha (0.05-0.95):", txtEwmaAlpha, "Anomaly Score Threshold:", txtAnomalyThresh);
        addField(form, row++, "Confirmed Fault Threshold:", txtFaultThresh, "Fault Persistence Samples:", txtPersistence);
        addField(form, row++, "ESP32 Baud Rate:", txtBaudRate, "", null);

        Button btnSave = new Button("Save & Apply Settings");
        btnSave.getStyleClass().add("btn-primary");
        btnSave.setOnAction(e -> saveSettings());

        Button btnRecalibrate = new Button("Recalibrate Edge AI Baseline");
        btnRecalibrate.setOnAction(e -> {
            coordinator.recalibrateAiBaseline();
            new Alert(Alert.AlertType.INFORMATION, "Edge AI healthy baseline and persistence counters reset.").showAndWait();
        });

        Button btnPingEsp = new Button("Send PING to ESP32");
        btnPingEsp.setOnAction(e -> {
            boolean sent = coordinator.getSerialService().sendCommand("PING");
            appendLog(sent ? "[TX] PING" : "[TX FAILED] Serial port not connected");
        });

        HBox actions = new HBox(10, btnSave, btnRecalibrate, btnPingEsp);
        actions.setAlignment(Pos.CENTER_LEFT);

        VBox settingsCard = new VBox(10, settingsHeader, form, actions);
        settingsCard.getStyleClass().add("card");

        // Safety & Hardware Isolation Guide Card
        Label safetyHeader = new Label("HARDWARE ISOLATION & ELECTRICAL SAFETY REQUIREMENTS");
        safetyHeader.getStyleClass().add("section-title");
        Label safetyText = new Label("""
                • NEVER connect ESP32 GPIO/ADC pins directly to 230V/415V industrial pump lines.
                • Voltage Sensing: Use a galvanically isolated ZMPT101B AC voltage module or step-down transformer + precision divider.
                • Current Sensing: Use a non-invasive split-core CT (SCT-013-030) or Hall-effect sensor (ACS712) with 3.3V bias conditioning.
                • Temperature: Waterproof DS18B20 (1-Wire with 4.7k pull-up) or isolated LM35/NTC bonded to motor casing.
                • Vibration: Digital MPU6050 (I2C) or SW-420 / piezo accelerometer mounted rigidly to bearing housing.
                • Benchtop Academic Demo: Power the test load via a low-voltage 12V/24V isolated DC/AC pump rig with inline fuse protection.""");
        safetyText.setWrapText(true);
        safetyText.setStyle("-fx-font-size: 11px; -fx-text-fill: #cbd5e1;");
        VBox safetyCard = new VBox(8, safetyHeader, safetyText);
        safetyCard.getStyleClass().add("card");

        VBox leftCol = new VBox(12, settingsCard, safetyCard);
        HBox.setHgrow(leftCol, Priority.ALWAYS);

        // Right: Live Data Structures & Serial Diagnostics
        Label dsHeader = new Label("LIVE DATA STRUCTURES & ESP32 SERIAL INSPECTOR");
        dsHeader.getStyleClass().add("section-title");

        GridPane dsMetrics = new GridPane();
        dsMetrics.setHgap(14);
        dsMetrics.setVgap(6);
        dsMetrics.addRow(0, new Label("Incoming Queue<SensorReading> Depth:"), lblQueueDepth);
        dsMetrics.addRow(1, new Label("ArrayList<SensorReading> History Size:"), lblHistorySize);
        dsMetrics.addRow(2, new Label("ESP32 Frame Counters:"), lblSerialStats);
        lblQueueDepth.setStyle("-fx-font-weight: bold; -fx-text-fill: #38bdf8;");
        lblHistorySize.setStyle("-fx-font-weight: bold; -fx-text-fill: #34d399;");
        lblSerialStats.setStyle("-fx-font-weight: bold; -fx-text-fill: #fbbf24;");

        Label mapTitle = new Label("HashMap<String, Double> Latest Telemetry Snapshot:");
        mapTitle.setStyle("-fx-font-size: 11px; -fx-font-weight: bold; -fx-text-fill: #94a3b8;");
        lblTelemetryKeys.setWrapText(true);
        lblTelemetryKeys.setStyle("-fx-font-family: 'Consolas', monospace; -fx-font-size: 11px; -fx-text-fill: #cbd5e1;");

        Label faultMapTitle = new Label("HashMap<FaultType, FaultStats> Session Summary:");
        faultMapTitle.setStyle("-fx-font-size: 11px; -fx-font-weight: bold; -fx-text-fill: #94a3b8;");

        TableView<FaultStatRow> statTable = new TableView<>(faultStatRows);
        statTable.setPrefHeight(190);
        TableColumn<FaultStatRow, String> cFault = new TableColumn<>("Condition");
        cFault.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().fault()));
        cFault.setPrefWidth(175);
        TableColumn<FaultStatRow, String> cTot = new TableColumn<>("Total");
        cTot.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().total()));
        cTot.setPrefWidth(55);
        TableColumn<FaultStatRow, String> cAnom = new TableColumn<>("Anomaly");
        cAnom.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().anomalies()));
        cAnom.setPrefWidth(65);
        TableColumn<FaultStatRow, String> cConf = new TableColumn<>("Fault");
        cConf.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().confirmed()));
        cConf.setPrefWidth(55);
        TableColumn<FaultStatRow, String> cPeak = new TableColumn<>("Peak Conf");
        cPeak.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().peakConf()));
        cPeak.setPrefWidth(75);
        statTable.getColumns().addAll(cFault, cTot, cAnom, cConf, cPeak);

        Label frameTitle = new Label("Last Raw Telemetry Frame:");
        frameTitle.setStyle("-fx-font-size: 11px; -fx-font-weight: bold; -fx-text-fill: #94a3b8;");
        lblLastFrame.setStyle("-fx-font-family: 'Consolas', monospace; -fx-font-size: 11px; -fx-text-fill: #38bdf8;");
        lblLastFrame.setWrapText(true);

        txtSerialLog.setEditable(false);
        txtSerialLog.setPrefRowCount(6);
        txtSerialLog.setStyle("-fx-control-inner-background: #0a1321; -fx-text-fill: #94a3b8; -fx-font-family: 'Consolas', monospace; -fx-font-size: 11px;");

        VBox rightCard = new VBox(8, dsHeader, dsMetrics, mapTitle, lblTelemetryKeys, faultMapTitle, statTable, frameTitle, lblLastFrame, txtSerialLog);
        rightCard.getStyleClass().add("card");
        rightCard.setPrefWidth(480);

        HBox split = new HBox(12, leftCol, rightCard);
        split.setPadding(new Insets(12));

        ScrollPane sp = new ScrollPane(split);
        sp.setFitToWidth(true);
        return sp;
    }

    private void addField(GridPane grid, int row, String l1, TextField f1, String l2, TextField f2) {
        Label lbl1 = new Label(l1);
        lbl1.setStyle("-fx-font-size: 11px; -fx-text-fill: #cbd5e1;");
        f1.setPrefWidth(100);
        grid.add(lbl1, 0, row);
        grid.add(f1, 1, row);

        if (f2 != null) {
            Label lbl2 = new Label(l2);
            lbl2.setStyle("-fx-font-size: 11px; -fx-text-fill: #cbd5e1;");
            f2.setPrefWidth(100);
            grid.add(lbl2, 2, row);
            grid.add(f2, 3, row);
        }
    }

    private void loadFieldsFromSettings(SystemSettings s) {
        txtNomVoltage.setText(Double.toString(s.getNominalVoltageV()));
        txtUnderVoltage.setText(Double.toString(s.getUndervoltageLimitV()));
        txtNomCurrent.setText(Double.toString(s.getNominalCurrentA()));
        txtOverCurrent.setText(Double.toString(s.getOvercurrentLimitA()));
        txtPowerFactor.setText(Double.toString(s.getNominalPowerFactor()));
        txtWarnTemp.setText(Double.toString(s.getWarningTemperatureC()));
        txtMaxTemp.setText(Double.toString(s.getMaxTemperatureC()));
        txtWarnVib.setText(Double.toString(s.getWarningVibrationMmPerS()));
        txtMaxVib.setText(Double.toString(s.getMaxVibrationMmPerS()));
        txtEwmaAlpha.setText(Double.toString(s.getEwmaAlpha()));
        txtAnomalyThresh.setText(Double.toString(s.getAnomalyScoreThreshold()));
        txtFaultThresh.setText(Double.toString(s.getFaultScoreThreshold()));
        txtPersistence.setText(Integer.toString(s.getFaultPersistenceSamples()));
        txtIntervalMs.setText(Integer.toString(s.getSamplingIntervalMs()));
        txtBaudRate.setText(Integer.toString(s.getSerialBaudRate()));
    }

    private void saveSettings() {
        try {
            SystemSettings s = coordinator.getSettings().copy();
            s.setNominalVoltageV(Double.parseDouble(txtNomVoltage.getText().trim()));
            s.setUndervoltageLimitV(Double.parseDouble(txtUnderVoltage.getText().trim()));
            s.setNominalCurrentA(Double.parseDouble(txtNomCurrent.getText().trim()));
            s.setOvercurrentLimitA(Double.parseDouble(txtOverCurrent.getText().trim()));
            s.setNominalPowerFactor(Double.parseDouble(txtPowerFactor.getText().trim()));
            s.setWarningTemperatureC(Double.parseDouble(txtWarnTemp.getText().trim()));
            s.setMaxTemperatureC(Double.parseDouble(txtMaxTemp.getText().trim()));
            s.setWarningVibrationMmPerS(Double.parseDouble(txtWarnVib.getText().trim()));
            s.setMaxVibrationMmPerS(Double.parseDouble(txtMaxVib.getText().trim()));
            s.setEwmaAlpha(Double.parseDouble(txtEwmaAlpha.getText().trim()));
            s.setAnomalyScoreThreshold(Double.parseDouble(txtAnomalyThresh.getText().trim()));
            s.setFaultScoreThreshold(Double.parseDouble(txtFaultThresh.getText().trim()));
            s.setFaultPersistenceSamples(Integer.parseInt(txtPersistence.getText().trim()));
            s.setSamplingIntervalMs(Integer.parseInt(txtIntervalMs.getText().trim()));
            s.setSerialBaudRate(Integer.parseInt(txtBaudRate.getText().trim()));

            coordinator.updateSettings(s);
            new Alert(Alert.AlertType.INFORMATION, "Settings saved to SQLite and applied to Edge AI engine.").showAndWait();
        } catch (NumberFormatException ex) {
            new Alert(Alert.AlertType.ERROR, "Invalid numeric input: " + ex.getMessage()).showAndWait();
        }
    }

    public void refreshDiagnostics(String latestRawFrame) {
        TelemetryBufferManager buf = coordinator.getBufferManager();
        SerialPortService ser = coordinator.getSerialService();

        lblQueueDepth.setText(Integer.toString(buf.getQueueDepth()));
        lblHistorySize.setText(Integer.toString(buf.getHistorySize()));
        lblSerialStats.setText(String.format("Parsed: %d  |  Malformed: %d",
                ser.getParsedFrameCount(), ser.getMalformedFrameCount()));
        if (latestRawFrame != null && !latestRawFrame.isBlank()) {
            lblLastFrame.setText(latestRawFrame);
        }

        Map<String, Double> map = buf.getLatestTelemetrySnapshot();
        StringBuilder sb = new StringBuilder();
        map.forEach((k, v) -> sb.append(String.format("%s=%.2f  ", k, v)));
        lblTelemetryKeys.setText(sb.toString());

        Map<FaultType, TelemetryBufferManager.FaultStats> faultMap = buf.getFaultInfoSnapshot();
        faultStatRows.clear();
        for (FaultType ft : FaultType.values()) {
            TelemetryBufferManager.FaultStats st = faultMap.get(ft);
            if (st != null && st.getTotalOccurrences() > 0) {
                faultStatRows.add(new FaultStatRow(
                        ft.getDisplayName(),
                        Integer.toString(st.getTotalOccurrences()),
                        Integer.toString(st.getAnomalyOccurrences()),
                        Integer.toString(st.getConfirmedFaultOccurrences()),
                        String.format("%.0f%%", st.getPeakConfidencePercent())
                ));
            }
        }
    }

    public void appendLog(String msg) {
        if (msg == null || msg.isBlank()) return;
        txtSerialLog.appendText(msg + "\n");
        if (txtSerialLog.getLength() > 5000) {
            txtSerialLog.deleteText(0, 2000);
        }
    }
}
