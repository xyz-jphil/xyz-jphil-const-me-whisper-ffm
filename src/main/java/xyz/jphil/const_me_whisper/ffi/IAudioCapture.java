package xyz.jphil.const_me_whisper.ffi;

import java.lang.foreign.MemorySegment;

/**
 * Live audio capture device (microphone).
 * Maps to Whisper::iAudioCapture COM interface.
 *
 * UUID: 747752c2-d9fd-40df-8847-583c781bf013
 */
public class IAudioCapture extends IUnknown {

    public IAudioCapture(MemorySegment pointer) {
        super(pointer);
    }

    // Capture is handled internally by Media Foundation
    // This is used as an opaque handle passed to runCapture for live transcription
}
