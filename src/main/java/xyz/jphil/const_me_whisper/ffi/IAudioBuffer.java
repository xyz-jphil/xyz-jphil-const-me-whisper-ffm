package xyz.jphil.const_me_whisper.ffi;

import java.lang.foreign.MemorySegment;

/**
 * In-memory audio buffer.
 * Maps to Whisper::iAudioBuffer COM interface.
 *
 * UUID: 013583aa-c9eb-42bc-83db-633c2c317051
 */
public class IAudioBuffer extends IUnknown {

    public IAudioBuffer(MemorySegment pointer) {
        super(pointer);
    }

    // Methods could be added here to access PCM data if needed
    // For now, the buffer is mainly used as an opaque handle
}
