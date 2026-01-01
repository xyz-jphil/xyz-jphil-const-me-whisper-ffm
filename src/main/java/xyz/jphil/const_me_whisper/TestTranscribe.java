package xyz.jphil.const_me_whisper;

import xyz.jphil.const_me_whisper.model.WhisperModel;
import xyz.jphil.const_me_whisper.model.TranscriptionContext;
import xyz.jphil.const_me_whisper.struct.FullParams;
import xyz.jphil.const_me_whisper.struct.Segment;

import java.io.FileWriter;
import java.io.PrintWriter;
import java.nio.file.Path;
import java.util.List;

/**
 * Test transcription of an audio file.
 */
public class TestTranscribe {

    public static void main(String[] args) {
        if (args.length < 2) {
            System.err.println("Usage: TestTranscribe <model.bin> <audio-file>");
            System.err.println("Example: TestTranscribe ggml-small.bin audio.mp3");
            System.exit(1);
        }

        String modelPath = args[0];
        String audioPath = args[1];

        // Validate files
        if (!Path.of(modelPath).toFile().exists()) {
            System.err.println("ERROR: Model file not found: " + modelPath);
            System.exit(1);
        }
        if (!Path.of(audioPath).toFile().exists()) {
            System.err.println("ERROR: Audio file not found: " + audioPath);
            System.exit(1);
        }

        System.out.println("=".repeat(70));
        System.out.println("Whisper FFM Transcription Test");
        System.out.println("=".repeat(70));
        System.out.println("Model: " + modelPath);
        System.out.println("Audio: " + audioPath);
        System.out.println("=".repeat(70));
        System.out.println();

        try {
            transcribe(modelPath, audioPath);
        } catch (Exception e) {
            System.err.println("\nERROR: " + e.getMessage());
            e.printStackTrace();
            System.exit(1);
        }
    }

    private static void transcribe(String modelPath, String audioPath) {
        System.out.println("[1/4] Loading model...");
        long startLoad = System.currentTimeMillis();

        try (WhisperModel model = WhisperModel.load(modelPath)) {
            long loadTime = System.currentTimeMillis() - startLoad;
            System.out.printf("      Model loaded in %.2f seconds%n", loadTime / 1000.0);
            System.out.println("      Multilingual: " + model.isMultilingual());
            System.out.println();

            System.out.println("[2/4] Creating transcription context...");
            try (TranscriptionContext context = model.createContext()) {
                System.out.println("      Context created");
                System.out.println();

                System.out.println("[3/4] Configuring parameters...");
                FullParams params = FullParams.createDefault()
                    .withLanguage("en")
                    .withCpuThreads(8)
                    .withPrintTimestamps(true);
                System.out.println("      Language: English");
                System.out.println("      CPU Threads: 8");
                System.out.println();

                System.out.println("[4/4] Transcribing audio (STREAMING OUTPUT)...");
                System.out.println("      Segments appear as they are transcribed:");
                System.out.println("-".repeat(70));
                long startTranscribe = System.currentTimeMillis();

                // Use streaming API - segments appear as they're transcribed!
                List<Segment> segments = context.transcribeFileWithStreaming(audioPath, params, segment -> {
                    // This callback is invoked for each segment as it's transcribed
                    System.out.println("  >> " + segment.text());
                    System.out.flush();
                });

                long transcribeTime = System.currentTimeMillis() - startTranscribe;
                System.out.println("-".repeat(70));
                System.out.printf("      Completed in %.2f seconds%n", transcribeTime / 1000.0);
                System.out.println();

                // Print results summary
                System.out.println("=".repeat(70));
                System.out.println("TRANSCRIPTION RESULTS (FINAL)");
                System.out.println("=".repeat(70));
                System.out.println("Total segments: " + segments.size());
                System.out.println();

                // Print first 20 segments with timestamps
                int limit = Math.min(20, segments.size());
                for (int i = 0; i < limit; i++) {
                    Segment seg = segments.get(i);
                    System.out.printf("[%3d] %s%n", i + 1, seg);
                }

                if (segments.size() > limit) {
                    System.out.println("... (" + (segments.size() - limit) + " more segments)");
                }

                // Save full transcription
                String outputPath = audioPath.replaceAll("\\.[^.]+$", "_transcription.txt");
                try (PrintWriter writer = new PrintWriter(outputPath)) {
                    writer.println("Transcription of: " + audioPath);
                    writer.println("Model: " + modelPath);
                    writer.println("Segments: " + segments.size());
                    writer.println("=".repeat(70));
                    writer.println();

                    for (Segment seg : segments) {
                        writer.println(seg);
                    }
                    System.out.println();
                    System.out.println("Full transcription saved to: " + outputPath);
                } catch (java.io.FileNotFoundException e) {
                    System.err.println("Warning: Could not save transcription file: " + e.getMessage());
                }

                // Performance stats
                if (!segments.isEmpty()) {
                    Segment last = segments.get(segments.size() - 1);
                    double audioDuration = last.endTime().toMillis() / 1000.0;
                    double rtf = transcribeTime / 1000.0 / audioDuration;
                    System.out.println();
                    System.out.printf("Audio duration: %.2f seconds (%.2f minutes)%n",
                        audioDuration, audioDuration / 60.0);
                    System.out.printf("Real-time factor: %.2fx%n", rtf);
                    if (rtf < 1.0) {
                        System.out.printf("  -> %.1fx faster than realtime!%n", 1.0 / rtf);
                    }
                }
            }
        }

        System.out.println();
        System.out.println("Done!");
    }
}
