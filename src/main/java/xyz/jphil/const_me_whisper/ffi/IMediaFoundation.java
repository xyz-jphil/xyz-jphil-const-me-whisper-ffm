package xyz.jphil.const_me_whisper.ffi;

import xyz.jphil.const_me_whisper.WhisperException;

import java.lang.foreign.*;
import java.lang.invoke.MethodHandle;

/**
 * Media Foundation interface for audio I/O.
 * Maps to Whisper::iMediaFoundation COM interface.
 *
 * UUID: fb9763a5-d77d-4b6e-aff8-f494813cebd8
 */
public class IMediaFoundation extends IUnknown {

    private static final int VTABLE_LOAD_AUDIO_FILE = 3;
    private static final int VTABLE_OPEN_AUDIO_FILE = 4;
    private static final int VTABLE_LOAD_AUDIO_FILE_DATA = 5;
    private static final int VTABLE_LIST_CAPTURE_DEVICES = 6;
    private static final int VTABLE_OPEN_CAPTURE_DEVICE = 7;

    private final MethodHandle loadAudioFile;
    private final MethodHandle openAudioFile;
    private final MethodHandle listCaptureDevices;
    private final MethodHandle openCaptureDevice;

    public IMediaFoundation(MemorySegment pointer) {
        super(pointer);

        this.loadAudioFile = loadVTableMethod(VTABLE_LOAD_AUDIO_FILE,
            FunctionDescriptor.of(
                ValueLayout.JAVA_INT,       // HRESULT
                ValueLayout.ADDRESS,        // this
                ValueLayout.ADDRESS,        // LPCTSTR path (wchar_t*)
                ValueLayout.JAVA_BOOLEAN,   // bool stereo
                ValueLayout.ADDRESS         // iAudioBuffer** pp
            ));

        this.openAudioFile = loadVTableMethod(VTABLE_OPEN_AUDIO_FILE,
            FunctionDescriptor.of(
                ValueLayout.JAVA_INT,       // HRESULT
                ValueLayout.ADDRESS,        // this
                ValueLayout.ADDRESS,        // LPCTSTR path
                ValueLayout.JAVA_BOOLEAN,   // bool stereo
                ValueLayout.ADDRESS         // iAudioReader** pp
            ));

        this.listCaptureDevices = loadVTableMethod(VTABLE_LIST_CAPTURE_DEVICES,
            FunctionDescriptor.of(
                ValueLayout.JAVA_INT,   // HRESULT
                ValueLayout.ADDRESS,    // this
                ValueLayout.ADDRESS,    // pfnFoundCaptureDevices callback
                ValueLayout.ADDRESS     // void* pv
            ));

        this.openCaptureDevice = loadVTableMethod(VTABLE_OPEN_CAPTURE_DEVICE,
            FunctionDescriptor.of(
                ValueLayout.JAVA_INT,   // HRESULT
                ValueLayout.ADDRESS,    // this
                ValueLayout.ADDRESS,    // LPCTSTR endpoint
                ValueLayout.ADDRESS,    // const sCaptureParams&
                ValueLayout.ADDRESS     // iAudioCapture** pp
            ));
    }

    /**
     * Loads an entire audio file into memory.
     * Best for small files or when you need all audio at once.
     *
     * @param path path to audio file
     * @param stereo true to keep stereo channels, false for mono only
     * @return audio buffer
     */
    public IAudioBuffer loadAudioFile(String path, boolean stereo) {
        try (Arena arena = Arena.ofConfined()) {
            MemorySegment pathSegment = StringUtil.allocateUtf16String(arena, path);
            MemorySegment ppBuffer = arena.allocate(ValueLayout.ADDRESS);

            int hr = (int) loadAudioFile.invoke(pointer, pathSegment, stereo, ppBuffer);
            checkHResult(hr, "IMediaFoundation::loadAudioFile");

            MemorySegment bufferPtr = ppBuffer.get(ValueLayout.ADDRESS, 0);
            return new IAudioBuffer(bufferPtr);

        } catch (Throwable e) {
            throw new WhisperException("Failed to load audio file: " + path, e);
        }
    }

    /**
     * Opens an audio file for streaming.
     * Better for large files - reads audio incrementally.
     *
     * @param path path to audio file
     * @param stereo true to keep stereo channels
     * @return audio reader
     */
    public IAudioReader openAudioFile(String path, boolean stereo) {
        try (Arena arena = Arena.ofConfined()) {
            MemorySegment pathSegment = StringUtil.allocateUtf16String(arena, path);
            MemorySegment ppReader = arena.allocate(ValueLayout.ADDRESS);

            int hr = (int) openAudioFile.invoke(pointer, pathSegment, stereo, ppReader);
            checkHResult(hr, "IMediaFoundation::openAudioFile");

            MemorySegment readerPtr = ppReader.get(ValueLayout.ADDRESS, 0);
            return new IAudioReader(readerPtr);

        } catch (Throwable e) {
            throw new WhisperException("Failed to open audio file: " + path, e);
        }
    }

    /**
     * Lists available audio capture devices (microphones).
     *
     * @param callback callback to receive device list
     */
    public void listCaptureDevices(MemorySegment callback) {
        try {
            int hr = (int) listCaptureDevices.invoke(pointer, callback, MemorySegment.NULL);
            checkHResult(hr, "IMediaFoundation::listCaptureDevices");
        } catch (Throwable e) {
            throw new WhisperException("Failed to list capture devices", e);
        }
    }

    /**
     * Opens an audio capture device for live recording.
     * This is used for live transcription!
     *
     * @param endpoint device endpoint ID (from listCaptureDevices)
     * @param captureParams capture parameters
     * @return audio capture interface
     */
    public IAudioCapture openCaptureDevice(String endpoint, MemorySegment captureParams) {
        try (Arena arena = Arena.ofConfined()) {
            MemorySegment endpointSegment = StringUtil.allocateUtf16String(arena, endpoint);
            MemorySegment ppCapture = arena.allocate(ValueLayout.ADDRESS);

            int hr = (int) openCaptureDevice.invoke(pointer, endpointSegment, captureParams, ppCapture);
            checkHResult(hr, "IMediaFoundation::openCaptureDevice");

            MemorySegment capturePtr = ppCapture.get(ValueLayout.ADDRESS, 0);
            return new IAudioCapture(capturePtr);

        } catch (Throwable e) {
            throw new WhisperException("Failed to open capture device: " + endpoint, e);
        }
    }
}
