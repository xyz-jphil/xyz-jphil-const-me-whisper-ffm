package xyz.jphil.const_me_whisper.cli.config;

import xyz.jphil.const_me_whisper.WhisperException;
import xyz.jphil.const_me_whisper.runtime.DLLExtractor;

import java.io.*;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

/**
 * Configuration management for the CLI application.
 * Stores settings in XML format at: %USERPROFILE%/xyz-jphil/const-me-whisper-ffm/Const-me-Whisper-Settings.xml
 */
public class CLIConfig {

    private static final String CONFIG_FILENAME = "Const-me-Whisper-Settings.xml";
    private static final Path CONFIG_PATH = DLLExtractor.getRuntimeDirectory().resolve(CONFIG_FILENAME);

    private String defaultModelPath;
    private final Map<String, String> modelRegistry = new LinkedHashMap<>();  // nickname -> path
    private int cpuThreads = 4;
    private String language = "auto";  // auto-detect by default
    private boolean colorOutput = true;

    private CLIConfig() {
    }

    /**
     * Loads configuration from disk, or creates default if not exists.
     */
    public static CLIConfig load() {
        if (Files.exists(CONFIG_PATH)) {
            return loadFromFile();
        } else {
            return createDefault();
        }
    }

    /**
     * Creates a default configuration.
     */
    private static CLIConfig createDefault() {
        CLIConfig config = new CLIConfig();
        config.defaultModelPath = null;
        config.cpuThreads = 4;
        config.language = "auto";  // auto-detect
        config.colorOutput = true;
        return config;
    }

    /**
     * Loads configuration from XML file.
     */
    private static CLIConfig loadFromFile() {
        try {
            Properties props = new Properties();
            try (InputStream is = Files.newInputStream(CONFIG_PATH)) {
                props.loadFromXML(is);
            }

            CLIConfig config = new CLIConfig();
            config.defaultModelPath = props.getProperty("defaultModelPath");
            config.cpuThreads = Integer.parseInt(props.getProperty("cpuThreads", "4"));
            config.language = props.getProperty("language", "auto");
            config.colorOutput = Boolean.parseBoolean(props.getProperty("colorOutput", "true"));

            // Load model registry
            int modelCount = Integer.parseInt(props.getProperty("modelRegistry.count", "0"));
            for (int i = 0; i < modelCount; i++) {
                String nickname = props.getProperty("modelRegistry." + i + ".nickname");
                String path = props.getProperty("modelRegistry." + i + ".path");
                if (nickname != null && path != null) {
                    config.modelRegistry.put(nickname, path);
                }
            }

            return config;
        } catch (Exception e) {
            System.err.println("Warning: Failed to load config, using defaults: " + e.getMessage());
            return createDefault();
        }
    }

    /**
     * Saves configuration to XML file.
     */
    public void save() {
        try {
            // Ensure directory exists
            Files.createDirectories(CONFIG_PATH.getParent());

            Properties props = new Properties();
            if (defaultModelPath != null) {
                props.setProperty("defaultModelPath", defaultModelPath);
            }
            props.setProperty("cpuThreads", String.valueOf(cpuThreads));
            props.setProperty("language", language);
            props.setProperty("colorOutput", String.valueOf(colorOutput));

            // Save model registry
            props.setProperty("modelRegistry.count", String.valueOf(modelRegistry.size()));
            int i = 0;
            for (Map.Entry<String, String> entry : modelRegistry.entrySet()) {
                props.setProperty("modelRegistry." + i + ".nickname", entry.getKey());
                props.setProperty("modelRegistry." + i + ".path", entry.getValue());
                i++;
            }

            try (OutputStream os = Files.newOutputStream(CONFIG_PATH)) {
                props.storeToXML(os, "Const-me Whisper CLI Settings");
            }

        } catch (IOException e) {
            throw new WhisperException("Failed to save configuration: " + e.getMessage(), e);
        }
    }

    // Getters and setters

    public String getDefaultModelPath() {
        return defaultModelPath;
    }

    public void setDefaultModelPath(String defaultModelPath) {
        this.defaultModelPath = defaultModelPath;
    }

    public Map<String, String> getModelRegistry() {
        return Collections.unmodifiableMap(modelRegistry);
    }

    public void addModel(String nickname, String path) {
        modelRegistry.put(nickname, path);
    }

    public void removeModel(String nickname) {
        modelRegistry.remove(nickname);
    }

    public String getModelPath(String nicknameOrPath) {
        // First check if it's a registered nickname
        if (modelRegistry.containsKey(nicknameOrPath)) {
            return modelRegistry.get(nicknameOrPath);
        }
        // Otherwise treat as direct path
        return nicknameOrPath;
    }

    public int getCpuThreads() {
        return cpuThreads;
    }

    public void setCpuThreads(int cpuThreads) {
        this.cpuThreads = cpuThreads;
    }

    public String getLanguage() {
        return language;
    }

    public void setLanguage(String language) {
        this.language = language;
    }

    public boolean isColorOutput() {
        return colorOutput;
    }

    public void setColorOutput(boolean colorOutput) {
        this.colorOutput = colorOutput;
    }

    public static Path getConfigPath() {
        return CONFIG_PATH;
    }
}
