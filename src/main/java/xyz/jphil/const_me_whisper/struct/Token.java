package xyz.jphil.const_me_whisper.struct;

import java.time.Duration;

/**
 * Represents a single token in the transcription with detailed timing and probability information.
 * Maps to Whisper::sToken C++ structure.
 */
public record Token(
    String text,
    Duration beginTime,
    Duration endTime,
    float probability,
    float probabilityTimestamp,
    float ptsum,
    float vlen,
    int id,
    boolean isSpecial
) {
    /**
     * Creates a Token from native memory values.
     */
    public static Token fromNative(
        String text,
        long beginTicks,
        long endTicks,
        float probability,
        float probabilityTimestamp,
        float ptsum,
        float vlen,
        int id,
        int flags
    ) {
        Duration begin = ticksToDuration(beginTicks);
        Duration end = ticksToDuration(endTicks);
        boolean isSpecial = (flags & 1) != 0; // eTokenFlags::Special = 1

        return new Token(text, begin, end, probability, probabilityTimestamp,
                        ptsum, vlen, id, isSpecial);
    }

    private static Duration ticksToDuration(long ticks) {
        return Duration.ofNanos(ticks * 100L);
    }

    @Override
    public String toString() {
        return String.format("[%d] %s (p=%.3f)%s",
            id, text, probability, isSpecial ? " [SPECIAL]" : "");
    }
}
