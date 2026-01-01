package xyz.jphil.const_me_whisper.ffi;

import java.lang.foreign.Arena;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.ValueLayout;
import java.nio.charset.StandardCharsets;

/**
 * Utility class for string marshalling between Java and native code.
 * Handles UTF-8 and UTF-16 string conversions.
 */
public class StringUtil {

    /**
     * Reads a null-terminated UTF-8 string from native memory.
     * The segment may have byteSize 0 (just an address), so we need to reinterpret it.
     */
    public static String getUtf8String(MemorySegment segment) {
        if (segment.equals(MemorySegment.NULL) || segment.address() == 0) {
            return "";
        }
        // Reinterpret with a large size so we can find the null terminator
        MemorySegment reinterpreted = segment.reinterpret(Long.MAX_VALUE);
        return reinterpreted.getString(0, StandardCharsets.UTF_8);
    }

    /**
     * Allocates and writes a UTF-16 (wide char) string for Windows APIs.
     */
    public static MemorySegment allocateUtf16String(Arena arena, String str) {
        return arena.allocateFrom(str, StandardCharsets.UTF_16LE);
    }

    /**
     * Allocates and writes a UTF-8 string.
     */
    public static MemorySegment allocateUtf8String(Arena arena, String str) {
        return arena.allocateFrom(str, StandardCharsets.UTF_8);
    }
}
