package xyz.jphil.const_me_whisper.model;

import xyz.jphil.const_me_whisper.struct.CaptureParams;
import xyz.jphil.const_me_whisper.struct.FullParams;
import xyz.jphil.const_me_whisper.struct.Segment;

import java.lang.foreign.Arena;
import java.lang.foreign.FunctionDescriptor;
import java.lang.foreign.Linker;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.ValueLayout;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.List;
import java.util.function.Consumer;
import xyz.jphil.const_me_whisper.ffi.*;
/**
 * Transcription context for running inference.
 * Provides high-level methods for file and live transcription.
 */
public class TranscriptionContext implements AutoCloseable {

    private final IContext context;
    private final IMediaFoundation mediaFoundation;
    private final Arena arena;

    // ThreadLocal holders for callbacks (used by static upcall methods)
    private static final ThreadLocal<Consumer<Double>> progressCallbackHolder = new ThreadLocal<>();
    private static final ThreadLocal<Consumer<CaptureStatus>> statusCallbackHolder = new ThreadLocal<>();
    private static final ThreadLocal<Consumer<CaptureDevice>> deviceCallbackHolder = new ThreadLocal<>();
    private static final ThreadLocal<Consumer<Segment>> newSegmentCallbackHolder = new ThreadLocal<>();
    private static final ThreadLocal<IContext> contextHolder = new ThreadLocal<>();

    // MethodHandles for upcall stubs (created once)
    private static final MethodHandle PROGRESS_CALLBACK_HANDLE;
    private static final MethodHandle CANCEL_CALLBACK_HANDLE;
    private static final MethodHandle STATUS_CALLBACK_HANDLE;
    private static final MethodHandle DEVICE_LIST_CALLBACK_HANDLE;
    private static final MethodHandle NEW_SEGMENT_CALLBACK_HANDLE;

    static {
        try {
            MethodHandles.Lookup lookup = MethodHandles.lookup();

            PROGRESS_CALLBACK_HANDLE = lookup.findStatic(
                TranscriptionContext.class,
                "progressCallbackImpl",
                MethodType.methodType(int.class, double.class, MemorySegment.class, MemorySegment.class)
            );

            CANCEL_CALLBACK_HANDLE = lookup.findStatic(
                TranscriptionContext.class,
                "cancelCallbackImpl",
                MethodType.methodType(int.class, MemorySegment.class)
            );

            STATUS_CALLBACK_HANDLE = lookup.findStatic(
                TranscriptionContext.class,
                "statusCallbackImpl",
                MethodType.methodType(int.class, MemorySegment.class, byte.class)
            );

            DEVICE_LIST_CALLBACK_HANDLE = lookup.findStatic(
                TranscriptionContext.class,
                "deviceListCallbackImpl",
                MethodType.methodType(int.class, int.class, MemorySegment.class, MemorySegment.class)
            );

            // pfnNewSegment: HRESULT (__cdecl*)(iContext* ctx, uint32_t n_new, void* user_data)
            NEW_SEGMENT_CALLBACK_HANDLE = lookup.findStatic(
                TranscriptionContext.class,
                "newSegmentCallbackImpl",
                MethodType.methodType(int.class, MemorySegment.class, int.class, MemorySegment.class)
            );
        } catch (NoSuchMethodException | IllegalAccessException e) {
            throw new ExceptionInInitializerError(e);
        }
    }

    public TranscriptionContext(IContext context, IMediaFoundation mediaFoundation) {
        this.context = context;
        this.mediaFoundation = mediaFoundation;
        this.arena = Arena.ofAuto();
    }

    /**
     * Transcribes an audio file completely (no streaming).
     *
     * @param audioPath path to audio file
     * @param params transcription parameters
     * @return list of transcribed segments
     */
    public List<Segment> transcribeFile(String audioPath, FullParams params) {
        // Load entire file into memory
        try (IAudioBuffer buffer = mediaFoundation.loadAudioFile(audioPath, false)) {
            context.runFull(params, buffer);

            // Get results
            int flags = 0x2; // eResultFlags::Timestamps
            try (ITranscribeResult result = context.getResults(flags)) {
                return result.getSegments();
            }
        }
    }

    /**
     * Transcribes an audio file with STREAMING output.
     * Segments are delivered via callback as they become available.
     *
     * @param audioPath path to audio file
     * @param params transcription parameters (will be modified with callback)
     * @param segmentCallback callback invoked for each new segment as it's transcribed
     * @return list of all transcribed segments after completion
     */
    public List<Segment> transcribeFileWithStreaming(String audioPath, FullParams params,
                                                      Consumer<Segment> segmentCallback) {
        try {
            // Create the segment callback upcall stub
            MemorySegment callbackStub = createNewSegmentCallback(segmentCallback);

            // Set the callback in params
            params.withNewSegmentCallback(callbackStub, MemorySegment.NULL);

            // Load entire file into memory and process
            try (IAudioBuffer buffer = mediaFoundation.loadAudioFile(audioPath, false)) {
                context.runFull(params, buffer);

                // Get final results
                int flags = 0x2; // eResultFlags::Timestamps
                try (ITranscribeResult result = context.getResults(flags)) {
                    return result.getSegments();
                }
            }
        } finally {
            newSegmentCallbackHolder.remove();
            contextHolder.remove();
        }
    }

    /**
     * Transcribes an audio file with streaming (better for large files).
     *
     * @param audioPath path to audio file
     * @param params transcription parameters
     * @param progressCallback optional progress callback (0.0 to 1.0)
     * @return list of transcribed segments
     */
    public List<Segment> transcribeFileStreaming(String audioPath, FullParams params,
                                                 Consumer<Double> progressCallback) {
        try (IAudioReader reader = mediaFoundation.openAudioFile(audioPath, false)) {
            MemorySegment progressCb = null;
            if (progressCallback != null) {
                progressCb = createProgressCallback(progressCallback);
            }

            context.runStreamed(params, progressCb, reader);

            int flags = 0x2; // Timestamps
            try (ITranscribeResult result = context.getResults(flags)) {
                return result.getSegments();
            }
        } finally {
            progressCallbackHolder.remove();
        }
    }

    /**
     * Transcribes live audio from a microphone.
     * This is the key feature for live transcription!
     *
     * @param deviceEndpoint microphone endpoint ID (or null for default)
     * @param params transcription parameters
     * @param captureParams capture parameters
     * @param statusCallback callback for capture status updates
     * @param resultCallback callback for each transcribed segment
     */
    public void transcribeLive(String deviceEndpoint, FullParams params,
                              CaptureParams captureParams,
                              Consumer<CaptureStatus> statusCallback,
                              Consumer<List<Segment>> resultCallback) {

        try (Arena captureArena = Arena.ofConfined()) {
            // Open capture device
            MemorySegment captureParamsNative = captureParams.toNative(captureArena);

            String endpoint = deviceEndpoint != null ? deviceEndpoint : "default";

            try (IAudioCapture capture = mediaFoundation.openCaptureDevice(endpoint, captureParamsNative)) {

                // Create callbacks structure
                MemorySegment callbacks = createCaptureCallbacks(captureArena, statusCallback, resultCallback);

                // Run capture (blocks until cancelled or error)
                context.runCapture(params, callbacks, capture);
            }
        } finally {
            statusCallbackHolder.remove();
        }
    }

    /**
     * Lists available microphones.
     *
     * @param callback callback to receive each device
     */
    public void listMicrophones(Consumer<CaptureDevice> callback) {
        try {
            MemorySegment deviceCallback = createDeviceListCallback(callback);
            mediaFoundation.listCaptureDevices(deviceCallback);
        } finally {
            deviceCallbackHolder.remove();
        }
    }

    // ==========================================================================
    // Static callback implementations for upcall stubs
    // ==========================================================================

    /**
     * Progress callback implementation (called from native code).
     * pfnReportProgress: HRESULT (__stdcall*)(double val, iContext* ctx, void* pv)
     */
    private static int progressCallbackImpl(double progress, MemorySegment ctx, MemorySegment pv) {
        Consumer<Double> callback = progressCallbackHolder.get();
        if (callback != null) {
            callback.accept(progress);
        }
        return 0; // S_OK
    }

    /**
     * Cancel callback implementation (called from native code).
     * pfnShouldCancel: HRESULT (__stdcall*)(void* pv)
     */
    private static int cancelCallbackImpl(MemorySegment pv) {
        return 0; // S_OK = continue, S_FALSE = cancel
    }

    /**
     * Status callback implementation (called from native code).
     * pfnCaptureStatus: HRESULT (__stdcall*)(void* pv, eCaptureStatus status)
     */
    private static int statusCallbackImpl(MemorySegment pv, byte status) {
        Consumer<CaptureStatus> callback = statusCallbackHolder.get();
        if (callback != null) {
            callback.accept(CaptureStatus.fromByte(status));
        }
        return 0; // S_OK
    }

    /**
     * Device list callback implementation (called from native code).
     * pfnFoundCaptureDevices: HRESULT (__stdcall*)(int len, const sCaptureDevice* buffer, void* pv)
     */
    private static int deviceListCallbackImpl(int count, MemorySegment buffer, MemorySegment pv) {
        Consumer<CaptureDevice> callback = deviceCallbackHolder.get();
        if (callback != null) {
            for (int i = 0; i < count; i++) {
                long offset = i * 16L; // 2 pointers per device
                MemorySegment displayNamePtr = buffer.get(ValueLayout.ADDRESS, offset);
                MemorySegment endpointPtr = buffer.get(ValueLayout.ADDRESS, offset + 8);

                String displayName = StringUtil.getUtf8String(displayNamePtr);
                String endpoint = StringUtil.getUtf8String(endpointPtr);

                callback.accept(new CaptureDevice(displayName, endpoint));
            }
        }
        return 0; // S_OK
    }

    /**
     * New segment callback implementation (called from native code for streaming output).
     * pfnNewSegment: HRESULT (__cdecl*)(iContext* ctx, uint32_t n_new, void* user_data)
     */
    private static int newSegmentCallbackImpl(MemorySegment ctxPtr, int nNew, MemorySegment userData) {
        Consumer<Segment> callback = newSegmentCallbackHolder.get();
        IContext ctx = contextHolder.get();

        if (callback != null && ctx != null && nNew > 0) {
            try {
                // Get results from context - we need to get the latest segments
                int flags = 0x2; // eResultFlags::Timestamps
                try (ITranscribeResult result = ctx.getResults(flags)) {
                    List<Segment> segments = result.getSegments();
                    // Only report the new segments
                    int totalSegments = segments.size();
                    int startIndex = Math.max(0, totalSegments - nNew);
                    for (int i = startIndex; i < totalSegments; i++) {
                        callback.accept(segments.get(i));
                    }
                }
            } catch (Exception e) {
                // Don't let callback errors crash the native call
                System.err.println("Error in segment callback: " + e.getMessage());
            }
        }
        return 0; // S_OK
    }

    // ==========================================================================
    // Upcall stub creation methods
    // ==========================================================================

    /**
     * Creates a progress callback for streaming transcription.
     */
    private MemorySegment createProgressCallback(Consumer<Double> callback) {
        progressCallbackHolder.set(callback);

        FunctionDescriptor descriptor = FunctionDescriptor.of(
            ValueLayout.JAVA_INT,    // HRESULT
            ValueLayout.JAVA_DOUBLE, // progress value
            ValueLayout.ADDRESS,     // iContext*
            ValueLayout.ADDRESS      // void* pv
        );

        return Linker.nativeLinker().upcallStub(
            PROGRESS_CALLBACK_HANDLE,
            descriptor,
            arena
        );
    }

    /**
     * Creates capture callbacks structure.
     */
    private MemorySegment createCaptureCallbacks(Arena callbackArena,
                                                 Consumer<CaptureStatus> statusCallback,
                                                 Consumer<List<Segment>> resultCallback) {
        statusCallbackHolder.set(statusCallback);

        // sCaptureCallbacks structure: 3 pointers
        MemorySegment callbacks = callbackArena.allocate(24);

        // shouldCancel callback
        FunctionDescriptor cancelDesc = FunctionDescriptor.of(
            ValueLayout.JAVA_INT,  // HRESULT
            ValueLayout.ADDRESS    // void* pv
        );
        MemorySegment cancelStub = Linker.nativeLinker().upcallStub(
            CANCEL_CALLBACK_HANDLE,
            cancelDesc,
            callbackArena
        );

        // captureStatus callback
        FunctionDescriptor statusDesc = FunctionDescriptor.of(
            ValueLayout.JAVA_INT,  // HRESULT
            ValueLayout.ADDRESS,   // void* pv
            ValueLayout.JAVA_BYTE  // eCaptureStatus
        );
        MemorySegment statusStub = Linker.nativeLinker().upcallStub(
            STATUS_CALLBACK_HANDLE,
            statusDesc,
            callbackArena
        );

        callbacks.set(ValueLayout.ADDRESS, 0, cancelStub);
        callbacks.set(ValueLayout.ADDRESS, 8, statusStub);
        callbacks.set(ValueLayout.ADDRESS, 16, MemorySegment.NULL); // pv

        return callbacks;
    }

    /**
     * Creates device list callback.
     */
    private MemorySegment createDeviceListCallback(Consumer<CaptureDevice> callback) {
        deviceCallbackHolder.set(callback);

        FunctionDescriptor descriptor = FunctionDescriptor.of(
            ValueLayout.JAVA_INT,  // HRESULT
            ValueLayout.JAVA_INT,  // int count
            ValueLayout.ADDRESS,   // sCaptureDevice* buffer
            ValueLayout.ADDRESS    // void* pv
        );

        return Linker.nativeLinker().upcallStub(
            DEVICE_LIST_CALLBACK_HANDLE,
            descriptor,
            arena
        );
    }

    /**
     * Creates new segment callback for streaming output.
     * pfnNewSegment: HRESULT (__cdecl*)(iContext* ctx, uint32_t n_new, void* user_data)
     */
    private MemorySegment createNewSegmentCallback(Consumer<Segment> callback) {
        newSegmentCallbackHolder.set(callback);
        contextHolder.set(context);

        FunctionDescriptor descriptor = FunctionDescriptor.of(
            ValueLayout.JAVA_INT,  // HRESULT
            ValueLayout.ADDRESS,   // iContext* ctx
            ValueLayout.JAVA_INT,  // uint32_t n_new
            ValueLayout.ADDRESS    // void* user_data
        );

        return Linker.nativeLinker().upcallStub(
            NEW_SEGMENT_CALLBACK_HANDLE,
            descriptor,
            arena
        );
    }

    /**
     * Gets the underlying IContext interface.
     * Useful for advanced operations not exposed by this wrapper.
     */
    public IContext getContext() {
        return context;
    }

    @Override
    public void close() {
        context.close();
    }

    /**
     * Capture device information.
     */
    public record CaptureDevice(String displayName, String endpoint) {}

    /**
     * Capture status enum.
     */
    public enum CaptureStatus {
        LISTENING(1),
        VOICE(2),
        TRANSCRIBING(4),
        STALLED(0x80);

        private final int value;
        CaptureStatus(int value) { this.value = value; }

        public static CaptureStatus fromByte(byte b) {
            for (CaptureStatus status : values()) {
                if (status.value == (b & 0xFF)) {
                    return status;
                }
            }
            return LISTENING;
        }
    }
}
