package xyz.jphil.const_me_whisper.struct;

import java.time.Duration;

/**
 * Represents a transcribed segment with text and timing information.
 * Maps to Whisper::sSegment C++ structure.
 */
public record Segment(
    String text,
    Duration beginTime,
    Duration endTime,
    int firstToken,
    int tokenCount
) {
    /**
     * Gets the duration of this segment.
     */
    public Duration duration() {
        return endTime.minus(beginTime);
    }

    @Override
    public String toString() {
        return String.format("[%s - %s] %s",
            formatDuration(beginTime),
            formatDuration(endTime),
            text);
    }

    private static String formatDuration(Duration d) {
        long seconds = d.getSeconds();
        long millis = d.toMillisPart();
        long mins = seconds / 60;
        long secs = seconds % 60;
        return String.format("%02d:%02d.%03d", mins, secs, millis);
    }

    /**
     * Creates a Segment from native memory containing sSegment structure.
     * Time values are in 100-nanosecond ticks (Windows FILETIME format).
     */
    public static Segment fromNative(String text, long beginTicks, long endTicks, int firstToken, int tokenCount) {
        Duration begin = ticksToDuration(beginTicks);
        Duration end = ticksToDuration(endTicks);
        return new Segment(text, begin, end, firstToken, tokenCount);
    }

    /**
     * Converts 100-nanosecond ticks to Duration.
     * Compatible with System.TimeSpan (.NET) and FILETIME (Windows).
     */
    private static Duration ticksToDuration(long ticks) {
        // 1 tick = 100 nanoseconds
        // 1 microsecond = 1000 nanoseconds = 10 ticks
        // 1 millisecond = 10,000 ticks
        // 1 second = 10,000,000 ticks
        long nanos = ticks * 100L;
        return Duration.ofNanos(nanos);
    }
}
