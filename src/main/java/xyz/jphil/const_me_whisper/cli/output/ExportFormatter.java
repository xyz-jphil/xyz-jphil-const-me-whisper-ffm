package xyz.jphil.const_me_whisper.cli.output;

import xyz.jphil.const_me_whisper.struct.Segment;
import xyz.jphil.const_me_whisper.struct.Token;

import java.io.IOException;
import java.io.Writer;
import java.time.Duration;
import java.util.List;

/**
 * Formats transcription results for export to files.
 * Supports multiple output formats: plain text and timestamped text.
 */
public class ExportFormatter {

    public enum Format {
        /** Plain text without timestamps */
        PLAIN_TEXT,
        /** Text with timestamps in SRT/subtitle format: [00:12.340 - 00:15.220] text */
        TIMESTAMPED_TEXT
    }

    private final Format format;
    private final ColoredOutputFormatter colorFormatter;

    public ExportFormatter(Format format, boolean colorOutput) {
        this.format = format;
        this.colorFormatter = new ColoredOutputFormatter(colorOutput);
    }

    /**
     * Writes segments to a Writer in the specified format.
     */
    public void writeSegments(List<Segment> segments, Writer writer) throws IOException {
        for (Segment segment : segments) {
            writeSegment(segment, writer);
        }
    }

    /**
     * Writes tokens to a Writer with colors based on confidence.
     */
    public void writeTokens(List<Token> tokens, Writer writer) throws IOException {
        for (Token token : tokens) {
            if (format == Format.TIMESTAMPED_TEXT) {
                String timestamp = formatTimestampRange(token.beginTime(), token.endTime());
                writer.write(colorFormatter.formatTimestamp(timestamp) + " ");
            }
            writer.write(colorFormatter.formatToken(token));
            writer.write(" ");
        }
        writer.write("\n");
    }

    /**
     * Writes a single segment to a Writer.
     */
    private void writeSegment(Segment segment, Writer writer) throws IOException {
        if (format == Format.TIMESTAMPED_TEXT) {
            String timestamp = formatTimestampRange(segment.beginTime(), segment.endTime());
            writer.write(colorFormatter.formatTimestamp(timestamp) + " ");
        }

        writer.write(segment.text());
        writer.write("\n");
    }

    /**
     * Formats a time range as [HH:MM:SS.mmm - HH:MM:SS.mmm]
     */
    public String formatTimestampRange(Duration begin, Duration end) {
        return String.format("[%s - %s]",
            formatDuration(begin),
            formatDuration(end));
    }

    /**
     * Formats a Duration as HH:MM:SS.mmm or MM:SS.mmm (omitting hours if zero)
     */
    private String formatDuration(Duration d) {
        long hours = d.toHours();
        long mins = d.toMinutesPart();
        long secs = d.toSecondsPart();
        long millis = d.toMillisPart();

        if (hours > 0) {
            return String.format("%02d:%02d:%02d.%03d", hours, mins, secs, millis);
        } else {
            return String.format("%02d:%02d.%03d", mins, secs, millis);
        }
    }

    /**
     * Returns plain text content (strips colors) from segments.
     */
    public static String toPlainText(List<Segment> segments) {
        StringBuilder sb = new StringBuilder();
        for (Segment segment : segments) {
            sb.append(segment.text()).append("\n");
        }
        return sb.toString();
    }

    /**
     * Returns timestamped text from segments.
     */
    public static String toTimestampedText(List<Segment> segments) {
        StringBuilder sb = new StringBuilder();
        ExportFormatter formatter = new ExportFormatter(Format.TIMESTAMPED_TEXT, false);
        for (Segment segment : segments) {
            Duration begin = segment.beginTime();
            Duration end = segment.endTime();
            sb.append(formatter.formatTimestampRange(begin, end))
              .append(" ")
              .append(segment.text())
              .append("\n");
        }
        return sb.toString();
    }
}
