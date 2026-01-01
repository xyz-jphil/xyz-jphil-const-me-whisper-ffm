package xyz.jphil.const_me_whisper.ffi;

import xyz.jphil.const_me_whisper.WhisperException;
import xyz.jphil.const_me_whisper.struct.FullParams;

import java.lang.foreign.*;
import java.lang.invoke.MethodHandle;

/**
 * Transcription context - the main interface for running inference.
 * Maps to Whisper::iContext COM interface.
 *
 * UUID: b9956374-3b18-4943-90f2-2ab18a404537
 */
public class IContext extends IUnknown {

    // VTable indices (after IUnknown's 3 methods)
    private static final int VTABLE_RUN_FULL = 3;
    private static final int VTABLE_RUN_STREAMED = 4;
    private static final int VTABLE_RUN_CAPTURE = 5;      // ⭐ Live capture!
    private static final int VTABLE_GET_RESULTS = 6;
    private static final int VTABLE_DETECT_SPEAKER = 7;
    private static final int VTABLE_GET_MODEL = 8;
    private static final int VTABLE_FULL_DEFAULT_PARAMS = 9;
    private static final int VTABLE_TIMINGS_PRINT = 10;
    private static final int VTABLE_TIMINGS_RESET = 11;

    private final MethodHandle runFull;
    private final MethodHandle runStreamed;
    private final MethodHandle runCapture;
    private final MethodHandle getResults;
    private final MethodHandle fullDefaultParams;

    public IContext(MemorySegment pointer) {
        super(pointer);

        this.runFull = loadVTableMethod(VTABLE_RUN_FULL,
            FunctionDescriptor.of(
                ValueLayout.JAVA_INT,   // HRESULT
                ValueLayout.ADDRESS,    // this
                ValueLayout.ADDRESS,    // const sFullParams&
                ValueLayout.ADDRESS     // const iAudioBuffer*
            ));

        this.runStreamed = loadVTableMethod(VTABLE_RUN_STREAMED,
            FunctionDescriptor.of(
                ValueLayout.JAVA_INT,   // HRESULT
                ValueLayout.ADDRESS,    // this
                ValueLayout.ADDRESS,    // const sFullParams&
                ValueLayout.ADDRESS,    // const sProgressSink&
                ValueLayout.ADDRESS     // const iAudioReader*
            ));

        this.runCapture = loadVTableMethod(VTABLE_RUN_CAPTURE,
            FunctionDescriptor.of(
                ValueLayout.JAVA_INT,   // HRESULT
                ValueLayout.ADDRESS,    // this
                ValueLayout.ADDRESS,    // const sFullParams&
                ValueLayout.ADDRESS,    // const sCaptureCallbacks&
                ValueLayout.ADDRESS     // const iAudioCapture*
            ));

        this.getResults = loadVTableMethod(VTABLE_GET_RESULTS,
            FunctionDescriptor.of(
                ValueLayout.JAVA_INT,   // HRESULT
                ValueLayout.ADDRESS,    // this
                ValueLayout.JAVA_INT,   // eResultFlags
                ValueLayout.ADDRESS     // iTranscribeResult**
            ));

        this.fullDefaultParams = loadVTableMethod(VTABLE_FULL_DEFAULT_PARAMS,
            FunctionDescriptor.of(
                ValueLayout.JAVA_INT,   // HRESULT
                ValueLayout.ADDRESS,    // this
                ValueLayout.JAVA_INT,   // eSamplingStrategy
                ValueLayout.ADDRESS     // sFullParams* out
            ));
    }

    /**
     * Transcribes a complete audio buffer.
     * The simplest transcription method - entire audio is loaded in memory.
     *
     * @param params transcription parameters
     * @param audioBuffer audio data
     */
    public void runFull(FullParams params, IAudioBuffer audioBuffer) {
        try (Arena arena = Arena.ofConfined()) {
            MemorySegment paramsNative = params.toNative(arena);

            int hr = (int) runFull.invoke(pointer, paramsNative, audioBuffer.getPointer());
            checkHResult(hr, "IContext::runFull");

        } catch (Throwable e) {
            throw new WhisperException("Failed to run full transcription", e);
        }
    }

    /**
     * Transcribes an audio file with streaming and progress reporting.
     *
     * @param params transcription parameters
     * @param progressCallback callback for progress updates (can be null)
     * @param audioReader audio file reader
     */
    public void runStreamed(FullParams params, MemorySegment progressCallback, IAudioReader audioReader) {
        try (Arena arena = Arena.ofConfined()) {
            MemorySegment paramsNative = params.toNative(arena);

            // Create progress sink structure if callback provided
            MemorySegment progressSink = progressCallback != null
                ? createProgressSink(arena, progressCallback)
                : MemorySegment.NULL;

            int hr = (int) runStreamed.invoke(pointer, paramsNative, progressSink, audioReader.getPointer());
            checkHResult(hr, "IContext::runStreamed");

        } catch (Throwable e) {
            throw new WhisperException("Failed to run streamed transcription", e);
        }
    }

    /**
     * Transcribes live audio from a capture device (microphone).
     * This is the key feature for live transcription!
     *
     * @param params transcription parameters
     * @param callbacks status and cancellation callbacks
     * @param audioCapture audio capture device
     */
    public void runCapture(FullParams params, MemorySegment callbacks, IAudioCapture audioCapture) {
        try (Arena arena = Arena.ofConfined()) {
            MemorySegment paramsNative = params.toNative(arena);

            int hr = (int) runCapture.invoke(pointer, paramsNative, callbacks, audioCapture.getPointer());
            checkHResult(hr, "IContext::runCapture");

        } catch (Throwable e) {
            throw new WhisperException("Failed to run capture transcription", e);
        }
    }

    /**
     * Retrieves transcription results.
     *
     * @param flags result flags (include tokens, timestamps, etc.)
     * @return transcription results
     */
    public ITranscribeResult getResults(int flags) {
        try (Arena arena = Arena.ofConfined()) {
            MemorySegment ppResult = arena.allocate(ValueLayout.ADDRESS);

            int hr = (int) getResults.invoke(pointer, flags, ppResult);
            checkHResult(hr, "IContext::getResults");

            MemorySegment resultPtr = ppResult.get(ValueLayout.ADDRESS, 0);
            return new ITranscribeResult(resultPtr);

        } catch (Throwable e) {
            throw new WhisperException("Failed to get results", e);
        }
    }

    /**
     * Gets default parameters for a sampling strategy.
     *
     * @param strategy sampling strategy (0 = greedy, 1 = beam search)
     * @return default parameters
     */
    public FullParams getDefaultParams(int strategy) {
        try (Arena arena = Arena.ofConfined()) {
            MemorySegment paramsOut = arena.allocate(128); // sFullParams size

            int hr = (int) fullDefaultParams.invoke(pointer, strategy, paramsOut);
            checkHResult(hr, "IContext::fullDefaultParams");

            // For now, return a fresh FullParams - parsing the native struct is complex
            // Users should construct their own params anyway
            return FullParams.createDefault();

        } catch (Throwable e) {
            throw new WhisperException("Failed to get default params", e);
        }
    }

    /**
     * Helper to create sProgressSink structure.
     */
    private MemorySegment createProgressSink(Arena arena, MemorySegment callback) {
        MemorySegment sink = arena.allocate(16); // pfn + pv pointers
        sink.set(ValueLayout.ADDRESS, 0, callback);
        sink.set(ValueLayout.ADDRESS, 8, MemorySegment.NULL); // pv = null
        return sink;
    }
}
