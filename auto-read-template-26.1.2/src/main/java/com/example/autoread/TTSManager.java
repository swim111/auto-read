package com.example.autoread;

import net.fabricmc.loader.api.FabricLoader;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStreamWriter;
import java.io.PrintWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

public class TTSManager {
    private static float speed = 1.0f;
    private static float volume = 1.0f;
    private static volatile PrintWriter bridgeInput;
    private static volatile Process bridgeProcess;

    static final byte PLATFORM_WIN = 1;
    static final byte PLATFORM_MAC = 2;
    private static final byte PLATFORM = platform();
    private static final int MAX_RATE = 500;
    private static final int DEFAULT_RATE = MAX_RATE / 2;
    private static volatile boolean bridgeReady;

    private static byte platform() {
        String os = System.getProperty("os.name").toLowerCase();
        if (os.contains("win")) return PLATFORM_WIN;
        if (os.contains("mac")) return PLATFORM_MAC;
        return 0;
    }

    public static boolean isWindows() { return PLATFORM == PLATFORM_WIN; }
    public static boolean isMac() { return PLATFORM == PLATFORM_MAC; }

    static {
        DebugLog.log("TTSManager static init, platform=" + (PLATFORM == PLATFORM_WIN ? "WIN" : PLATFORM == PLATFORM_MAC ? "MAC" : "UNKNOWN"));
        Thread init = new Thread(() -> {
            try {
                switch (PLATFORM) {
                    case PLATFORM_WIN -> startWin();
                    case PLATFORM_MAC -> startMac();
                }
                bridgeReady = true;
                DebugLog.log("TTS bridge started OK");
            } catch (Exception e) {
                DebugLog.log("TTS bridge start FAILED: " + e);
            }
        }, "TTS-Bridge-Init");
        init.setDaemon(true);
        init.start();
    }

    private static void startMac() throws IOException {
        Path dir = FabricLoader.getInstance().getGameDir().resolve("auto-read");
        Files.createDirectories(dir);
        Path binary = dir.resolve("tts_bridge");

        if (!Files.exists(binary)) {
            try (InputStream in = TTSManager.class.getClassLoader()
                    .getResourceAsStream("tts_bridge")) {
                if (in != null) {
                    Files.copy(in, binary, StandardCopyOption.REPLACE_EXISTING);
                    binary.toFile().setExecutable(true);
                    DebugLog.log("Extracted tts_bridge binary");
                } else {
                    DebugLog.log("tts_bridge resource NOT FOUND in jar");
                }
            }
        }

        Process proc = new ProcessBuilder(binary.toString())
                .redirectError(ProcessBuilder.Redirect.DISCARD)
                .start();
        bridgeProcess = proc;
        bridgeInput = new PrintWriter(new OutputStreamWriter(
                proc.getOutputStream(), StandardCharsets.UTF_8), true);
        bridgeInput.println(" ");
        bridgeInput.println("@vol:100");
        bridgeInput.println("@rate:" + DEFAULT_RATE);
    }

    private static void startWin() throws IOException {
        DebugLog.log("startWin: begin");
        Path dir = FabricLoader.getInstance().getGameDir().resolve("auto-read");
        Files.createDirectories(dir);
        Path script = dir.resolve("tts_bridge.ps1");

        String ps =
            "[Console]::InputEncoding = [System.Text.Encoding]::UTF8\n" +
            "$v = New-Object -ComObject SAPI.SpVoice\n" +
            "$v.Rate = 0; $v.Volume = 100\n" +
            "$v.Speak('', 1)\n" +
            "while ($true) {\n" +
            "  $line = [Console]::In.ReadLine()\n" +
            "  if ($line -eq $null) { break }\n" +
            "  if ($line.Length -eq 0) { continue }\n" +
            "  if ($line[0] -eq '@') {\n" +
            "    $rest = $line.Substring(1)\n" +
            "    if ($rest.StartsWith('rate:')) {\n" +
            "      $r = [int]::Parse($rest.Substring(5))\n" +
            "      $v.Rate = [Math]::Round(($r / 250 - 1) * 10)\n" +
            "    } elseif ($rest.StartsWith('vol:')) {\n" +
            "      $vol = [int]::Parse($rest.Substring(4))\n" +
            "      $v.Volume = $vol\n" +
            "    }\n" +
            "  } else {\n" +
            "    $v.Speak('', 2)\n" +
            "    $v.Speak($line, 1)\n" +
            "  }\n" +
            "}\n";
        Files.writeString(script, ps);
        DebugLog.log("startWin: wrote PS bridge to " + script);

        Process proc = new ProcessBuilder(
                "powershell", "-NoProfile", "-NonInteractive",
                "-ExecutionPolicy", "Bypass", "-File", script.toString())
                .redirectError(ProcessBuilder.Redirect.DISCARD)
                .redirectOutput(ProcessBuilder.Redirect.DISCARD)
                .start();
        bridgeProcess = proc;
        bridgeInput = new PrintWriter(new OutputStreamWriter(
                proc.getOutputStream(), StandardCharsets.UTF_8), true);
        bridgeInput.println(" ");
        bridgeInput.println("@vol:100");
        bridgeInput.println("@rate:" + DEFAULT_RATE);

        new Thread(() -> {
            try {
                Thread.sleep(1000);
                if (!proc.isAlive()) {
                    DebugLog.log("startWin: PowerShell DIED exitCode=" + proc.exitValue());
                } else {
                    DebugLog.log("startWin: PowerShell alive after 1s");
                }
            } catch (Exception ignored) {}
        }, "TTS-Win-Monitor").start();
        DebugLog.log("startWin: PowerShell started, encoding=UTF-8");
    }

    public static void setSpeed(float rate) {
        speed = Math.max(0.5f, Math.min(2.0f, rate));
        if (bridgeInput != null) {
            bridgeInput.println("@rate:" + Math.round(DEFAULT_RATE * speed));
        }
    }

    public static float getSpeed() {
        return speed;
    }

    public static void setVolume(float vol) {
        volume = Math.max(0.0f, Math.min(1.0f, vol));
        if (bridgeInput != null) {
            bridgeInput.println("@vol:" + Math.round(volume * 100));
        }
    }

    public static float getVolume() {
        return volume;
    }

    public static void speak(String text) {
        if (text == null || text.isBlank()) return;
        if (text.charAt(0) == '@') return;

        long deadline = System.currentTimeMillis() + 5000;
        while (!bridgeReady && System.currentTimeMillis() < deadline) {
            try { Thread.sleep(50); } catch (InterruptedException e) { break; }
        }

        if (bridgeInput == null) {
            DebugLog.log("speak DROPPED (no bridge): " + text);
            return;
        }
        if (bridgeProcess != null && !bridgeProcess.isAlive()) {
            DebugLog.log("speak DROPPED (bridge DEAD, exit=" + bridgeProcess.exitValue() + "): " + text);
            return;
        }
        DebugLog.log("speak: " + text);
        bridgeInput.println(text);
    }
}
