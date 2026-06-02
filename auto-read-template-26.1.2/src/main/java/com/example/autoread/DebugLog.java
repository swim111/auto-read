package com.example.autoread;

import java.io.FileWriter;
import java.io.PrintWriter;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;

public class DebugLog {
    private static final DateTimeFormatter TF = DateTimeFormatter.ofPattern("HH:mm:ss.SSS");
    private static PrintWriter writer;
    private static boolean enabled;

    static {
        try {
            if (isWindows()) {
                Path desktop = Paths.get(System.getProperty("user.home"), "Desktop");
                if (!Files.isDirectory(desktop)) {
                    desktop = Paths.get(System.getProperty("user.home"), "桌面");
                }
                Path logFile = desktop.resolve("auto-read-debug.log");
                writer = new PrintWriter(new FileWriter(logFile.toFile(), true), true);
                enabled = true;
                log("=== DebugLog initialized, file=" + logFile);
            }
        } catch (Exception e) {
            enabled = false;
            System.err.println("DebugLog init failed: " + e);
        }
    }

    private static boolean isWindows() {
        return System.getProperty("os.name").toLowerCase().contains("win");
    }

    public static synchronized void log(String msg) {
        if (!enabled || writer == null) return;
        try {
            writer.println("[" + TF.format(LocalTime.now()) + "] " + msg);
            writer.flush();
        } catch (Exception ignored) {
        }
    }
}
