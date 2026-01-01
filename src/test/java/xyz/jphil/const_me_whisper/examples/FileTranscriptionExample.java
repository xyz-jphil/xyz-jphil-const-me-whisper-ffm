package xyz.jphil.const_me_whisper.examples;

import xyz.jphil.const_me_whisper.model.TranscriptionContext;
import xyz.jphil.const_me_whisper.model.WhisperModel;
import xyz.jphil.const_me_whisper.struct.FullParams;
import xyz.jphil.const_me_whisper.struct.Segment;

import java.nio.file.Path;
import java.util.List;

/**
 * Example demonstrating audio file transcription.
 */
public class FileTranscriptionExample {

    public static void main(String[] args) {
        if (args.length < 2) {
            System.err.println("Usage: java FileTranscriptionExample <model.bin> <audio-file>");
            System.err.println("Example: java FileTranscriptionExample ggml-medium.bin speech.wav");
            System.exit(1);
        }

        String modelPath = args[0];
        String audioPath = args[1];

        // Validate files exist
        if (!Path.of(modelPath).toFile().exists()) {
            System.err.println("Model file not found: " + modelPath);
            System.exit(1);
        }
        if (!Path.of(audioPath).toFile().exists()) {
            System.err.println("Audio file not found: " + audioPath);
            System.exit(1);
        }

        System.out.println("=== Whisper File Transcription ===");
        System.out.println("Model: " + modelPath);
        System.out.println("Audio: " + audioPath);
        System.out.println();

        try {
            transcribeFile(modelPath, audioPath);
        } catch (Exception e) {
            System.err.println("Error: " + e.getMessage());
            e.printStackTrace();
            System.exit(1);
        }
    }

    private static void transcribeFile(String modelPath, String audioPath) {
        System.out.println("Loading model...");

        try (WhisperModel model = WhisperModel.load(modelPath)) {
            System.out.println("Model loaded: " + model);
            System.out.println();

            // Create transcription context
            try (TranscriptionContext context = model.createContext()) {

                // Configure parameters
                FullParams params = FullParams.createDefault()
                    .withLanguage("en")
                    .withCpuThreads(4)
                    .withPrintTimestamps(true)
                    .withTokenTimestamps(false);

                System.out.println("Transcribing (this may take a while)...");
                long startTime = System.currentTimeMillis();

                // Option 1: Simple transcription (loads entire file)
                List<Segment> segments = context.transcribeFile(audioPath, params);

                long elapsed = System.currentTimeMillis() - startTime;

                // Print results
                System.out.println("\n=== Transcription Results ===");
                System.out.println("Segments: " + segments.size());
                System.out.println("Time: " + (elapsed / 1000.0) + "s");
                System.out.println();

                for (int i = 0; i < segments.size(); i++) {
                    Segment segment = segments.get(i);
                    System.out.printf("[%3d] %s%n", i + 1, segment);
                }

                // Calculate audio duration
                if (!segments.isEmpty()) {
                    Segment last = segments.get(segments.size() - 1);
                    double audioSeconds = last.endTime().toMillis() / 1000.0;
                    double rtf = elapsed / 1000.0 / audioSeconds;
                    System.out.printf("%nReal-time factor: %.2fx%n", rtf);
                    System.out.println("(Lower is faster: 0.5x = transcribes 2x faster than realtime)");
                }
            }
        }

        System.out.println("\nDone!");
    }

    /**
     * Example with progress reporting for large files.
     */
    private static void transcribeFileWithProgress(String modelPath, String audioPath) {
        try (WhisperModel model = WhisperModel.load(modelPath);
             TranscriptionContext context = model.createContext()) {

            FullParams params = FullParams.createDefault()
                .withLanguage("en")
                .withPrintProgress(true);

            System.out.println("Transcribing with progress updates...");

            // Streaming transcription with progress
            List<Segment> segments = context.transcribeFileStreaming(
                audioPath,
                params,
                progress -> System.out.printf("\rProgress: %.1f%%", progress * 100)
            );

            System.out.println("\n\nResults:");
            segments.forEach(System.out::println);
        }
    }
}
