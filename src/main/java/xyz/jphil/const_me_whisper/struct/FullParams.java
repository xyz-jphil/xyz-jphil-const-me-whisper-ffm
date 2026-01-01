package xyz.jphil.const_me_whisper.struct;

import java.lang.foreign.Arena;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.ValueLayout;

/**
 * Parameters for full transcription.
 * Maps to Whisper::sFullParams C++ structure.
 */
public class FullParams {

    public enum SamplingStrategy {
        GREEDY(0),
        BEAM_SEARCH(1); // Not yet implemented in Const-me Whisper

        private final int value;
        SamplingStrategy(int value) { this.value = value; }
        public int getValue() { return value; }
    }

    public enum Flags {
        TRANSLATE(0x1),
        NO_CONTEXT(0x2),
        SINGLE_SEGMENT(0x4),
        PRINT_SPECIAL(0x8),
        PRINT_PROGRESS(0x10),
        PRINT_REALTIME(0x20),
        PRINT_TIMESTAMPS(0x40),
        TOKEN_TIMESTAMPS(0x100),   // Experimental
        SPEEDUP_AUDIO(0x200);      // Experimental

        private final int bit;
        Flags(int bit) { this.bit = bit; }
        public int getBit() { return bit; }
    }

    private SamplingStrategy strategy = SamplingStrategy.GREEDY;
    private int cpuThreads = 4;
    private int maxTextContext = 16384;
    private int offsetMs = 0;
    private int durationMs = 0;  // 0 = process entire audio
    private int flags = 0;
    private String language = "en";

    // Experimental token-level timestamps
    private float tholdPt = 0.01f;
    private float tholdPtsum = 0.01f;
    private int maxLen = 0;
    private int maxTokens = 0;

    // Speed-up techniques
    private int audioCtx = 0;  // 0 = use default

    // Callbacks (set via withNewSegmentCallback)
    private MemorySegment newSegmentCallback = MemorySegment.NULL;
    private MemorySegment newSegmentCallbackUserData = MemorySegment.NULL;
    private MemorySegment encoderBeginCallback = MemorySegment.NULL;
    private MemorySegment encoderBeginCallbackUserData = MemorySegment.NULL;

    public FullParams() {}

    /**
     * Sets the new segment callback for streaming output.
     * The callback is invoked each time new segments are available.
     *
     * @param callback upcall stub for pfnNewSegment
     * @param userData user data pointer (can be NULL)
     */
    public FullParams withNewSegmentCallback(MemorySegment callback, MemorySegment userData) {
        this.newSegmentCallback = callback != null ? callback : MemorySegment.NULL;
        this.newSegmentCallbackUserData = userData != null ? userData : MemorySegment.NULL;
        return this;
    }

    public MemorySegment getNewSegmentCallback() { return newSegmentCallback; }
    public MemorySegment getNewSegmentCallbackUserData() { return newSegmentCallbackUserData; }

    public static FullParams createDefault() {
        return new FullParams();
    }

    // Fluent builder methods
    public FullParams withStrategy(SamplingStrategy strategy) {
        this.strategy = strategy;
        return this;
    }

    public FullParams withCpuThreads(int threads) {
        this.cpuThreads = threads;
        return this;
    }

    public FullParams withLanguage(String lang) {
        this.language = lang;
        return this;
    }

    public FullParams withTranslate(boolean translate) {
        return setFlag(Flags.TRANSLATE, translate);
    }

    public FullParams withSingleSegment(boolean singleSegment) {
        return setFlag(Flags.SINGLE_SEGMENT, singleSegment);
    }

    public FullParams withPrintProgress(boolean print) {
        return setFlag(Flags.PRINT_PROGRESS, print);
    }

    public FullParams withPrintTimestamps(boolean print) {
        return setFlag(Flags.PRINT_TIMESTAMPS, print);
    }

    public FullParams withTokenTimestamps(boolean enable) {
        return setFlag(Flags.TOKEN_TIMESTAMPS, enable);
    }

    public FullParams withOffsetMs(int offsetMs) {
        this.offsetMs = offsetMs;
        return this;
    }

    public FullParams withDurationMs(int durationMs) {
        this.durationMs = durationMs;
        return this;
    }

    private FullParams setFlag(Flags flag, boolean set) {
        if (set) {
            this.flags |= flag.getBit();
        } else {
            this.flags &= ~flag.getBit();
        }
        return this;
    }

    public boolean hasFlag(Flags flag) {
        return (flags & flag.getBit()) != 0;
    }

    // Getters
    public SamplingStrategy getStrategy() { return strategy; }
    public int getCpuThreads() { return cpuThreads; }
    public int getMaxTextContext() { return maxTextContext; }
    public int getOffsetMs() { return offsetMs; }
    public int getDurationMs() { return durationMs; }
    public int getFlags() { return flags; }
    public String getLanguage() { return language; }
    public float getTholdPt() { return tholdPt; }
    public float getTholdPtsum() { return tholdPtsum; }
    public int getMaxLen() { return maxLen; }
    public int getMaxTokens() { return maxTokens; }
    public int getAudioCtx() { return audioCtx; }

    /**
     * Converts language string to 32-bit language key.
     * Language code is packed into 4 bytes (e.g., "en" -> 0x00006E65)
     */
    public int getLanguageKey() {
        byte[] bytes = language.getBytes();
        int key = 0;
        for (int i = 0; i < Math.min(4, bytes.length); i++) {
            key |= (bytes[i] & 0xFF) << (i * 8);
        }
        return key;
    }

    /**
     * Allocates native memory for this structure.
     * Structure layout matches sFullParams in C++.
     *
     * Layout (112 bytes total):
     *   0: strategy (int, 4)
     *   4: cpuThreads (int, 4)
     *   8: n_max_text_ctx (int, 4)
     *  12: offset_ms (int, 4)
     *  16: duration_ms (int, 4)
     *  20: flags (uint32, 4)
     *  24: language (uint32, 4)
     *  28: thold_pt (float, 4)
     *  32: thold_ptsum (float, 4)
     *  36: max_len (int, 4)
     *  40: max_tokens (int, 4)
     *  44: greedy.n_past (int, 4)
     *  48: beam_search (3 ints, 12)
     *  60: audio_ctx (int, 4)
     *  64: prompt_tokens (ptr, 8)
     *  72: prompt_n_tokens (int, 4)
     *  76: padding (4)
     *  80: new_segment_callback (ptr, 8)
     *  88: new_segment_callback_user_data (ptr, 8)
     *  96: encoder_begin_callback (ptr, 8)
     * 104: encoder_begin_callback_user_data (ptr, 8)
     *
     * @param arena memory arena for allocation
     * @return MemorySegment containing the native structure
     */
    public MemorySegment toNative(Arena arena) {
        MemorySegment segment = arena.allocate(112);

        // strategy (int) - offset 0
        segment.set(ValueLayout.JAVA_INT, 0, strategy.getValue());

        // cpuThreads (int) - offset 4
        segment.set(ValueLayout.JAVA_INT, 4, cpuThreads);

        // n_max_text_ctx (int) - offset 8
        segment.set(ValueLayout.JAVA_INT, 8, maxTextContext);

        // offset_ms (int) - offset 12
        segment.set(ValueLayout.JAVA_INT, 12, offsetMs);

        // duration_ms (int) - offset 16
        segment.set(ValueLayout.JAVA_INT, 16, durationMs);

        // flags (uint32_t) - offset 20
        segment.set(ValueLayout.JAVA_INT, 20, flags);

        // language (uint32_t) - offset 24
        segment.set(ValueLayout.JAVA_INT, 24, getLanguageKey());

        // thold_pt (float) - offset 28
        segment.set(ValueLayout.JAVA_FLOAT, 28, tholdPt);

        // thold_ptsum (float) - offset 32
        segment.set(ValueLayout.JAVA_FLOAT, 32, tholdPtsum);

        // max_len (int) - offset 36
        segment.set(ValueLayout.JAVA_INT, 36, maxLen);

        // max_tokens (int) - offset 40
        segment.set(ValueLayout.JAVA_INT, 40, maxTokens);

        // greedy.n_past (int) - offset 44
        segment.set(ValueLayout.JAVA_INT, 44, 0);

        // beam_search (3 ints) - offset 48
        segment.set(ValueLayout.JAVA_INT, 48, 0);  // n_past
        segment.set(ValueLayout.JAVA_INT, 52, 5);  // beam_width (default 5)
        segment.set(ValueLayout.JAVA_INT, 56, 5);  // n_best (default 5)

        // audio_ctx (int) - offset 60
        segment.set(ValueLayout.JAVA_INT, 60, audioCtx);

        // prompt_tokens (ptr) - offset 64
        segment.set(ValueLayout.ADDRESS, 64, MemorySegment.NULL);

        // prompt_n_tokens (int) - offset 72
        segment.set(ValueLayout.JAVA_INT, 72, 0);

        // padding at 76-79 (implicit)

        // new_segment_callback (ptr) - offset 80
        segment.set(ValueLayout.ADDRESS, 80, newSegmentCallback);

        // new_segment_callback_user_data (ptr) - offset 88
        segment.set(ValueLayout.ADDRESS, 88, newSegmentCallbackUserData);

        // encoder_begin_callback (ptr) - offset 96
        segment.set(ValueLayout.ADDRESS, 96, encoderBeginCallback);

        // encoder_begin_callback_user_data (ptr) - offset 104
        segment.set(ValueLayout.ADDRESS, 104, encoderBeginCallbackUserData);

        return segment;
    }

    @Override
    public String toString() {
        return String.format("FullParams{strategy=%s, threads=%d, language=%s, flags=0x%X}",
            strategy, cpuThreads, language, flags);
    }
}
