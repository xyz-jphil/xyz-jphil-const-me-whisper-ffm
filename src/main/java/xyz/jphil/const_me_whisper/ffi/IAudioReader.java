package xyz.jphil.const_me_whisper.ffi;

import java.lang.foreign.MemorySegment;

/**
 * Streaming audio file reader.
 * Maps to Whisper::iAudioReader COM interface.
 *
 * UUID: 35b988da-04a6-476a-a193-d8891d5dc390
 */
public class IAudioReader extends IUnknown {

    public IAudioReader(MemorySegment pointer) {
        super(pointer);
    }

    // Audio streaming is handled internally by Media Foundation
    // This is mainly used as an opaque handle passed to runStreamed
}
