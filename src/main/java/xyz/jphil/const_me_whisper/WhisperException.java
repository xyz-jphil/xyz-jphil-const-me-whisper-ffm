package xyz.jphil.const_me_whisper;

/**
 * Exception thrown when Whisper library operations fail.
 * Wraps COM HRESULT error codes from the native library.
 */
public class WhisperException extends RuntimeException {

    private final int hresult;

    public WhisperException(String message, int hresult) {
        super(formatMessage(message, hresult));
        this.hresult = hresult;
    }

    public WhisperException(String message, Throwable cause) {
        super(message, cause);
        this.hresult = 0;
    }

    public int getHResult() {
        return hresult;
    }

    public boolean isFailure() {
        return hresult < 0;
    }

    private static String formatMessage(String message, int hresult) {
        return String.format("%s (HRESULT: 0x%08X)", message, hresult);
    }

    /**
     * Checks an HRESULT and throws WhisperException if it indicates failure.
     *
     * @param hresult the HRESULT value from a COM method call
     * @param operation description of the operation that was attempted
     * @throws WhisperException if hresult indicates failure (negative value)
     */
    public static void checkHResult(int hresult, String operation) {
        if (hresult < 0) {
            throw new WhisperException(operation + " failed", hresult);
        }
    }

    /**
     * Common HRESULT values for reference.
     */
    public static final class HResult {
        public static final int S_OK = 0x00000000;
        public static final int S_FALSE = 0x00000001;
        public static final int E_FAIL = 0x80004005;
        public static final int E_INVALIDARG = 0x80070057;
        public static final int E_OUTOFMEMORY = 0x8007000E;
        public static final int E_NOTIMPL = 0x80004001;
        public static final int E_POINTER = 0x80004003;

        private HResult() {}
    }
}
