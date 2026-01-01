package xyz.jphil.const_me_whisper.cli;

import picocli.CommandLine;
import picocli.CommandLine.Command;
import picocli.CommandLine.Option;
import picocli.CommandLine.Parameters;
import xyz.jphil.const_me_whisper.cli.config.CLIConfig;
import xyz.jphil.const_me_whisper.cli.output.ColoredOutputFormatter;
import xyz.jphil.const_me_whisper.cli.output.ExportFormatter;
import xyz.jphil.const_me_whisper.ffi.*;
import xyz.jphil.const_me_whisper.model.WhisperModel;
import xyz.jphil.const_me_whisper.model.TranscriptionContext;
import xyz.jphil.const_me_whisper.runtime.DLLExtractor;
import xyz.jphil.const_me_whisper.struct.FullParams;
import xyz.jphil.const_me_whisper.struct.Segment;
import xyz.jphil.const_me_whisper.struct.Token;

import java.awt.*;
import java.awt.datatransfer.StringSelection;
import java.io.FileWriter;
import java.io.IOException;
import java.lang.foreign.*;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Main CLI application for Const-me Whisper transcription.
 * Supports file transcription with various output formats.
 */
@Command(name = "whisper-cli",
         mixinStandardHelpOptions = true,
         version = "1.0.0",
         description = "Transcribe audio files using Const-me Whisper")
public class WhisperCLI implements Callable<Integer> {

    @Parameters(index = "0..*",
                description = "Audio files to transcribe (mp3, wav, etc.)")
    private List<Path> audioFiles;

    @Option(names = {"-m", "--model"},
            description = "Model to use (nickname or path). Default: from config or ggml-base.bin")
    private String modelPath;

    @Option(names = {"-o", "--output"},
            description = "Output file (default: same as input with .txt extension, or stdout if multiple files)")
    private Path outputFile;

    @Option(names = {"--stdout"},
            description = "Force output to stdout even for single file")
    private boolean forceStdout = false;

    @Option(names = {"-f", "--format"},
            description = "Output format: ${COMPLETION-CANDIDATES} (default: TIMESTAMPED_TEXT)")
    private ExportFormatter.Format format = ExportFormatter.Format.TIMESTAMPED_TEXT;

    @Option(names = {"--no-color"},
            description = "Disable colored output")
    private boolean noColor = false;

    @Option(names = {"--copy"},
            description = "Copy output to clipboard (only works with single file)")
    private boolean copyToClipboard = false;

    @Option(names = {"-l", "--language"},
            description = "Language code (en, de, fr, etc.) or 'auto' for auto-detect. Default: auto")
    private String language;

    @Option(names = {"-t", "--threads"},
            description = "CPU threads for encoder (used even with GPU). Default: 4")
    private Integer cpuThreads;

    @Option(names = {"--debug"},
            description = "Enable debug output")
    private boolean debug = false;

    @Option(names = {"--list-models"},
            description = "List registered models and exit")
    private boolean listModels = false;

    @Option(names = {"--add-model"},
            description = "Add a model: --add-model nickname=/path/to/model.bin")
    private String addModel;

    @Option(names = {"--set-default"},
            description = "Set default model: --set-default nickname")
    private String setDefault;

    private CLIConfig config;

    @Override
    public Integer call() throws Exception {
        // Extract DLL first
        System.out.println("Initializing Const-me Whisper CLI...");
        DLLExtractor.ensureDLLExtracted();

        // Load configuration
        config = CLIConfig.load();

        // Handle model management commands
        if (listModels) {
            return handleListModels();
        }

        if (addModel != null) {
            return handleAddModel();
        }

        if (setDefault != null) {
            return handleSetDefault();
        }

        // Validate input files
        if (audioFiles == null || audioFiles.isEmpty()) {
            System.err.println("Error: No audio files specified");
            System.err.println("Usage: whisper-cli [OPTIONS] <audio-file> [<audio-file>...]");
            return 1;
        }

        // Validate copy to clipboard (only for single file)
        if (copyToClipboard && audioFiles.size() > 1) {
            System.err.println("Error: --copy can only be used with a single input file");
            return 1;
        }

        // Determine model to use
        String actualModelPath = resolveModelPath();
        if (!Files.exists(Path.of(actualModelPath))) {
            System.err.println("Error: Model not found: " + actualModelPath);
            System.err.println("Specify model with -m or add models with --add-model");
            return 1;
        }

        // Transcribe files
        return transcribeFiles(actualModelPath);
    }

    private int handleListModels() {
        System.out.println("Registered Models:");
        System.out.println("==================");

        if (config.getModelRegistry().isEmpty()) {
            System.out.println("(No models registered)");
            System.out.println("\nUse --add-model to register a model:");
            System.out.println("  whisper-cli --add-model base=C:\\path\\to\\ggml-base.bin");
        } else {
            for (var entry : config.getModelRegistry().entrySet()) {
                String nickname = entry.getKey();
                String path = entry.getValue();
                boolean exists = Files.exists(Path.of(path));
                System.out.printf("  %-15s -> %s %s%n",
                    nickname, path, exists ? "" : "[NOT FOUND]");
            }
        }

        System.out.println("\nDefault Model: " +
            (config.getDefaultModelPath() != null ? config.getDefaultModelPath() : "(none)"));
        return 0;
    }

    private int handleAddModel() {
        String[] parts = addModel.split("=", 2);
        if (parts.length != 2) {
            System.err.println("Error: Invalid format. Use: nickname=/path/to/model.bin");
            return 1;
        }

        String nickname = parts[0].trim();
        String path = parts[1].trim();

        if (!Files.exists(Path.of(path))) {
            System.err.println("Warning: Model file not found: " + path);
            System.err.println("Adding anyway...");
        }

        config.addModel(nickname, path);

        // If this is the first (and only) model, set it as default
        if (config.getModelRegistry().size() == 1 && config.getDefaultModelPath() == null) {
            config.setDefaultModelPath(path);
            System.out.println("Added model: " + nickname + " -> " + path);
            System.out.println("Set as default (first model registered)");
        } else {
            System.out.println("Added model: " + nickname + " -> " + path);
        }

        config.save();
        System.out.println("Configuration saved to: " + CLIConfig.getConfigPath());
        return 0;
    }

    private int handleSetDefault() {
        // Check if it's a registered nickname
        if (config.getModelRegistry().containsKey(setDefault)) {
            String path = config.getModelRegistry().get(setDefault);
            config.setDefaultModelPath(path);
            config.save();
            System.out.println("Default model set to: " + setDefault + " (" + path + ")");
            System.out.println("Configuration saved to: " + CLIConfig.getConfigPath());
            return 0;
        } else {
            System.err.println("Error: Model not found: " + setDefault);
            System.err.println("Use --list-models to see registered models");
            return 1;
        }
    }

    private String resolveModelPath() {
        // Priority: CLI argument > config default > single registered model > fallback
        if (modelPath != null) {
            return config.getModelPath(modelPath);  // Resolve nickname or use as path
        } else if (config.getDefaultModelPath() != null) {
            return config.getDefaultModelPath();
        } else if (config.getModelRegistry().size() == 1) {
            // If there's only one registered model, use it automatically
            String onlyModel = config.getModelRegistry().values().iterator().next();
            System.out.println("Using only registered model: " + onlyModel);
            return onlyModel;
        } else {
            return "ggml-base.bin";  // Last resort fallback
        }
    }

    private int transcribeFiles(String modelPath) throws Exception {
        System.out.println("Loading model: " + modelPath);
        WhisperModel model = WhisperModel.load(modelPath);

        System.out.println("Model loaded: " + (model.isMultilingual() ? "multilingual" : "English-only"));
        System.out.println();

        // Determine output strategy
        boolean singleFile = audioFiles.size() == 1;
        boolean useStdout = forceStdout || (!singleFile && outputFile == null);

        for (int i = 0; i < audioFiles.size(); i++) {
            Path audioFile = audioFiles.get(i);

            if (!singleFile) {
                System.out.printf("\n[%d/%d] Processing: %s%n", i + 1, audioFiles.size(), audioFile);
            } else {
                System.out.println("Processing: " + audioFile);
            }

            if (!Files.exists(audioFile)) {
                System.err.println("Error: File not found: " + audioFile);
                continue;
            }

            // Transcribe (output is streamed to console during transcription)
            String result = transcribeFile(model, audioFile);

            // Determine output file for this transcription
            Path outFile = null;
            if (outputFile != null) {
                // Explicit output file specified
                outFile = singleFile ? outputFile : null;  // Only for single file
            } else if (singleFile && !useStdout) {
                // Auto-generate output filename: input.mp3 -> input.txt
                String filename = audioFile.getFileName().toString();
                int lastDot = filename.lastIndexOf('.');
                String baseName = lastDot > 0 ? filename.substring(0, lastDot) : filename;
                outFile = audioFile.getParent() != null
                    ? audioFile.getParent().resolve(baseName + ".txt")
                    : Path.of(baseName + ".txt");
            }

            // Write to file if needed
            if (outFile != null) {
                try (FileWriter writer = new FileWriter(outFile.toFile())) {
                    writer.write(result);  // Already plain text (no colors)
                }
                System.out.println("Saved to: " + outFile);
            }

            // Copy to clipboard (only for single file)
            if (copyToClipboard && singleFile) {
                copyToSystemClipboard(result);
            }

            if (!singleFile) {
                System.out.println();
            }
        }

        model.close();
        return 0;
    }

    // Shared state for streaming callback
    private volatile IContext streamingContext;
    private volatile ColoredOutputFormatter streamingColorFormatter;
    private volatile StringBuilder streamingPlainOutput;
    private volatile AtomicInteger processedSegments;
    private volatile boolean streamingTimestamps;
    private volatile boolean streamingDebug;

    /**
     * Callback method invoked by native code when new segments are available.
     * Signature: HRESULT __cdecl (iContext* ctx, uint32_t n_new, void* user_data)
     */
    public int onNewSegment(MemorySegment contextPtr, int nNew, MemorySegment userData) {
        try {
            // Get results with tokens from the context
            int flags = 0x1 | 0x2;  // Tokens + Timestamps
            ITranscribeResult result = streamingContext.getResults(flags);

            List<Segment> segments = result.getSegments();
            List<Token> tokens = result.getTokens();

            // Only process the new segments (last nNew)
            int startIdx = Math.max(0, segments.size() - nNew);

            for (int i = startIdx; i < segments.size(); i++) {
                Segment segment = segments.get(i);

                // Show timestamp if enabled
                if (streamingTimestamps) {
                    String timestamp = formatTimestampRange(segment.beginTime(), segment.endTime());
                    System.out.print(streamingColorFormatter.formatTimestamp(timestamp) + " ");
                }

                // Colorize tokens for this segment
                if (!tokens.isEmpty()) {
                    int firstToken = segment.firstToken();
                    int tokenCount = segment.tokenCount();

                    for (int j = 0; j < tokenCount && (firstToken + j) < tokens.size(); j++) {
                        Token token = tokens.get(firstToken + j);

                        // Skip special tokens
                        if (token.isSpecial()) {
                            continue;
                        }

                        String tokenText = token.text();
                        if (tokenText == null || tokenText.isEmpty()) {
                            continue;
                        }

                        // Print with color
                        System.out.print(streamingColorFormatter.formatToken(token));

                        // Accumulate plain text
                        streamingPlainOutput.append(tokenText);
                    }
                } else {
                    // Fallback to segment text
                    System.out.print(segment.text());
                    streamingPlainOutput.append(segment.text());
                }

                System.out.println();  // End of segment

                // Ensure spacing
                if (!streamingPlainOutput.toString().endsWith(" ")) {
                    streamingPlainOutput.append(" ");
                }

                processedSegments.incrementAndGet();
            }

            // Flush output immediately
            System.out.flush();

            result.close();
            return 0;  // S_OK

        } catch (Exception e) {
            System.err.println("Error in segment callback: " + e.getMessage());
            return -1;  // Error
        }
    }

    private String transcribeFile(WhisperModel model, Path audioFile) throws Exception {
        IMediaFoundation mf = model.getMediaFoundation();
        IContext context = model.createContext().getContext();

        // Create transcription parameters
        String langParam = language != null ? language : config.getLanguage();
        if ("auto".equalsIgnoreCase(langParam)) {
            langParam = null;
        }

        // Initialize streaming state
        streamingContext = context;
        streamingColorFormatter = new ColoredOutputFormatter(!noColor && config.isColorOutput());
        streamingPlainOutput = new StringBuilder();
        processedSegments = new AtomicInteger(0);
        streamingTimestamps = !copyToClipboard && format == ExportFormatter.Format.TIMESTAMPED_TEXT;
        streamingDebug = debug;

        // Use global arena for callback lifetime
        try (Arena arena = Arena.ofShared()) {
            // Create upcall stub for the new segment callback
            // Signature: HRESULT __cdecl (iContext* ctx, uint32_t n_new, void* user_data)
            MethodHandle callbackHandle;
            try {
                callbackHandle = MethodHandles.lookup().bind(this, "onNewSegment",
                    MethodType.methodType(int.class, MemorySegment.class, int.class, MemorySegment.class));
            } catch (Exception e) {
                throw new RuntimeException("Failed to create callback handle", e);
            }

            FunctionDescriptor callbackDescriptor = FunctionDescriptor.of(
                ValueLayout.JAVA_INT,     // HRESULT return
                ValueLayout.ADDRESS,      // iContext* ctx
                ValueLayout.JAVA_INT,     // uint32_t n_new
                ValueLayout.ADDRESS       // void* user_data
            );

            Linker linker = Linker.nativeLinker();
            MemorySegment callbackStub = linker.upcallStub(callbackHandle, callbackDescriptor, arena);

            if (debug) {
                System.out.println("[DEBUG] Created upcall stub for streaming callback");
            }

            FullParams params = FullParams.createDefault()
                .withLanguage(langParam != null ? langParam : "en")
                .withCpuThreads(cpuThreads != null ? cpuThreads : config.getCpuThreads())
                .withPrintProgress(false)
                .withPrintTimestamps(false)
                .withTokenTimestamps(true)
                .withNewSegmentCallback(callbackStub, MemorySegment.NULL);

            // Load audio
            IAudioBuffer audioBuffer = mf.loadAudioFile(audioFile.toString(), false);

            System.out.println("Transcribing (streaming)...");
            System.out.println();

            long startTime = System.currentTimeMillis();

            // Run transcription - callback will be invoked for each new segment
            context.runFull(params, audioBuffer);

            long elapsed = System.currentTimeMillis() - startTime;

            System.out.println();
            System.out.printf("Transcription complete in %.2f seconds (%d segments)%n",
                elapsed / 1000.0, processedSegments.get());

            // Cleanup
            audioBuffer.close();
            context.close();

            return streamingPlainOutput.toString().trim();
        } finally {
            // Clear streaming state
            streamingContext = null;
            streamingColorFormatter = null;
        }
    }

    private void copyToSystemClipboard(String text) {
        try {
            StringSelection selection = new StringSelection(text);
            Toolkit.getDefaultToolkit().getSystemClipboard().setContents(selection, selection);
            System.out.println("Copied to clipboard!");
        } catch (Exception e) {
            System.err.println("Warning: Failed to copy to clipboard: " + e.getMessage());
        }
    }

    // Helper method for ExportFormatter access
    private String formatTimestampRange(java.time.Duration begin, java.time.Duration end) {
        return String.format("[%s - %s]",
            formatDuration(begin),
            formatDuration(end));
    }

    private String formatDuration(java.time.Duration d) {
        long hours = d.toHours();
        long mins = d.toMinutesPart();
        long secs = d.toSecondsPart();
        long millis = d.toMillisPart();

        if (hours > 0) {
            return String.format("%02d:%02d:%02d.%03d", hours, mins, secs, millis);
        } else {
            return String.format("%02d:%02d.%03d", mins, secs, millis);
        }
    }

    public static void main(String[] args) {
        xyz.jphil.windows_console_set_unicode_output.WindowsConsoleSetUnicodeOutput.enable();
        int exitCode = new CommandLine(new WhisperCLI()).execute(args);
        System.exit(exitCode);
    }
}
