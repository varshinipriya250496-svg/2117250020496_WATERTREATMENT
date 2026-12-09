package com.wtp.pump.ui;

import com.wtp.pump.db.PumpRepository;
import com.wtp.pump.model.DetectionSeverity;
import com.wtp.pump.model.FaultRecord;
import com.wtp.pump.model.FaultType;
import com.wtp.pump.model.PerformanceSnapshot;
import com.wtp.pump.model.SensorReading;
import com.wtp.pump.model.TelemetrySource;
import javafx.beans.property.SimpleStringProperty;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.chart.CategoryAxis;
import javafx.scene.chart.LineChart;
import javafx.scene.chart.NumberAxis;
import javafx.scene.chart.XYChart;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.Tab;
import javafx.scene.control.TabPane;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.stage.FileChooser;

import java.io.BufferedWriter;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.Collections;
import java.util.List;

/**
 * Historical analytics, SQLite sensor data search, CSV export, and anomaly/fault log filtering view.
 */
public class HistoryAndFaultsView {

    private static final DateTimeFormatter TS_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")
            .withZone(ZoneId.systemDefault());
    private static final DateTimeFormatter SHORT_FMT = DateTimeFormatter.ofPattern("HH:mm:ss")
            .withZone(ZoneId.systemDefault());

    private final PumpRepository repository;

    // Performance graphs & KPIs
    private final Label lblTotalReadings = new Label("0");
    private final Label lblTotalAnomalies = new Label("0");
    private final Label lblTotalFaults = new Label("0");
    private final Label lblLatestEnergy = new Label("0.0 Wh");
    private final XYChart.Series<String, Number> perfHealthSeries = new XYChart.Series<>();
    private final XYChart.Series<String, Number> perfAvgPowerSeries = new XYChart.Series<>();
    private final XYChart.Series<String, Number> perfPeakPowerSeries = new XYChart.Series<>();
    private final XYChart.Series<String, Number> perfTempSeries = new XYChart.Series<>();
    private final XYChart.Series<String, Number> perfVibSeries = new XYChart.Series<>();

    // Sensor history controls
    private final ObservableList<SensorReading> sensorRows = FXCollections.observableArrayList();
    private final ComboBox<String> cmbTimeRange = new ComboBox<>();
    private final ComboBox<String> cmbSourceFilter = new ComboBox<>();
    private final TextField txtSensorSearch = new TextField();

    // Fault records controls
    private final ObservableList<FaultRecord> faultRows = FXCollections.observableArrayList();
    private final ComboBox<String> cmbFaultType = new ComboBox<>();
    private final ComboBox<String> cmbSeverityFilter = new ComboBox<>();
    private final ComboBox<String> cmbAckFilter = new ComboBox<>();
    private final TextField txtFaultSearch = new TextField();
    private final TableView<FaultRecord> faultTable = new TableView<>(faultRows);

    private final Node root;

    public HistoryAndFaultsView(PumpRepository repository) {
        this.repository = repository;
        this.root = buildLayout();
        refreshAll();
    }

    public Node getRoot() {
        return root;
    }

    private Node buildLayout() {
        TabPane tabs = new TabPane();
        tabs.setTabClosingPolicy(TabPane.TabClosingPolicy.UNAVAILABLE);

        Tab perfTab = new Tab("Historical Performance Graphs", buildPerformanceTab());
        Tab sensorTab = new Tab("Sensor Data History", buildSensorHistoryTab());
        Tab faultTab = new Tab("Fault & Anomaly Records", buildFaultRecordsTab());

        tabs.getTabs().addAll(perfTab, sensorTab, faultTab);
        return tabs;
    }

    private Node buildPerformanceTab() {
        Button btnRefresh = new Button("Refresh Historical Trends");
        btnRefresh.getStyleClass().add("btn-primary");
        btnRefresh.setOnAction(e -> refreshPerformance());

        HBox summaryStrip = new HBox(12,
                makeMetricTile("STORED READINGS", lblTotalReadings, "#38bdf8"),
                makeMetricTile("EARLY ANOMALIES", lblTotalAnomalies, "#fbbf24"),
                makeMetricTile("CONFIRMED FAULTS", lblTotalFaults, "#f87171"),
                makeMetricTile("CUMULATIVE ENERGY", lblLatestEnergy, "#34d399"),
                new Region(),
                btnRefresh
        );
        HBox.setHgrow(summaryStrip.getChildren().get(4), Priority.ALWAYS);
        summaryStrip.setAlignment(Pos.CENTER_LEFT);

        LineChart<String, Number> healthChart = createMultiSeriesChart("Historical Pump Health (%)", "%",
                List.of(perfHealthSeries), List.of("#34d399"));
        perfHealthSeries.setName("Avg Health %");

        LineChart<String, Number> powerChart = createMultiSeriesChart("Historical Power Consumption (W)", "W",
                List.of(perfAvgPowerSeries, perfPeakPowerSeries), List.of("#a78bfa", "#38bdf8"));
        perfAvgPowerSeries.setName("Avg Power (W)");
        perfPeakPowerSeries.setName("Peak Power (W)");
        powerChart.setLegendVisible(true);

        LineChart<String, Number> thermalChart = createMultiSeriesChart("Historical Avg Temperature (°C)", "°C",
                List.of(perfTempSeries), List.of("#fb923c"));
        perfTempSeries.setName("Avg Temp °C");

        LineChart<String, Number> vibChart = createMultiSeriesChart("Historical Avg Vibration (mm/s)", "mm/s",
                List.of(perfVibSeries), List.of("#facc15"));
        perfVibSeries.setName("Avg Vibration");

        HBox row1 = new HBox(12, wrapCard(healthChart), wrapCard(powerChart));
        HBox row2 = new HBox(12, wrapCard(thermalChart), wrapCard(vibChart));
        VBox.setVgrow(row1, Priority.ALWAYS);
        VBox.setVgrow(row2, Priority.ALWAYS);

        VBox box = new VBox(12, summaryStrip, row1, row2);
        box.setPadding(new Insets(12));
        return box;
    }

    private VBox makeMetricTile(String label, Label value, String color) {
        Label l = new Label(label);
        l.getStyleClass().add("kpi-title");
        value.setStyle("-fx-font-size: 18px; -fx-font-weight: bold; -fx-text-fill: " + color + ";");
        VBox tile = new VBox(3, l, value);
        tile.getStyleClass().add("kpi-card");
        tile.setMinWidth(150);
        return tile;
    }

    private VBox wrapCard(LineChart<String, Number> chart) {
        VBox card = new VBox(chart);
        card.getStyleClass().add("card");
        HBox.setHgrow(card, Priority.ALWAYS);
        VBox.setVgrow(chart, Priority.ALWAYS);
        return card;
    }

    private LineChart<String, Number> createMultiSeriesChart(
            String title,
            String yLabel,
            List<XYChart.Series<String, Number>> seriesList,
            List<String> colors) {
        CategoryAxis xAxis = new CategoryAxis();
        xAxis.setAnimated(false);
        NumberAxis yAxis = new NumberAxis();
        yAxis.setForceZeroInRange(false);
        yAxis.setAnimated(false);
        yAxis.setLabel(yLabel);

        LineChart<String, Number> chart = new LineChart<>(xAxis, yAxis);
        chart.setTitle(title);
        chart.setAnimated(false);
        chart.setCreateSymbols(true);
        chart.setLegendVisible(seriesList.size() > 1);
        for (int i = 0; i < seriesList.size(); i++) {
            XYChart.Series<String, Number> s = seriesList.get(i);
            String color = colors.get(i);
            s.nodeProperty().addListener((obs, o, node) -> {
                if (node != null) {
                    node.setStyle("-fx-stroke: " + color + "; -fx-stroke-width: 2px;");
                }
            });
            chart.getData().add(s);
        }
        return chart;
    }

    @SuppressWarnings("unchecked")
    private Node buildSensorHistoryTab() {
        cmbTimeRange.getItems().addAll("All Time", "Last 15 Minutes", "Last 1 Hour", "Last 24 Hours");
        cmbTimeRange.getSelectionModel().selectFirst();

        cmbSourceFilter.getItems().addAll("All Sources", "Simulation Engine", "ESP32 Serial");
        cmbSourceFilter.getSelectionModel().selectFirst();

        txtSensorSearch.setPromptText("Search timestamp, source, or raw frame...");
        txtSensorSearch.setPrefWidth(260);

        Button btnSearch = new Button("Search / Refresh");
        btnSearch.getStyleClass().add("btn-primary");
        btnSearch.setOnAction(e -> refreshSensorHistory());

        Button btnExport = new Button("Export CSV");
        btnExport.setOnAction(e -> exportSensorCsv());

        HBox toolbar = new HBox(10,
                new Label("Range:"), cmbTimeRange,
                new Label("Source:"), cmbSourceFilter,
                txtSensorSearch,
                btnSearch,
                new Region(),
                btnExport
        );
        HBox.setHgrow(toolbar.getChildren().get(6), Priority.ALWAYS);
        toolbar.setAlignment(Pos.CENTER_LEFT);

        TableView<SensorReading> table = new TableView<>(sensorRows);
        VBox.setVgrow(table, Priority.ALWAYS);

        TableColumn<SensorReading, String> colId = col("ID", r -> Long.toString(r.id()), 60);
        TableColumn<SensorReading, String> colTs = col("Timestamp", r -> TS_FMT.format(r.timestamp()), 155);
        TableColumn<SensorReading, String> colV = col("Voltage (V)", r -> String.format("%.2f", r.voltageV()), 95);
        TableColumn<SensorReading, String> colI = col("Current (A)", r -> String.format("%.2f", r.currentA()), 95);
        TableColumn<SensorReading, String> colP = col("Power (W)", r -> String.format("%.1f", r.powerWatts()), 95);
        TableColumn<SensorReading, String> colT = col("Temp (°C)", r -> String.format("%.2f", r.temperatureC()), 90);
        TableColumn<SensorReading, String> colVib = col("Vib (mm/s)", r -> String.format("%.2f", r.vibrationMmPerS()), 95);
        TableColumn<SensorReading, String> colSrc = col("Source", r -> r.source().getLabel(), 130);
        TableColumn<SensorReading, String> colRaw = col("Raw Frame", r -> r.rawFrame() == null ? "" : r.rawFrame(), 260);

        table.getColumns().addAll(colId, colTs, colV, colI, colP, colT, colVib, colSrc, colRaw);

        VBox box = new VBox(10, toolbar, table);
        box.setPadding(new Insets(12));
        return box;
    }

    @SuppressWarnings("unchecked")
    private Node buildFaultRecordsTab() {
        cmbFaultType.getItems().add("All Fault Types");
        for (FaultType ft : FaultType.values()) {
            if (ft != FaultType.NORMAL) {
                cmbFaultType.getItems().add(ft.name());
            }
        }
        cmbFaultType.getSelectionModel().selectFirst();

        cmbSeverityFilter.getItems().addAll("All Severities", "ANOMALY_DETECTED", "CONFIRMED_FAULT");
        cmbSeverityFilter.getSelectionModel().selectFirst();

        cmbAckFilter.getItems().addAll("All Statuses", "Unacknowledged", "Acknowledged");
        cmbAckFilter.getSelectionModel().selectFirst();

        txtFaultSearch.setPromptText("Search explanation or action...");
        txtFaultSearch.setPrefWidth(220);

        Button btnFilter = new Button("Filter");
        btnFilter.getStyleClass().add("btn-primary");
        btnFilter.setOnAction(e -> refreshFaultHistory());

        Button btnAckSel = new Button("Acknowledge Selected");
        btnAckSel.setOnAction(e -> {
            FaultRecord sel = faultTable.getSelectionModel().getSelectedItem();
            if (sel != null) {
                repository.acknowledgeFault(sel.id());
                refreshFaultHistory();
            }
        });

        Button btnAckAll = new Button("Acknowledge All");
        btnAckAll.setOnAction(e -> {
            repository.acknowledgeAllFaults();
            refreshFaultHistory();
        });

        HBox toolbar = new HBox(8,
                cmbFaultType,
                cmbSeverityFilter,
                cmbAckFilter,
                txtFaultSearch,
                btnFilter,
                new Region(),
                btnAckSel,
                btnAckAll
        );
        HBox.setHgrow(toolbar.getChildren().get(5), Priority.ALWAYS);
        toolbar.setAlignment(Pos.CENTER_LEFT);

        VBox.setVgrow(faultTable, Priority.ALWAYS);
        TableColumn<FaultRecord, String> colId = col("ID", f -> Long.toString(f.id()), 55);
        TableColumn<FaultRecord, String> colTs = col("Timestamp", f -> TS_FMT.format(f.timestamp()), 150);
        TableColumn<FaultRecord, String> colSev = col("Detection Level", f -> f.severity().getLabel(), 155);
        TableColumn<FaultRecord, String> colType = col("Condition / Fault", f -> f.faultType().getDisplayName(), 170);
        TableColumn<FaultRecord, String> colScore = col("Score", f -> String.format("%.2f", f.anomalyScore()), 65);
        TableColumn<FaultRecord, String> colConf = col("Conf %", f -> String.format("%.0f%%", f.confidencePercent()), 65);
        TableColumn<FaultRecord, String> colHealth = col("Health %", f -> String.format("%.1f%%", f.healthScorePercent()), 75);
        TableColumn<FaultRecord, String> colAck = col("Ack", f -> f.acknowledged() ? "Yes" : "No", 55);
        TableColumn<FaultRecord, String> colExp = col("AI Explanation", FaultRecord::explanation, 340);

        faultTable.getColumns().addAll(colId, colTs, colSev, colType, colScore, colConf, colHealth, colAck, colExp);

        VBox box = new VBox(10, toolbar, faultTable);
        box.setPadding(new Insets(12));
        return box;
    }

    public void refreshAll() {
        refreshPerformance();
        refreshSensorHistory();
        refreshFaultHistory();
    }

    public void refreshPerformance() {
        lblTotalReadings.setText(Long.toString(repository.countReadings()));
        lblTotalAnomalies.setText(Long.toString(repository.countFaults(DetectionSeverity.ANOMALY_DETECTED)));
        lblTotalFaults.setText(Long.toString(repository.countFaults(DetectionSeverity.CONFIRMED_FAULT)));

        List<PerformanceSnapshot> snapshots = repository.getPerformanceHistory(40);
        Collections.reverse(snapshots);

        perfHealthSeries.getData().clear();
        perfAvgPowerSeries.getData().clear();
        perfPeakPowerSeries.getData().clear();
        perfTempSeries.getData().clear();
        perfVibSeries.getData().clear();

        if (!snapshots.isEmpty()) {
            PerformanceSnapshot latest = snapshots.get(snapshots.size() - 1);
            lblLatestEnergy.setText(String.format("%.2f Wh", latest.estimatedEnergyWh()));
            for (PerformanceSnapshot s : snapshots) {
                String label = SHORT_FMT.format(s.timestamp());
                perfHealthSeries.getData().add(new XYChart.Data<>(label, s.avgHealthPercent()));
                perfAvgPowerSeries.getData().add(new XYChart.Data<>(label, s.avgPowerWatts()));
                perfPeakPowerSeries.getData().add(new XYChart.Data<>(label, s.peakPowerWatts()));
                perfTempSeries.getData().add(new XYChart.Data<>(label, s.avgTemperatureC()));
                perfVibSeries.getData().add(new XYChart.Data<>(label, s.avgVibrationMmPerS()));
            }
        }
    }

    public void refreshSensorHistory() {
        Instant from = switch (cmbTimeRange.getSelectionModel().getSelectedIndex()) {
            case 1 -> Instant.now().minus(15, ChronoUnit.MINUTES);
            case 2 -> Instant.now().minus(1, ChronoUnit.HOURS);
            case 3 -> Instant.now().minus(24, ChronoUnit.HOURS);
            default -> null;
        };
        TelemetrySource source = switch (cmbSourceFilter.getSelectionModel().getSelectedIndex()) {
            case 1 -> TelemetrySource.SIMULATION;
            case 2 -> TelemetrySource.ESP32_SERIAL;
            default -> null;
        };
        List<SensorReading> rows = repository.searchSensorReadings(from, null, source, txtSensorSearch.getText(), 300);
        sensorRows.setAll(rows);
    }

    public void refreshFaultHistory() {
        String ftSel = cmbFaultType.getValue();
        FaultType ft = (ftSel == null || ftSel.startsWith("All")) ? null : FaultType.valueOf(ftSel);

        String sevSel = cmbSeverityFilter.getValue();
        DetectionSeverity sev = (sevSel == null || sevSel.startsWith("All")) ? null : DetectionSeverity.valueOf(sevSel);

        Boolean ack = switch (cmbAckFilter.getSelectionModel().getSelectedIndex()) {
            case 1 -> Boolean.FALSE;
            case 2 -> Boolean.TRUE;
            default -> null;
        };

        List<FaultRecord> rows = repository.filterFaultRecords(ft, sev, ack, txtFaultSearch.getText(), 300);
        faultRows.setAll(rows);
    }

    private void exportSensorCsv() {
        FileChooser chooser = new FileChooser();
        chooser.setTitle("Export Sensor Readings History to CSV");
        chooser.setInitialFileName("pump_sensor_history.csv");
        chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter("CSV Files", "*.csv"));
        File file = chooser.showSaveDialog(root.getScene().getWindow());
        if (file == null) {
            return;
        }
        try (BufferedWriter writer = Files.newBufferedWriter(file.toPath(), StandardCharsets.UTF_8)) {
            writer.write("id,timestamp_iso,voltage_v,current_a,temperature_c,vibration_mm_s,power_w,apparent_va,power_factor,source,raw_frame\n");
            for (SensorReading r : sensorRows) {
                writer.write(String.format("%d,%s,%.2f,%.2f,%.2f,%.2f,%.2f,%.2f,%.2f,%s,\"%s\"\n",
                        r.id(),
                        r.timestamp().toString(),
                        r.voltageV(),
                        r.currentA(),
                        r.temperatureC(),
                        r.vibrationMmPerS(),
                        r.powerWatts(),
                        r.apparentPowerVA(),
                        r.powerFactor(),
                        r.source().name(),
                        r.rawFrame() == null ? "" : r.rawFrame().replace("\"", "'")));
            }
            new Alert(Alert.AlertType.INFORMATION, "Exported " + sensorRows.size() + " records to:\n" + file.getAbsolutePath())
                    .showAndWait();
        } catch (IOException ex) {
            new Alert(Alert.AlertType.ERROR, "Export failed: " + ex.getMessage()).showAndWait();
        }
    }

    private static <T> TableColumn<T, String> col(String title, java.util.function.Function<T, String> extractor, double width) {
        TableColumn<T, String> c = new TableColumn<>(title);
        c.setCellValueFactory(cell -> new SimpleStringProperty(extractor.apply(cell.getValue())));
        c.setPrefWidth(width);
        return c;
    }
}
