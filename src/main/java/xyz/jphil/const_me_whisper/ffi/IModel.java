package xyz.jphil.const_me_whisper.ffi;

import xyz.jphil.const_me_whisper.WhisperException;

import java.lang.foreign.*;
import java.lang.invoke.MethodHandle;

/**
 * Represents a loaded Whisper model.
 * Maps to Whisper::iModel COM interface.
 *
 * UUID: abefb4c9-e8d8-46a3-8747-5afbadef1adb
 */
public class IModel extends IUnknown {

    // VTable indices (after IUnknown's 3 methods)
    private static final int VTABLE_CREATE_CONTEXT = 3;
    private static final int VTABLE_TOKENIZE = 4;
    private static final int VTABLE_IS_MULTILINGUAL = 5;
    private static final int VTABLE_GET_SPECIAL_TOKENS = 6;
    private static final int VTABLE_STRING_FROM_TOKEN = 7;
    private static final int VTABLE_CLONE = 8;

    private final MethodHandle createContext;
    private final MethodHandle isMultilingual;
    private final MethodHandle stringFromToken;

    public IModel(MemorySegment pointer) {
        super(pointer);

        // Load method handles
        this.createContext = loadVTableMethod(VTABLE_CREATE_CONTEXT,
            FunctionDescriptor.of(
                ValueLayout.JAVA_INT,   // HRESULT
                ValueLayout.ADDRESS,    // this
                ValueLayout.ADDRESS     // iContext** pp
            ));

        this.isMultilingual = loadVTableMethod(VTABLE_IS_MULTILINGUAL,
            FunctionDescriptor.of(
                ValueLayout.JAVA_INT,   // HRESULT (S_OK = true, S_FALSE = false)
                ValueLayout.ADDRESS     // this
            ));

        this.stringFromToken = loadVTableMethod(VTABLE_STRING_FROM_TOKEN,
            FunctionDescriptor.of(
                ValueLayout.ADDRESS,    // const char* return
                ValueLayout.ADDRESS,    // this
                ValueLayout.JAVA_INT    // whisper_token token
            ));
    }

    /**
     * Creates a transcription context from this model.
     * Each context maintains its own state and can be used for one transcription at a time.
     *
     * @return new IContext instance
     */
    public IContext createContext() {
        try (Arena arena = Arena.ofConfined()) {
            MemorySegment ppContext = arena.allocate(ValueLayout.ADDRESS);

            int hr = (int) createContext.invoke(pointer, ppContext);
            checkHResult(hr, "IModel::createContext");

            MemorySegment contextPtr = ppContext.get(ValueLayout.ADDRESS, 0);
            return new IContext(contextPtr);

        } catch (Throwable e) {
            throw new WhisperException("Failed to create context", e);
        }
    }

    /**
     * Checks if this is a multilingual model.
     * Multilingual models support multiple languages, others are English-only.
     *
     * @return true if multilingual
     */
    public boolean isMultilingual() {
        try {
            int hr = (int) isMultilingual.invoke(pointer);
            return hr == WhisperException.HResult.S_OK; // S_OK = multilingual, S_FALSE = English-only
        } catch (Throwable e) {
            throw new WhisperException("Failed to check multilingual", e);
        }
    }

    /**
     * Converts a token ID to its string representation.
     *
     * @param token token ID
     * @return token string (may be empty for special tokens)
     */
    public String stringFromToken(int token) {
        try {
            MemorySegment strPtr = (MemorySegment) stringFromToken.invoke(pointer, token);
            if (strPtr.equals(MemorySegment.NULL)) {
                return "";
            }
            return StringUtil.getUtf8String(strPtr);
        } catch (Throwable e) {
            throw new WhisperException("Failed to get string from token", e);
        }
    }

    @Override
    public String toString() {
        return String.format("IModel[multilingual=%s]@%s",
            isMultilingual(), pointer);
    }
}
