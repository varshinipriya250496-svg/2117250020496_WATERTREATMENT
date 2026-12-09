package com.wtp.pump;

/**
 * Non-JavaFX Application launcher class.
 * Allows running directly in Eclipse IDE ("Run As -> Java Application") without manual module-path VM arguments.
 */
public final class Launcher {
    private Launcher() {
    }

    public static void main(String[] args) {
        PumpMonitorApp.main(args);
    }
}
