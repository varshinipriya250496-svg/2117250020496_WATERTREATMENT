package com.wtp.pump;



import com.wtp.pump.db.DatabaseManager;
import com.wtp.pump.db.PumpRepository;
import com.wtp.pump.io.MonitoringCoordinator;
import com.wtp.pump.io.PumpSimulatorService;
import com.wtp.pump.io.SerialPortService;
import com.wtp.pump.model.DetectionSeverity;
import com.wtp.pump.model.OperatingState;
import com.wtp.pump.model.TelemetrySource;
import com.wtp.pump.ui.DashboardView;
import com.wtp.pump.ui.HistoryAndFaultsView;
import com.wtp.pump.ui.SettingsAndHardwareView;
import javafx.application.Application;
import javafx.application.Platform;
import javafx.geometry.Pos;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.Tab;
import javafx.scene.control.TabPane;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.stage.Stage;

import java.nio.file.Path;
import java.util.List;
import java.util.Objects;

/**
 * Main JavaFX application for the Edge AI-Based Water Treatment Plant Pump Monitoring System.
 */
public class PumpMonitorApp extends Application {
    private MonitoringCoordinator coordinator;
    private DashboardView dashboardView;
    private HistoryAndFaultsView historyView;
    private SettingsAndHardwareView settingsView;

    private final Label lblOperatingStatus = new Label("STOPPED / IDLE");
    private final Label lblSerialStatus = new Label("Serial: Disconnected");
    private final ComboBox<TelemetrySource> cmbSourceMode = new ComboBox<>();
    private final ComboBox<PumpSimulatorService.SimulationScenario> cmbScenario = new ComboBox<>();
    private final ComboBox<SerialPortService.PortDescriptor> cmbComPorts = new ComboBox<>();
    private final Button btnConnectSerial = new Button("Connect ESP32");
    private final Button btnToggleMonitor = new Button("Pause Monitoring");

    private int uiTickCounter = 0;

    @Override
    public void start(Stage primaryStage) {
        Path dbPath = Path.of("data", "water_treatment_pump.db");
        DatabaseManager dbManager = new DatabaseManager(dbPath);
        PumpRepository repository = new PumpRepository(dbManager);
        coordinator = new MonitoringCoordinator(repository);

        dashboardView = new DashboardView();
        historyView = new HistoryAndFaultsView(repository);
        settingsView = new SettingsAndHardwareView(coordinator);

        BorderPane root = new BorderPane();
        root.setTop(buildHeaderBar());
        root.setCenter(buildMainTabs());

        wireCoordinatorCallbacks();
        refreshComPorts();

        // Start in Simulation mode automatically for immediate demonstration
        coordinator.startMonitoring();
        updateMonitorButtonText();

        Scene scene = new Scene(root, 1380, 860);
        if (getClass().getResource("/styles/industrial-theme.css") != null) {
            scene.getStylesheets().add(
                getClass().getResource("/styles/industrial-theme.css").toExternalForm()
            );
        }
        
        primaryStage.setTitle("Edge AI Water Treatment Plant Pump Monitoring System");
        primaryStage.setMinWidth(1120);
        primaryStage.setMinHeight(720);
        primaryStage.setScene(scene);
        primaryStage.setOnCloseRequest(e -> shutdownGracefully());
        primaryStage.show();
    }

    private HBox buildHeaderBar() {
        Label brand = new Label("EDGE AI PUMP MONITOR");
        brand.getStyleClass().add("brand-title");
        Label unit = new Label("WTP-UNIT-01  |  Clarifier Feed Centrifugal Pump  |  Local SQLite + Edge AI");
        unit.getStyleClass().add("brand-subtitle");
        VBox titleBox = new VBox(2, brand, unit);

        lblOperatingStatus.getStyleClass().addAll("status-pill", "status-stopped");

        cmbSourceMode.getItems().addAll(TelemetrySource.SIMULATION, TelemetrySource.ESP32_SERIAL);
        cmbSourceMode.getSelectionModel().select(TelemetrySource.SIMULATION);
        cmbSourceMode.setOnAction(e -> onSourceChanged());

        cmbScenario.getItems().addAll(PumpSimulatorService.SimulationScenario.values());
        cmbScenario.getSelectionModel().select(PumpSimulatorService.SimulationScenario.NORMAL);
        cmbScenario.setOnAction(e -> {
            PumpSimulatorService.SimulationScenario selected = cmbScenario.getValue();
            if (selected != null) {
                coordinator.getSimulatorService().setScenario(selected);
            }
        });

        cmbComPorts.setPromptText("COM Port");
        cmbComPorts.setPrefWidth(190);
        cmbComPorts.setDisable(true);

        Button btnRefreshPorts = new Button("↻");
        btnRefreshPorts.setOnAction(e -> refreshComPorts());

        btnConnectSerial.setDisable(true);
        btnConnectSerial.setOnAction(e -> onConnectDisconnectSerial());

        lblSerialStatus.getStyleClass().addAll("status-pill", "status-stopped");

        btnToggleMonitor.getStyleClass().add("btn-primary");
        btnToggleMonitor.setOnAction(e -> {
            if (coordinator.isMonitoringActive()) {
                coordinator.stopMonitoring();
                updateOperatingBadge(OperatingState.STOPPED, DetectionSeverity.NONE);
            } else {
                coordinator.startMonitoring();
            }
            updateMonitorButtonText();
        });

        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);

        HBox header = new HBox(10,
                titleBox,
                lblOperatingStatus,
                spacer,
                new Label("Source:"),
                cmbSourceMode,
                cmbScenario,
                cmbComPorts,
                btnRefreshPorts,
                btnConnectSerial,
                lblSerialStatus,
                btnToggleMonitor
        );
        header.setAlignment(Pos.CENTER_LEFT);
        header.getStyleClass().add("header-bar");
        return header;
    }

    private TabPane buildMainTabs() {
        TabPane tabPane = new TabPane();
        tabPane.setTabClosingPolicy(TabPane.TabClosingPolicy.UNAVAILABLE);

        Tab dashTab = new Tab("Live Monitoring Dashboard", dashboardView.getRoot());
        Tab histTab = new Tab("Historical Performance & Fault Logs", historyView.getRoot());
        Tab cfgTab = new Tab("Hardware, Edge AI & Settings", settingsView.getRoot());

        tabPane.getTabs().addAll(dashTab, histTab, cfgTab);
        tabPane.getSelectionModel().selectedItemProperty().addListener((obs, o, n) -> {
            if (n == histTab) {
                historyView.refreshAll();
            }
        });
        return tabPane;
    }

    private void wireCoordinatorCallbacks() {
        coordinator.setTelemetryListener(event -> Platform.runLater(() -> {
            dashboardView.updateTelemetry(event.reading(), event.analysis(), event.newAlert());
            updateOperatingBadge(event.analysis().operatingState(), event.analysis().severity());
            settingsView.refreshDiagnostics(event.reading().rawFrame());

            uiTickCounter++;
            if (uiTickCounter % 10 == 0) {
                historyView.refreshPerformance();
            }
        }));

        coordinator.setSerialStatusListener(status -> Platform.runLater(() -> {
            lblSerialStatus.getStyleClass().removeAll("status-normal", "status-anomaly", "status-fault", "status-stopped");
            switch (status) {
                case CONNECTED -> {
                    lblSerialStatus.setText("Serial: Connected");
                    lblSerialStatus.getStyleClass().add("status-normal");
                    btnConnectSerial.setText("Disconnect");
                }
                case CONNECTING -> {
                    lblSerialStatus.setText("Serial: Connecting");
                    lblSerialStatus.getStyleClass().add("status-anomaly");
                }
                case ERROR -> {
                    lblSerialStatus.setText("Serial: Error");
                    lblSerialStatus.getStyleClass().add("status-fault");
                    btnConnectSerial.setText("Connect ESP32");
                }
                case DISCONNECTED -> {
                    lblSerialStatus.setText("Serial: Disconnected");
                    lblSerialStatus.getStyleClass().add("status-stopped");
                    btnConnectSerial.setText("Connect ESP32");
                }
            }
        }));

        coordinator.setSerialLogListener(msg -> Platform.runLater(() -> settingsView.appendLog(msg)));
    }

    private void onSourceChanged() {
        TelemetrySource source = cmbSourceMode.getValue();
        boolean isSerial = source == TelemetrySource.ESP32_SERIAL;
        cmbScenario.setDisable(isSerial);
        cmbComPorts.setDisable(!isSerial);
        btnConnectSerial.setDisable(!isSerial);
        coordinator.setSourceMode(source);
        if (isSerial) {
            refreshComPorts();
        }
    }

    private void refreshComPorts() {
        List<SerialPortService.PortDescriptor> ports = coordinator.getSerialService().listAvailablePorts();
        cmbComPorts.getItems().setAll(ports);
        String preferred = coordinator.getSettings().getPreferredComPort();
        if (!ports.isEmpty()) {
            SerialPortService.PortDescriptor match = ports.stream()
                    .filter(p -> p.systemPortName().equalsIgnoreCase(preferred))
                    .findFirst()
                    .orElse(ports.get(0));
            cmbComPorts.getSelectionModel().select(match);
        }
    }

    private void onConnectDisconnectSerial() {
        if (coordinator.getSerialService().isConnected()) {
            coordinator.disconnectSerial();
            return;
        }
        SerialPortService.PortDescriptor selected = cmbComPorts.getValue();
        if (selected == null) {
            settingsView.appendLog("No COM port available/selected.");
            return;
        }
        coordinator.connectSerial(selected.systemPortName());
    }

    private void updateOperatingBadge(OperatingState state, DetectionSeverity severity) {
        lblOperatingStatus.getStyleClass().removeAll("status-normal", "status-anomaly", "status-fault", "status-sensor", "status-stopped");
        switch (state) {
            case NORMAL -> {
                lblOperatingStatus.setText("PUMP STATUS: NORMAL");
                lblOperatingStatus.getStyleClass().add("status-normal");
            }
            case ANOMALY_WARNING -> {
                lblOperatingStatus.setText("PUMP STATUS: ANOMALY WARNING");
                lblOperatingStatus.getStyleClass().add("status-anomaly");
            }
            case FAULT_CRITICAL -> {
                lblOperatingStatus.setText("PUMP STATUS: CONFIRMED FAULT");
                lblOperatingStatus.getStyleClass().add("status-fault");
            }
            case SENSOR_FAULT -> {
                lblOperatingStatus.setText("PUMP STATUS: SENSOR FAULT");
                lblOperatingStatus.getStyleClass().add("status-sensor");
            }
            case STOPPED -> {
                lblOperatingStatus.setText("PUMP STATUS: STOPPED");
                lblOperatingStatus.getStyleClass().add("status-stopped");
            }
        }
    }

    private void updateMonitorButtonText() {
        btnToggleMonitor.setText(coordinator.isMonitoringActive() ? "Pause Monitoring" : "Start Monitoring");
    }

    private void shutdownGracefully() {
        if (coordinator != null) {
            coordinator.shutdown();
        }
        Platform.exit();
    }

    public static void main(String[] args) {
        launch(args);
    }
}
