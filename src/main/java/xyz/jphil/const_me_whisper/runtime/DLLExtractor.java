package xyz.jphil.const_me_whisper.runtime;

import xyz.jphil.const_me_whisper.WhisperException;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

/**
 * Utility to extract Whisper.dll from JAR resources to user home directory.
 * The DLL is bundled in the JAR and extracted on first run.
 */
public class DLLExtractor {

    private static final String DLL_RESOURCE_PATH = "/native/Whisper.dll";
    private static final Path RUNTIME_DIR = Path.of(System.getProperty("user.home"),
            "xyz-jphil", "const-me-whisper-ffm");
    private static final Path DLL_PATH = RUNTIME_DIR.resolve("Whisper.dll");

    private static boolean extracted = false;

    /**
     * Ensures Whisper.dll is extracted and returns its absolute path.
     * If DLL already exists, it is not re-extracted unless force=true.
     *
     * @return absolute path to Whisper.dll
     */
    public static synchronized String ensureDLLExtracted() {
        return ensureDLLExtracted(false);
    }

    /**
     * Ensures Whisper.dll is extracted and returns its absolute path.
     *
     * @param force if true, always re-extract even if DLL exists
     * @return absolute path to Whisper.dll
     */
    public static synchronized String ensureDLLExtracted(boolean force) {
        if (extracted && !force) {
            return DLL_PATH.toAbsolutePath().toString();
        }

        try {
            // Create runtime directory if it doesn't exist
            if (!Files.exists(RUNTIME_DIR)) {
                Files.createDirectories(RUNTIME_DIR);
                System.out.println("Created runtime directory: " + RUNTIME_DIR);
            }

            // Check if DLL already exists (skip extraction unless forced)
            if (Files.exists(DLL_PATH) && !force) {
                System.out.println("Using existing Whisper.dll: " + DLL_PATH);
                extracted = true;
                return DLL_PATH.toAbsolutePath().toString();
            }

            // Extract DLL from JAR
            System.out.println("Extracting Whisper.dll from JAR...");
            try (InputStream is = DLLExtractor.class.getResourceAsStream(DLL_RESOURCE_PATH)) {
                if (is == null) {
                    throw new WhisperException(
                        "Whisper.dll not found in JAR resources at: " + DLL_RESOURCE_PATH +
                        "\nPlease ensure Whisper.dll is placed in src/main/resources/native/", 0);
                }

                Files.copy(is, DLL_PATH, StandardCopyOption.REPLACE_EXISTING);
                System.out.println("Extracted Whisper.dll to: " + DLL_PATH);
            }

            extracted = true;
            return DLL_PATH.toAbsolutePath().toString();

        } catch (IOException e) {
            throw new WhisperException("Failed to extract Whisper.dll: " + e.getMessage(), e);
        }
    }

    /**
     * Gets the runtime directory where DLL and config files are stored.
     */
    public static Path getRuntimeDirectory() {
        return RUNTIME_DIR;
    }

    /**
     * Gets the path where Whisper.dll should be located.
     */
    public static Path getDLLPath() {
        return DLL_PATH;
    }

    /**
     * Checks if Whisper.dll exists in the runtime directory.
     */
    public static boolean isDLLExtracted() {
        return Files.exists(DLL_PATH);
    }
}
