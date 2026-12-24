package services;

import util.ConfigUtil;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Invokes local Tesseract OCR via ProcessBuilder to read Indian license plates.
 * Executable and tessdata paths are configurable via config/db.properties or env vars.
 * Never throws on OCR failure; returns FAILED or UNAVAILABLE so officers can enter manually.
 */
public class TesseractOcrService {
    private static final long TIMEOUT_SECONDS = 12;
    private static final Pattern PLATE_STRICT = Pattern.compile("[A-Z]{2}[0-9]{1,2}[A-Z]{1,3}[0-9]{4}");
    private static final Pattern PLATE_LOOSE = Pattern.compile("[A-Z]{2}[\\s\\-]*[0-9]{1,2}[\\s\\-]*[A-Z]{1,3}[\\s\\-]*[0-9]{4}");

    public record OcrResult(String status, String rawText, String extractedPlate) {
    }

    private final ConfigUtil config;

    public TesseractOcrService(ConfigUtil config) {
        this.config = config;
    }

    public OcrResult extractPlate(Path imagePath) {
        Path exe = resolveExecutable();
        if (exe == null) {
            return new OcrResult("UNAVAILABLE",
                    "Tesseract executable not found. Configure ocr.tesseract.path in config/db.properties.",
                    null);
        }
        if (imagePath == null || !Files.isRegularFile(imagePath)) {
            return new OcrResult("FAILED", "Evidence image file not found.", null);
        }

        Path tessdata = resolveTessdata(exe);
        List<String> cmd = new ArrayList<>();
        cmd.add(exe.toString());
        cmd.add(imagePath.toString());
        cmd.add("stdout");
        if (tessdata != null) {
            cmd.add("--tessdata-dir");
            cmd.add(tessdata.toString());
        }
        cmd.add("-l");
        cmd.add("eng");
        cmd.add("--psm");
        cmd.add("6");
        cmd.add("-c");
        cmd.add("tessedit_char_whitelist=ABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789- ");

        Process process = null;
        try {
            ProcessBuilder pb = new ProcessBuilder(cmd);
            pb.redirectErrorStream(true);
            process = pb.start();

            ByteArrayOutputStream out = new ByteArrayOutputStream();
            try (InputStream in = process.getInputStream()) {
                byte[] buf = new byte[4096];
                int n;
                while ((n = in.read(buf)) != -1) {
                    if (out.size() < 64 * 1024) {
                        out.write(buf, 0, n);
                    }
                }
            }

            boolean finished = process.waitFor(TIMEOUT_SECONDS, TimeUnit.SECONDS);
            if (!finished) {
                process.destroyForcibly();
                return new OcrResult("FAILED", "OCR timed out after " + TIMEOUT_SECONDS + " seconds.", null);
            }

            String raw = out.toString(StandardCharsets.UTF_8).trim();
            if (raw.length() > 2000) {
                raw = raw.substring(0, 2000);
            }
            if (process.exitValue() != 0) {
                return new OcrResult("FAILED", raw.isEmpty() ? "Tesseract exited with code " + process.exitValue() : raw, null);
            }

            String plate = findPlate(raw);
            if (plate != null) {
                return new OcrResult("SUCCESS", raw, plate);
            }
            return new OcrResult("FAILED", raw.isEmpty() ? "(No text detected)" : raw, null);
        } catch (IOException | InterruptedException e) {
            if (e instanceof InterruptedException) {
                Thread.currentThread().interrupt();
            }
            return new OcrResult("UNAVAILABLE", "Unable to execute Tesseract OCR: " + e.getMessage(), null);
        } finally {
            if (process != null && process.isAlive()) {
                process.destroyForcibly();
            }
        }
    }

    public String getConfiguredExecutableDisplay() {
        Path exe = resolveExecutable();
        return exe != null ? exe.toString() : "(not found)";
    }

    private Path resolveExecutable() {
        List<String> candidates = new ArrayList<>();
        if (config.getTesseractPath() != null && !config.getTesseractPath().isBlank()) {
            candidates.add(config.getTesseractPath());
        }
        candidates.add("C:\\Users\\Admin\\Downloads\\tesseract.exe");
        candidates.add("C:\\Program Files\\Tesseract-OCR\\tesseract.exe");
        candidates.add("C:\\Program Files (x86)\\Tesseract-OCR\\tesseract.exe");
        candidates.add("/usr/bin/tesseract");
        candidates.add("/usr/local/bin/tesseract");

        for (String c : candidates) {
            try {
                Path p = Paths.get(c).toAbsolutePath().normalize();
                if (Files.isRegularFile(p)) {
                    return p;
                }
            } catch (Exception ignored) {
                // try next
            }
        }
        return null;
    }

    private Path resolveTessdata(Path exe) {
        List<String> candidates = new ArrayList<>();
        if (config.getTessdataPath() != null && !config.getTessdataPath().isBlank()) {
            candidates.add(config.getTessdataPath());
        }
        candidates.add("C:\\Users\\Admin\\Downloads\\tessdata");
        candidates.add("/usr/share/tesseract-ocr/5/tessdata");
        candidates.add("/usr/share/tesseract-ocr/4.00/tessdata");
        if (exe != null && exe.getParent() != null) {
            candidates.add(exe.getParent().resolve("tessdata").toString());
        }
        for (String c : candidates) {
            try {
                Path p = Paths.get(c).toAbsolutePath().normalize();
                if (Files.isDirectory(p)) {
                    return p;
                }
            } catch (Exception ignored) {
                // try next
            }
        }
        return null;
    }

    static String findPlate(String rawText) {
        if (rawText == null || rawText.isBlank()) {
            return null;
        }
        String upper = rawText.toUpperCase();

        // Pass 1: Loose regex matching spaces/hyphens inside plate text
        Matcher loose = PLATE_LOOSE.matcher(upper);
        if (loose.find()) {
            String compact = loose.group().replaceAll("[\\s\\-]+", "");
            if (PLATE_STRICT.matcher(compact).matches()) {
                return compact;
            }
        }

        // Pass 2: Collapse all non-alphanumerics
        String stripped = upper.replaceAll("[^A-Z0-9]", "");
        Matcher strict = PLATE_STRICT.matcher(stripped);
        if (strict.find()) {
            return strict.group();
        }
        return null;
    }
}
