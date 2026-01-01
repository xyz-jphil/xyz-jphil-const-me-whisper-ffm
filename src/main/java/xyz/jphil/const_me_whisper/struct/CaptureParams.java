package xyz.jphil.const_me_whisper.struct;

import java.lang.foreign.Arena;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.ValueLayout;

/**
 * Parameters for live audio capture.
 * Maps to Whisper::sCaptureParams C++ structure.
 */
public class CaptureParams {

    public enum Flags {
        STEREO(0x1);  // Keep stereo PCM samples in addition to mono

        private final int bit;
        Flags(int bit) { this.bit = bit; }
        public int getBit() { return bit; }
    }

    private float minDuration = 2.0f;      // Minimum capture duration in seconds
    private float maxDuration = 3.0f;      // Maximum capture duration in seconds
    private float dropStartSilence = 0.25f; // Drop this much silence at start
    private float pauseDuration = 0.333f;   // Pause detection threshold
    private int flags = 0;

    public CaptureParams() {}

    public static CaptureParams createDefault() {
        return new CaptureParams();
    }

    public CaptureParams withMinDuration(float seconds) {
        this.minDuration = seconds;
        return this;
    }

    public CaptureParams withMaxDuration(float seconds) {
        this.maxDuration = seconds;
        return this;
    }

    public CaptureParams withDropStartSilence(float seconds) {
        this.dropStartSilence = seconds;
        return this;
    }

    public CaptureParams withPauseDuration(float seconds) {
        this.pauseDuration = seconds;
        return this;
    }

    public CaptureParams withStereo(boolean stereo) {
        if (stereo) {
            this.flags |= Flags.STEREO.getBit();
        } else {
            this.flags &= ~Flags.STEREO.getBit();
        }
        return this;
    }

    public float getMinDuration() { return minDuration; }
    public float getMaxDuration() { return maxDuration; }
    public float getDropStartSilence() { return dropStartSilence; }
    public float getPauseDuration() { return pauseDuration; }
    public int getFlags() { return flags; }
    public boolean isStereo() { return (flags & Flags.STEREO.getBit()) != 0; }

    /**
     * Allocates native memory for this structure.
     *
     * @param arena memory arena for allocation
     * @return MemorySegment containing the native structure
     */
    public MemorySegment toNative(Arena arena) {
        // struct sCaptureParams: 4 floats + 1 uint32 = 20 bytes
        MemorySegment segment = arena.allocate(24); // with padding

        long offset = 0;

        segment.set(ValueLayout.JAVA_FLOAT, offset, minDuration);
        offset += 4;

        segment.set(ValueLayout.JAVA_FLOAT, offset, maxDuration);
        offset += 4;

        segment.set(ValueLayout.JAVA_FLOAT, offset, dropStartSilence);
        offset += 4;

        segment.set(ValueLayout.JAVA_FLOAT, offset, pauseDuration);
        offset += 4;

        segment.set(ValueLayout.JAVA_INT, offset, flags);

        return segment;
    }

    @Override
    public String toString() {
        return String.format("CaptureParams{min=%.1fs, max=%.1fs, stereo=%s}",
            minDuration, maxDuration, isStereo());
    }
}
