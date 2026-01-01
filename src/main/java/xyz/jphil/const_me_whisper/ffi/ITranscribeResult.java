package xyz.jphil.const_me_whisper.ffi;

import xyz.jphil.const_me_whisper.WhisperException;
import xyz.jphil.const_me_whisper.struct.Segment;
import xyz.jphil.const_me_whisper.struct.Token;

import java.lang.foreign.*;
import java.lang.invoke.MethodHandle;
import java.util.ArrayList;
import java.util.List;

/**
 * Transcription results containing segments and tokens.
 * Maps to Whisper::iTranscribeResult COM interface.
 *
 * UUID: (from iTranscribeResult.h)
 */
public class ITranscribeResult extends IUnknown {

    private static final int VTABLE_GET_SIZE = 3;
    private static final int VTABLE_GET_SEGMENTS = 4;
    private static final int VTABLE_GET_TOKENS = 5;

    private final MethodHandle getSize;
    private final MethodHandle getSegments;
    private final MethodHandle getTokens;

    public ITranscribeResult(MemorySegment pointer) {
        super(pointer);

        // HRESULT __stdcall getSize( sTranscribeLength& rdi ) const;
        this.getSize = loadVTableMethod(VTABLE_GET_SIZE,
            FunctionDescriptor.of(
                ValueLayout.JAVA_INT,   // HRESULT return
                ValueLayout.ADDRESS,    // this
                ValueLayout.ADDRESS     // sTranscribeLength* out
            ));

        // const sSegment* __stdcall getSegments() const; - returns pointer directly!
        this.getSegments = loadVTableMethod(VTABLE_GET_SEGMENTS,
            FunctionDescriptor.of(
                ValueLayout.ADDRESS,    // const sSegment* return
                ValueLayout.ADDRESS     // this
            ));

        // const sToken* __stdcall getTokens() const; - returns pointer directly!
        this.getTokens = loadVTableMethod(VTABLE_GET_TOKENS,
            FunctionDescriptor.of(
                ValueLayout.ADDRESS,    // const sToken* return
                ValueLayout.ADDRESS     // this
            ));
    }

    /**
     * Gets counts of segments and tokens.
     */
    public TranscribeLength getSize() {
        try (Arena arena = Arena.ofConfined()) {
            // sTranscribeLength: 2 uint32_t
            MemorySegment lengthStruct = arena.allocate(8);

            int hr = (int) getSize.invoke(pointer, lengthStruct);
            checkHResult(hr, "ITranscribeResult::getSize");

            int countSegments = lengthStruct.get(ValueLayout.JAVA_INT, 0);
            int countTokens = lengthStruct.get(ValueLayout.JAVA_INT, 4);

            return new TranscribeLength(countSegments, countTokens);

        } catch (Throwable e) {
            throw new WhisperException("Failed to get result size", e);
        }
    }

    /**
     * Gets all transcribed segments.
     * sSegment layout (32 bytes):
     * - const char* text (8 bytes) - offset 0
     * - sTimeInterval time (16 bytes: begin uint64 + end uint64) - offset 8
     * - uint32_t firstToken (4 bytes) - offset 24
     * - uint32_t countTokens (4 bytes) - offset 28
     */
    public List<Segment> getSegments() {
        try {
            TranscribeLength length = getSize();
            if (length.countSegments == 0) {
                return List.of();
            }

            // getSegments() returns const sSegment* directly (not via output parameter)
            MemorySegment segmentsPtr = (MemorySegment) getSegments.invoke(pointer);

            if (segmentsPtr.equals(MemorySegment.NULL)) {
                return List.of();
            }

            // Reinterpret to access the array
            long structSize = 32;  // sSegment is exactly 32 bytes
            segmentsPtr = segmentsPtr.reinterpret(structSize * length.countSegments);

            // Parse segments
            List<Segment> segments = new ArrayList<>(length.countSegments);
            for (int i = 0; i < length.countSegments; i++) {
                long offset = i * structSize;

                // Read text pointer and reinterpret it
                MemorySegment textPtr = segmentsPtr.get(ValueLayout.ADDRESS, offset);
                String text = "";
                if (!textPtr.equals(MemorySegment.NULL)) {
                    text = StringUtil.getUtf8String(textPtr);
                }

                // Read time interval (2x uint64)
                long beginTicks = segmentsPtr.get(ValueLayout.JAVA_LONG, offset + 8);
                long endTicks = segmentsPtr.get(ValueLayout.JAVA_LONG, offset + 16);

                // Read token indices
                int firstToken = segmentsPtr.get(ValueLayout.JAVA_INT, offset + 24);
                int countTokens = segmentsPtr.get(ValueLayout.JAVA_INT, offset + 28);

                segments.add(Segment.fromNative(text, beginTicks, endTicks, firstToken, countTokens));
            }

            return segments;

        } catch (Throwable e) {
            throw new WhisperException("Failed to get segments", e);
        }
    }

    /**
     * Gets all tokens (if requested in result flags).
     * sToken layout (48 bytes):
     * - const char* text (8 bytes) - offset 0
     * - sTimeInterval time (16 bytes) - offset 8
     * - float probability (4 bytes) - offset 24
     * - float probabilityTimestamp (4 bytes) - offset 28
     * - float ptsum (4 bytes) - offset 32
     * - float vlen (4 bytes) - offset 36
     * - int id (4 bytes) - offset 40
     * - eTokenFlags flags (4 bytes) - offset 44
     */
    public List<Token> getTokens() {
        try {
            TranscribeLength length = getSize();
            if (length.countTokens == 0) {
                return List.of();
            }

            // getTokens() returns const sToken* directly (not via output parameter)
            MemorySegment tokensPtr = (MemorySegment) getTokens.invoke(pointer);

            if (tokensPtr.equals(MemorySegment.NULL)) {
                return List.of();
            }

            // Reinterpret to access the array
            long structSize = 48;  // sToken is exactly 48 bytes
            tokensPtr = tokensPtr.reinterpret(structSize * length.countTokens);

            // Parse tokens
            List<Token> tokens = new ArrayList<>(length.countTokens);
            for (int i = 0; i < length.countTokens; i++) {
                long offset = i * structSize;

                MemorySegment textPtr = tokensPtr.get(ValueLayout.ADDRESS, offset);
                String text = "";
                if (!textPtr.equals(MemorySegment.NULL)) {
                    text = StringUtil.getUtf8String(textPtr);
                }

                long beginTicks = tokensPtr.get(ValueLayout.JAVA_LONG, offset + 8);
                long endTicks = tokensPtr.get(ValueLayout.JAVA_LONG, offset + 16);

                float probability = tokensPtr.get(ValueLayout.JAVA_FLOAT, offset + 24);
                float probabilityTimestamp = tokensPtr.get(ValueLayout.JAVA_FLOAT, offset + 28);
                float ptsum = tokensPtr.get(ValueLayout.JAVA_FLOAT, offset + 32);
                float vlen = tokensPtr.get(ValueLayout.JAVA_FLOAT, offset + 36);

                int id = tokensPtr.get(ValueLayout.JAVA_INT, offset + 40);
                int flags = tokensPtr.get(ValueLayout.JAVA_INT, offset + 44);

                tokens.add(Token.fromNative(text, beginTicks, endTicks,
                    probability, probabilityTimestamp, ptsum, vlen, id, flags));
            }

            return tokens;

        } catch (Throwable e) {
            throw new WhisperException("Failed to get tokens", e);
        }
    }

    /**
     * Result size information.
     */
    public record TranscribeLength(int countSegments, int countTokens) {}
}
