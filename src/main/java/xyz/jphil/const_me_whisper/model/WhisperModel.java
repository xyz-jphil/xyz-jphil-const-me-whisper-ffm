package xyz.jphil.const_me_whisper.model;

import xyz.jphil.const_me_whisper.WhisperException;
import xyz.jphil.const_me_whisper.struct.FullParams;

import java.lang.foreign.Arena;
import java.lang.foreign.MemorySegment;
import java.nio.file.Path;
import xyz.jphil.const_me_whisper.ffi.*;
/**
 * High-level Java-friendly API for Whisper transcription.
 * Wraps the low-level FFI interfaces with safer, more convenient methods.
 */
public class WhisperModel implements AutoCloseable {

    private final IModel model;
    private final IMediaFoundation mediaFoundation;
    private final Arena arena;

    private WhisperModel(IModel model, IMediaFoundation mediaFoundation) {
        this.model = model;
        this.mediaFoundation = mediaFoundation;
        this.arena = Arena.ofAuto();
    }

    /**
     * Loads a Whisper model from a GGML file.
     *
     * @param modelPath path to model file (e.g., "ggml-medium.bin")
     * @return WhisperModel instance
     */
    public static WhisperModel load(String modelPath) {
        return load(Path.of(modelPath));
    }

    /**
     * Loads a Whisper model from a GGML file.
     *
     * @param modelPath path to model file
     * @return WhisperModel instance
     */
    public static WhisperModel load(Path modelPath) {
        if (!modelPath.toFile().exists()) {
            throw new WhisperException("Model file not found: " + modelPath, 0);
        }

        // Initialize Media Foundation
        MemorySegment mfPtr = WhisperLibrary.initMediaFoundation();
        IMediaFoundation mf = new IMediaFoundation(mfPtr);

        // Select best GPU (prefer NVIDIA over Intel integrated)
        String selectedGPU = WhisperLibrary.selectBestGPU();

        // Load model with GPU setup
        try (Arena arena = Arena.ofConfined()) {
            // Create sModelSetup struct (16 bytes on x64):
            // - eModelImplementation impl (uint32_t, 4 bytes) = 1 (GPU)
            // - uint32_t flags (4 bytes) = 0
            // - const wchar_t* adapter (8 bytes) = pointer to GPU name or nullptr
            MemorySegment setup = arena.allocate(16);
            setup.set(java.lang.foreign.ValueLayout.JAVA_INT, 0, 1);  // impl = GPU (1)
            setup.set(java.lang.foreign.ValueLayout.JAVA_INT, 4, 0);  // flags = 0

            // Set adapter name if specific GPU was selected
            if (selectedGPU != null) {
                MemorySegment adapterName = StringUtil.allocateUtf16String(arena, selectedGPU);
                setup.set(java.lang.foreign.ValueLayout.ADDRESS, 8, adapterName);
            } else {
                setup.set(java.lang.foreign.ValueLayout.ADDRESS, 8, MemorySegment.NULL); // adapter = nullptr (use default)
            }

            MemorySegment modelPtr = WhisperLibrary.loadModel(
                modelPath.toAbsolutePath().toString(),
                setup,
                null // no callbacks
            );

            IModel model = new IModel(modelPtr);
            return new WhisperModel(model, mf);
        }
    }

    /**
     * Creates a transcription context.
     * Use one context per transcription session.
     *
     * @return new transcription context
     */
    public TranscriptionContext createContext() {
        IContext context = model.createContext();
        return new TranscriptionContext(context, mediaFoundation);
    }

    /**
     * Checks if this is a multilingual model.
     */
    public boolean isMultilingual() {
        return model.isMultilingual();
    }

    /**
     * Converts a token ID to its string representation.
     */
    public String tokenToString(int tokenId) {
        return model.stringFromToken(tokenId);
    }

    /**
     * Creates default transcription parameters.
     */
    public static FullParams defaultParams() {
        return FullParams.createDefault()
            .withCpuThreads(4)
            .withLanguage("en")
            .withPrintProgress(true)
            .withPrintTimestamps(true);
    }

    /**
     * Gets the Media Foundation interface for audio operations.
     */
    public IMediaFoundation getMediaFoundation() {
        return mediaFoundation;
    }

    @Override
    public void close() {
        model.close();
        mediaFoundation.close();
    }

    @Override
    public String toString() {
        return String.format("WhisperModel[multilingual=%s]", isMultilingual());
    }
}
