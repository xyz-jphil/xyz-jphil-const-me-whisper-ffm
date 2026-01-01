package xyz.jphil.const_me_whisper.examples;

import xyz.jphil.const_me_whisper.model.TranscriptionContext;
import xyz.jphil.const_me_whisper.model.WhisperModel;
import xyz.jphil.const_me_whisper.struct.CaptureParams;
import xyz.jphil.const_me_whisper.struct.FullParams;

import java.nio.file.Path;
import java.util.Scanner;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Example demonstrating live microphone transcription.
 * This showcases the key feature of Const-me Whisper: live capture transcription!
 */
public class LiveCaptureExample {

    public static void main(String[] args) {
        System.out.println("=== Whisper Live Transcription Demo ===");
        System.out.println();

        // Check for model path argument
        if (args.length == 0) {
            System.err.println("Usage: java LiveCaptureExample <path-to-model.bin>");
            System.err.println("Example: java LiveCaptureExample ggml-medium.bin");
            System.exit(1);
        }

        String modelPath = args[0];
        if (!Path.of(modelPath).toFile().exists()) {
            System.err.println("Error: Model file not found: " + modelPath);
            System.exit(1);
        }

        try {
            runLiveTranscription(modelPath);
        } catch (Exception e) {
            System.err.println("Error: " + e.getMessage());
            e.printStackTrace();
            System.exit(1);
        }
    }

    private static void runLiveTranscription(String modelPath) {
        System.out.println("Loading model: " + modelPath);

        try (WhisperModel model = WhisperModel.load(modelPath)) {
            System.out.println("Model loaded: " + model);
            System.out.println();

            // List available microphones
            System.out.println("Available microphones:");
            AtomicBoolean foundDevices = new AtomicBoolean(false);

            try (TranscriptionContext context = model.createContext()) {
                context.listMicrophones(device -> {
                    System.out.println("  - " + device.displayName());
                    System.out.println("    Endpoint: " + device.endpoint());
                    foundDevices.set(true);
                });

                if (!foundDevices.get()) {
                    System.err.println("No microphones found!");
                    return;
                }

                System.out.println();

                // Configure transcription parameters
                FullParams params = FullParams.createDefault()
                    .withLanguage("en")
                    .withCpuThreads(4)
                    .withPrintProgress(true)
                    .withPrintTimestamps(true);

                // Configure capture parameters
                CaptureParams captureParams = CaptureParams.createDefault()
                    .withMinDuration(2.0f)      // Min 2 seconds of audio
                    .withMaxDuration(10.0f)     // Max 10 seconds per chunk
                    .withDropStartSilence(0.5f) // Drop first 0.5s of silence
                    .withPauseDuration(0.5f);   // 0.5s pause = end of speech

                System.out.println("Transcription parameters: " + params);
                System.out.println("Capture parameters: " + captureParams);
                System.out.println();
                System.out.println("Starting live transcription...");
                System.out.println("Speak into your microphone. Press Ctrl+C to stop.");
                System.out.println("=" .repeat(60));
                System.out.println();

                // Start live transcription
                context.transcribeLive(
                    null, // Use default microphone
                    params,
                    captureParams,
                    status -> {
                        // Status callback - shows capture state
                        switch (status) {
                            case LISTENING -> System.out.print(".");
                            case VOICE -> System.out.print("🎤");
                            case TRANSCRIBING -> System.out.println("\n[Transcribing...]");
                            case STALLED -> System.out.println("\n[WARNING: Audio stalled]");
                        }
                    },
                    segments -> {
                        // Result callback - called when transcription is ready
                        System.out.println("\n--- Transcription Result ---");
                        for (var segment : segments) {
                            System.out.println(segment);
                        }
                        System.out.println("----------------------------\n");
                    }
                );
            }
        }

        System.out.println("\nTranscription session ended.");
    }

    /**
     * Interactive mode with user prompts.
     */
    private static void runInteractive(String modelPath) {
        Scanner scanner = new Scanner(System.in);

        System.out.print("Enter language code (default: en): ");
        String language = scanner.nextLine().trim();
        if (language.isEmpty()) {
            language = "en";
        }

        System.out.print("Translate to English? (y/n, default: n): ");
        boolean translate = scanner.nextLine().trim().equalsIgnoreCase("y");

        System.out.print("Min capture duration (seconds, default: 2.0): ");
        String minDurStr = scanner.nextLine().trim();
        float minDuration = minDurStr.isEmpty() ? 2.0f : Float.parseFloat(minDurStr);

        System.out.print("Max capture duration (seconds, default: 10.0): ");
        String maxDurStr = scanner.nextLine().trim();
        float maxDuration = maxDurStr.isEmpty() ? 10.0f : Float.parseFloat(maxDurStr);

        try (WhisperModel model = WhisperModel.load(modelPath);
             TranscriptionContext context = model.createContext()) {

            FullParams params = FullParams.createDefault()
                .withLanguage(language)
                .withTranslate(translate)
                .withCpuThreads(4);

            CaptureParams captureParams = CaptureParams.createDefault()
                .withMinDuration(minDuration)
                .withMaxDuration(maxDuration);

            System.out.println("\nConfiguration:");
            System.out.println("  Language: " + language);
            System.out.println("  Translate: " + translate);
            System.out.println("  Capture: " + minDuration + "s - " + maxDuration + "s");
            System.out.println("\nStarting transcription... (Ctrl+C to stop)\n");

            context.transcribeLive(null, params, captureParams,
                status -> System.out.print(status == TranscriptionContext.CaptureStatus.VOICE ? "🎤" : "."),
                segments -> {
                    System.out.println("\n📝 " + segments.get(0).text());
                });
        }
    }
}
