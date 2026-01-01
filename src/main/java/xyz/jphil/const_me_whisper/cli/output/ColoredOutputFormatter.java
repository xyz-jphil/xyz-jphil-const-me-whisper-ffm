package xyz.jphil.const_me_whisper.cli.output;

import xyz.jphil.const_me_whisper.struct.Token;

/**
 * Formats transcription output with ANSI colors based on confidence levels.
 * Colors match the Const-me Whisper style:
 * - Green (high confidence): probability > 0.9
 * - Yellow (medium confidence): probability 0.7 - 0.9
 * - Red (low confidence): probability < 0.7
 */
public class ColoredOutputFormatter {

    // ANSI color codes
    private static final String ANSI_RESET = "\u001B[0m";
    private static final String ANSI_RED = "\u001B[31m";
    private static final String ANSI_YELLOW = "\u001B[33m";
    private static final String ANSI_GREEN = "\u001B[32m";
    private static final String ANSI_BRIGHT_BLACK = "\u001B[90m";  // For timestamps

    private final boolean colorEnabled;

    public ColoredOutputFormatter(boolean colorEnabled) {
        this.colorEnabled = colorEnabled;
    }

    /**
     * Formats a token with color based on its probability.
     */
    public String formatToken(Token token) {
        if (!colorEnabled) {
            return token.text();
        }

        float prob = token.probability();
        String color;

        if (prob > 0.9f) {
            color = ANSI_GREEN;
        } else if (prob >= 0.7f) {
            color = ANSI_YELLOW;
        } else {
            color = ANSI_RED;
        }

        return color + token.text() + ANSI_RESET;
    }

    /**
     * Formats timestamp text in dim gray color.
     */
    public String formatTimestamp(String timestamp) {
        if (!colorEnabled) {
            return timestamp;
        }
        return ANSI_BRIGHT_BLACK + timestamp + ANSI_RESET;
    }

    /**
     * Returns a colored confidence indicator.
     */
    public String confidenceIndicator(float probability) {
        if (!colorEnabled) {
            return String.format("%.1f%%", probability * 100);
        }

        String color;
        String symbol;

        if (probability > 0.9f) {
            color = ANSI_GREEN;
            symbol = "●";
        } else if (probability >= 0.7f) {
            color = ANSI_YELLOW;
            symbol = "●";
        } else {
            color = ANSI_RED;
            symbol = "●";
        }

        return color + symbol + ANSI_RESET;
    }

    /**
     * Strips all ANSI color codes from text.
     */
    public static String stripColors(String text) {
        return text.replaceAll("\u001B\\[[;\\d]*m", "");
    }

    /**
     * Creates a formatter with colors enabled.
     */
    public static ColoredOutputFormatter withColors() {
        return new ColoredOutputFormatter(true);
    }

    /**
     * Creates a formatter with colors disabled (plain text).
     */
    public static ColoredOutputFormatter plainText() {
        return new ColoredOutputFormatter(false);
    }
}
