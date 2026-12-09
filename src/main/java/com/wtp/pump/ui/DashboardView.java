package com.wtp.pump.ui;

import com.wtp.pump.model.AiAnalysisResult;
import com.wtp.pump.model.AlertNotification;
import com.wtp.pump.model.DetectionSeverity;
import com.wtp.pump.model.OperatingState;
import com.wtp.pump.model.SensorReading;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.chart.CategoryAxis;
import javafx.scene.chart.LineChart;
import javafx.scene.chart.NumberAxis;
import javafx.scene.chart.XYChart;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ListCell;
import javafx.scene.control.ListView;
import javafx.scene.control.ProgressBar;
import javafx.scene.control.ScrollPane;
import javafx.scene.layout.ColumnConstraints;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;

import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Map;

/**
 * Live industrial SCADA dashboard tab displaying real-time KPIs, Edge AI explainable diagnostics,
 * multi-sensor real-time charts, and live anomaly/fault alert notifications.
 */
public class DashboardView {

    private static final int MAX_CHART_POINTS = 40;
    private static final DateTimeFormatter TIME_FMT = DateTimeFormatter.ofPattern("HH:mm:ss")
            .withZone(ZoneId.systemDefault());

    private final Label lblVoltage = new Label("0.0 V");
    private final Label lblVoltageSub = new Label("Nominal: 230 V");
    private final Label lblCurrent = new Label("0.00 A");
    private final Label lblCurrentSub = new Label("Nominal: 4.2 A");
    private final Label lblPower = new Label("0 W");
    private final Label lblPowerSub = new Label("0.00 kW | PF 0.86");
    private final Label lblTemp = new Label("0.0 °C");
    private final Label lblTempSub = new Label("Motor Casing");
    private final Label lblVibration = new Label("0.00 mm/s");
    private final Label lblVibrationSub = new Label("RMS Velocity");
    private final Label lblHealth = new Label("100.0%");
    private final ProgressBar healthBar = new ProgressBar(1.0);

    // Edge AI diagnostic card widgets
    private final Label lblAiSeverityBadge = new Label("NOMINAL");
    private final Label lblAiPrimaryFault = new Label("Normal Operation");
    private final Label lblAiSecondaryFaults = new Label("Secondary: None");
    private final Label lblAiConfidence = new Label("Confidence: --%");
    private final Label lblAiAnomalyScore = new Label("Anomaly Score: 0.00");
    private final ProgressBar anomalyScoreBar = new ProgressBar(0.0);
    private final Label lblAiSummary = new Label("Awaiting telemetry frames...");
    private final Label lblAiAction = new Label("Start monitoring to run local Edge AI analysis.");
    private final VBox featureContribBox = new VBox(5);

    // Real-time chart series
    private final XYChart.Series<String, Number> voltageSeries = new XYChart.Series<>();
    private final XYChart.Series<String, Number> currentSeries = new XYChart.Series<>();
    private final XYChart.Series<String, Number> powerSeries = new XYChart.Series<>();
    private final XYChart.Series<String, Number> tempSeries = new XYChart.Series<>();
    private final XYChart.Series<String, Number> vibSeries = new XYChart.Series<>();

    // Alerts feed
    private final ObservableList<AlertNotification> alertItems = FXCollections.observableArrayList();
    private final Label lblAlertCount = new Label("0 active");

    private final Node root;

    public DashboardView() {
        this.root = buildLayout();
    }

    public Node getRoot() {
        return root;
    }

    private Node buildLayout() {
        // Top KPI Grid (6 cards)
        GridPane kpiGrid = new GridPane();
        kpiGrid.setHgap(10);
        kpiGrid.setVgap(10);
        for (int i = 0; i < 6; i++) {
            ColumnConstraints cc = new ColumnConstraints();
            cc.setPercentWidth(100.0 / 6.0);
            cc.setHgrow(Priority.ALWAYS);
            kpiGrid.getColumnConstraints().add(cc);
        }

        kpiGrid.add(buildKpiCard("SUPPLY VOLTAGE", lblVoltage, lblVoltageSub, "#38bdf8"), 0, 0);
        kpiGrid.add(buildKpiCard("MOTOR CURRENT", lblCurrent, lblCurrentSub, "#22d3ee"), 1, 0);
        kpiGrid.add(buildKpiCard("ACTIVE POWER", lblPower, lblPowerSub, "#a78bfa"), 2, 0);
        kpiGrid.add(buildKpiCard("MOTOR TEMP", lblTemp, lblTempSub, "#fb923c"), 3, 0);
        kpiGrid.add(buildKpiCard("VIBRATION RMS", lblVibration, lblVibrationSub, "#facc15"), 4, 0);
        kpiGrid.add(buildHealthCard(), 5, 0);

        // Middle: Edge AI Explainable Diagnostics + Charts on Left, Alert Feed on Right
        VBox aiCard = buildEdgeAiCard();
        GridPane chartsPane = buildChartsGrid();
        VBox.setVgrow(chartsPane, Priority.ALWAYS);

        VBox leftColumn = new VBox(10, aiCard, chartsPane);
        HBox.setHgrow(leftColumn, Priority.ALWAYS);

        VBox alertSidebar = buildAlertSidebar();
        alertSidebar.setPrefWidth(320);
        alertSidebar.setMinWidth(290);
        alertSidebar.setMaxWidth(360);

        HBox bodySplit = new HBox(12, leftColumn, alertSidebar);
        VBox.setVgrow(bodySplit, Priority.ALWAYS);

        VBox main = new VBox(12, kpiGrid, bodySplit);
        main.setPadding(new Insets(12));

        ScrollPane scroll = new ScrollPane(main);
        scroll.setFitToWidth(true);
        scroll.setFitToHeight(true);
        return scroll;
    }

    private VBox buildKpiCard(String title, Label valueLbl, Label subLbl, String accentHex) {
        Label t = new Label(title);
        t.getStyleClass().add("kpi-title");
        valueLbl.getStyleClass().add("kpi-value");
        valueLbl.setStyle("-fx-text-fill: " + accentHex + ";");
        subLbl.getStyleClass().add("kpi-sub");

        VBox card = new VBox(4, t, valueLbl, subLbl);
        card.getStyleClass().add("kpi-card");
        return card;
    }

    private VBox buildHealthCard() {
        Label t = new Label("PUMP HEALTH");
        t.getStyleClass().add("kpi-title");
        lblHealth.getStyleClass().add("kpi-value");
        lblHealth.setStyle("-fx-text-fill: #34d399;");
        healthBar.setMaxWidth(Double.MAX_VALUE);
        healthBar.setPrefHeight(10);

        VBox card = new VBox(6, t, lblHealth, healthBar);
        card.getStyleClass().add("kpi-card");
        return card;
    }

    private VBox buildEdgeAiCard() {
        Label header = new Label("EDGE AI FAULT & ANOMALY DIAGNOSTICS (LOCAL EXPLAINABLE ENGINE)");
        header.getStyleClass().add("section-title");

        lblAiSeverityBadge.getStyleClass().addAll("status-pill", "status-normal");
        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        HBox titleRow = new HBox(10, header, spacer, lblAiConfidence, lblAiSeverityBadge);
        titleRow.setAlignment(Pos.CENTER_LEFT);

        lblAiPrimaryFault.setStyle("-fx-font-size: 16px; -fx-font-weight: bold; -fx-text-fill: #f8fafc;");
        lblAiSecondaryFaults.setStyle("-fx-font-size: 11px; -fx-text-fill: #94a3b8;");
        lblAiAnomalyScore.setStyle("-fx-font-size: 12px; -fx-font-weight: bold; -fx-text-fill: #38bdf8;");
        anomalyScoreBar.setPrefWidth(200);
        anomalyScoreBar.setPrefHeight(10);

        HBox scoreRow = new HBox(10, lblAiPrimaryFault, new Region(), lblAiAnomalyScore, anomalyScoreBar);
        HBox.setHgrow(scoreRow.getChildren().get(1), Priority.ALWAYS);
        scoreRow.setAlignment(Pos.CENTER_LEFT);

        lblAiSummary.setWrapText(true);
        lblAiSummary.setStyle("-fx-font-size: 12px; -fx-text-fill: #cbd5e1;");
        lblAiAction.setWrapText(true);
        lblAiAction.setStyle("-fx-font-size: 11px; -fx-text-fill: #38bdf8;");

        VBox leftDetails = new VBox(6, scoreRow, lblAiSecondaryFaults, lblAiSummary, lblAiAction);
        HBox.setHgrow(leftDetails, Priority.ALWAYS);

        Label contribTitle = new Label("AI Feature Attribution");
        contribTitle.setStyle("-fx-font-size: 11px; -fx-font-weight: bold; -fx-text-fill: #94a3b8;");
        VBox rightAttrib = new VBox(5, contribTitle, featureContribBox);
        rightAttrib.setPrefWidth(270);
        rightAttrib.setMinWidth(240);

        HBox contentRow = new HBox(16, leftDetails, rightAttrib);

        VBox card = new VBox(8, titleRow, contentRow);
        card.getStyleClass().add("card");
        return card;
    }

    private GridPane buildChartsGrid() {
        GridPane grid = new GridPane();
        grid.setHgap(10);
        grid.setVgap(10);

        for (int i = 0; i < 6; i++) {
            ColumnConstraints cc = new ColumnConstraints();
            cc.setPercentWidth(100.0 / 6.0);
            cc.setHgrow(Priority.ALWAYS);
            grid.getColumnConstraints().add(cc);
        }

        LineChart<String, Number> voltageChart = createChart("Voltage (V)", "V", voltageSeries, "#38bdf8");
        LineChart<String, Number> currentChart = createChart("Current (A)", "A", currentSeries, "#22d3ee");
        LineChart<String, Number> powerChart = createChart("Power Consumption (W)", "W", powerSeries, "#a78bfa");
        LineChart<String, Number> tempChart = createChart("Motor Temperature (°C)", "°C", tempSeries, "#fb923c");
        LineChart<String, Number> vibChart = createChart("Vibration Velocity (mm/s)", "mm/s", vibSeries, "#facc15");

        grid.add(wrapChartCard(voltageChart), 0, 0, 2, 1);
        grid.add(wrapChartCard(currentChart), 2, 0, 2, 1);
        grid.add(wrapChartCard(powerChart), 4, 0, 2, 1);
        grid.add(wrapChartCard(tempChart), 0, 1, 3, 1);
        grid.add(wrapChartCard(vibChart), 3, 1, 3, 1);

        return grid;
    }

    private VBox wrapChartCard(LineChart<String, Number> chart) {
        chart.setMinHeight(190);
        chart.setPrefHeight(220);
        VBox box = new VBox(chart);
        box.getStyleClass().add("card");
        box.setPadding(new Insets(6));
        VBox.setVgrow(chart, Priority.ALWAYS);
        return box;
    }

    private LineChart<String, Number> createChart(
            String title,
            String yLabel,
            XYChart.Series<String, Number> series,
            String strokeHex) {
        CategoryAxis xAxis = new CategoryAxis();
        xAxis.setAnimated(false);
        NumberAxis yAxis = new NumberAxis();
        yAxis.setForceZeroInRange(false);
        yAxis.setAnimated(false);
        yAxis.setLabel(yLabel);

        LineChart<String, Number> chart = new LineChart<>(xAxis, yAxis);
        chart.setTitle(title);
        chart.setAnimated(false);
        chart.setCreateSymbols(false);
        chart.setLegendVisible(false);
        series.setName(title);
        chart.getData().add(series);

        chart.sceneProperty().addListener((obs, oldS, newS) -> {
            if (newS != null && series.getNode() != null) {
                series.getNode().setStyle("-fx-stroke: " + strokeHex + "; -fx-stroke-width: 2.2px;");
            }
        });
        series.nodeProperty().addListener((obs, o, node) -> {
            if (node != null) {
                node.setStyle("-fx-stroke: " + strokeHex + "; -fx-stroke-width: 2.2px;");
            }
        });
        return chart;
    }

    private VBox buildAlertSidebar() {
        Label title = new Label("LIVE ALERT NOTIFICATIONS");
        title.getStyleClass().add("section-title");

        lblAlertCount.setStyle("-fx-font-size: 11px; -fx-text-fill: #94a3b8;");
        Button btnClear = new Button("Clear");
        btnClear.setOnAction(e -> {
            alertItems.clear();
            lblAlertCount.setText("0 alerts");
        });

        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        HBox header = new HBox(8, title, spacer, lblAlertCount, btnClear);
        header.setAlignment(Pos.CENTER_LEFT);

        ListView<AlertNotification> listView = new ListView<>(alertItems);
        VBox.setVgrow(listView, Priority.ALWAYS);
        listView.setPlaceholder(new Label("No anomalies or faults detected yet."));
        listView.setCellFactory(lv -> new ListCell<>() {
            @Override
            protected void updateItem(AlertNotification item, boolean empty) {
                super.updateItem(item, empty);
                if (empty || item == null) {
                    setGraphic(null);
                    setText(null);
                    return;
                }
                boolean isFault = item.severity() == DetectionSeverity.CONFIRMED_FAULT;
                String border = isFault ? "#ef4444" : "#f59e0b";
                String bg = isFault ? "rgba(239, 68, 68, 0.14)" : "rgba(245, 158, 11, 0.12)";

                Label t = new Label(item.title());
                t.setStyle("-fx-font-weight: bold; -fx-font-size: 11px; -fx-text-fill: " + (isFault ? "#fca5a5" : "#fcd34d") + ";");
                t.setWrapText(true);

                Label meta = new Label(String.format("%s  |  Score %.2f  |  Conf %.0f%%",
                        TIME_FMT.format(item.timestamp()), item.anomalyScore(), item.confidencePercent()));
                meta.setStyle("-fx-font-size: 10px; -fx-text-fill: #94a3b8;");

                Label msg = new Label(item.message());
                msg.setWrapText(true);
                msg.setStyle("-fx-font-size: 11px; -fx-text-fill: #cbd5e1;");

                VBox box = new VBox(3, t, meta, msg);
                box.setStyle("-fx-background-color: " + bg + "; -fx-border-color: " + border
                        + "; -fx-border-radius: 6; -fx-background-radius: 6; -fx-padding: 7;");
                setGraphic(box);
            }
        });

        VBox card = new VBox(8, header, listView);
        card.getStyleClass().add("card");
        return card;
    }

    public void updateTelemetry(SensorReading r, AiAnalysisResult ai, AlertNotification alert) {
        lblVoltage.setText(String.format("%.1f V", r.voltageV()));
        lblCurrent.setText(String.format("%.2f A", r.currentA()));
        lblPower.setText(String.format("%.0f W", r.powerWatts()));
        lblPowerSub.setText(String.format("%.2f kW | Apparent %.0f VA | PF %.2f",
                r.powerWatts() / 1000.0, r.apparentPowerVA(), r.powerFactor()));
        lblTemp.setText(String.format("%.1f °C", r.temperatureC()));
        lblVibration.setText(String.format("%.2f mm/s", r.vibrationMmPerS()));

        double health = ai.healthScorePercent();
        lblHealth.setText(String.format("%.1f%%", health));
        healthBar.setProgress(Math.max(0.0, Math.min(1.0, health / 100.0)));
        String healthColor = health >= 80 ? "#34d399" : (health >= 55 ? "#fbbf24" : "#f87171");
        lblHealth.setStyle("-fx-font-size: 22px; -fx-font-weight: bold; -fx-text-fill: " + healthColor + ";");
        healthBar.setStyle("-fx-accent: " + healthColor + ";");

        // Edge AI Diagnostic update
        lblAiPrimaryFault.setText(ai.primaryFault().getDisplayName());
        lblAiSecondaryFaults.setText(ai.secondaryFaults().isEmpty()
                ? "Secondary Indicators: None"
                : "Secondary Indicators: " + ai.secondaryFaults().stream()
                .map(f -> f.getDisplayName()).reduce((a, b) -> a + ", " + b).orElse(""));
        lblAiConfidence.setText(String.format("Confidence: %.1f%%", ai.confidencePercent()));
        lblAiAnomalyScore.setText(String.format("Anomaly Score: %.2f", ai.anomalyScore()));
        anomalyScoreBar.setProgress(ai.anomalyScore());
        String scoreColor = ai.anomalyScore() < 0.42 ? "#10b981" : (ai.anomalyScore() < 0.65 ? "#f59e0b" : "#ef4444");
        anomalyScoreBar.setStyle("-fx-accent: " + scoreColor + ";");

        lblAiSummary.setText(ai.diagnosticSummary());
        lblAiAction.setText("Recommended Action: " + ai.recommendedAction());

        lblAiSeverityBadge.getStyleClass().removeAll("status-normal", "status-anomaly", "status-fault", "status-sensor");
        if (ai.operatingState() == OperatingState.SENSOR_FAULT) {
            lblAiSeverityBadge.setText("SENSOR FAULT");
            lblAiSeverityBadge.getStyleClass().add("status-sensor");
        } else if (ai.severity() == DetectionSeverity.CONFIRMED_FAULT) {
            lblAiSeverityBadge.setText("CONFIRMED PHYSICAL FAULT");
            lblAiSeverityBadge.getStyleClass().add("status-fault");
        } else if (ai.severity() == DetectionSeverity.ANOMALY_DETECTED) {
            lblAiSeverityBadge.setText("EARLY ANOMALY DETECTED");
            lblAiSeverityBadge.getStyleClass().add("status-anomaly");
        } else {
            lblAiSeverityBadge.setText("NOMINAL OPERATION");
            lblAiSeverityBadge.getStyleClass().add("status-normal");
        }

        // Feature Attribution bars
        featureContribBox.getChildren().clear();
        for (Map.Entry<String, Double> e : ai.featureContributions().entrySet()) {
            double pct = Math.max(0.0, Math.min(1.0, e.getValue()));
            Label name = new Label(String.format("%s (%.0f%%)", e.getKey(), pct * 100.0));
            name.setStyle("-fx-font-size: 10px; -fx-text-fill: #cbd5e1;");
            ProgressBar pb = new ProgressBar(pct);
            pb.setMaxWidth(Double.MAX_VALUE);
            pb.setPrefHeight(6);
            featureContribBox.getChildren().addAll(name, pb);
        }

        // Real-time Charts
        String ts = TIME_FMT.format(r.timestamp());
        appendChartPoint(voltageSeries, ts, r.voltageV());
        appendChartPoint(currentSeries, ts, r.currentA());
        appendChartPoint(powerSeries, ts, r.powerWatts());
        appendChartPoint(tempSeries, ts, r.temperatureC());
        appendChartPoint(vibSeries, ts, r.vibrationMmPerS());

        // Live Alert feed
        if (alert != null) {
            alertItems.add(0, alert);
            if (alertItems.size() > 80) {
                alertItems.remove(alertItems.size() - 1);
            }
            lblAlertCount.setText(alertItems.size() + " alerts");
        }
    }

    private void appendChartPoint(XYChart.Series<String, Number> series, String label, double value) {
        if (Double.isNaN(value) || Double.isInfinite(value)) {
            return;
        }
        series.getData().add(new XYChart.Data<>(label, value));
        if (series.getData().size() > MAX_CHART_POINTS) {
            series.getData().remove(0);
        }
    }
}
