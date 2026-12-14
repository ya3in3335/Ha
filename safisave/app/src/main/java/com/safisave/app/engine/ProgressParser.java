package com.safisave.app.engine;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Turns yt-dlp / aria2c console lines into an overall {@link Progress}.
 * A video job downloads two streams (video then audio) and then merges them, so the
 * per-stream percentage is mapped onto weighted slices of the overall bar.
 */
public class ProgressParser {
    // [download]  45.3% of ~  12.34MiB at    2.10MiB/s ETA 00:05 (frag 3/20)
    private static final Pattern YTDLP = Pattern.compile(
            "\\[download]\\s+([\\d.]+)%\\s+of\\s+~?\\s*([\\d.]+\\s*[KMGT]?i?B)(?:\\s+at\\s+([\\d.]+\\s*[KMGT]?i?B)/s)?(?:\\s+ETA\\s+([\\d:]+|Unknown))?");
    // [#2089b0 400KiB/33MiB(1%) CN:16 DL:115KiB ETA:4m4s]
    private static final Pattern ARIA = Pattern.compile(
            "\\[#\\w+\\s+([\\d.]+[KMGT]?i?B)/([\\d.]+[KMGT]?i?B)\\((\\d+)%\\)(?:.*?DL:([\\d.]+[KMGT]?i?B))?(?:.*?ETA:((?:\\d+h)?(?:\\d+m)?(?:\\d+s)?))?");

    private final boolean twoStreams;
    private int streamIndex = -1;
    private final Progress progress = new Progress();

    public ProgressParser(boolean expectTwoStreams) {
        this.twoStreams = expectTwoStreams;
    }

    public Progress current() { return progress; }

    /**
     * Seeds the bar with progress saved before a pause or a crash. yt-dlp resumes from its
     * .part files but reports its own percentage from the restart, and the bar must not jump back.
     */
    public void resumeFrom(float saved) {
        if (saved > 0f && saved < 1f) progress.fraction = Math.max(progress.fraction, saved);
    }

    /** Feeds one console line; returns true if the visible state changed. */
    public boolean feed(String line) {
        if (line == null) return false;
        line = line.trim();
        if (line.startsWith("[download] Destination:") || line.startsWith("[download] Resuming download")) {
            if (line.startsWith("[download] Destination:")) streamIndex++;
            progress.phase = !twoStreams ? Progress.PHASE_DOWNLOAD
                    : (streamIndex <= 0 ? Progress.PHASE_VIDEO : Progress.PHASE_AUDIO);
            return true;
        }
        if (line.startsWith("[Merger]")) {
            progress.phase = Progress.PHASE_MERGING;
            progress.fraction = 0.97f;
            progress.etaSec = -1;
            progress.speedBytesPerSec = 0;
            return true;
        }
        if (line.startsWith("[ExtractAudio]") || line.startsWith("[EmbedThumbnail]")
                || line.startsWith("[Metadata]") || line.startsWith("[EmbedSubtitle]")
                || line.startsWith("[SponsorBlock]") || line.startsWith("[ModifyChapters]")
                || line.startsWith("[FixupM3u8]") || line.startsWith("[VideoRemuxer]")) {
            if (progress.phase != Progress.PHASE_MERGING) progress.fraction = 0.98f;
            progress.phase = Progress.PHASE_POST;
            progress.etaSec = -1;
            progress.speedBytesPerSec = 0;
            return true;
        }
        Matcher m = YTDLP.matcher(line);
        if (m.find()) {
            float pct = parseFloat(m.group(1)) / 100f;
            long total = parseSize(m.group(2));
            double speed = m.group(3) != null ? parseSize(m.group(3)) : 0;
            long eta = parseEta(m.group(4));
            apply(pct, total, speed, eta);
            return true;
        }
        m = ARIA.matcher(line);
        if (m.find()) {
            long done = parseSize(m.group(1));
            long total = parseSize(m.group(2));
            float pct = total > 0 ? (float) done / total : parseFloat(m.group(3)) / 100f;
            double speed = m.group(4) != null ? parseSize(m.group(4)) : 0;
            long eta = parseAriaEta(m.group(5));
            apply(pct, total, speed, eta);
            return true;
        }
        return false;
    }

    private void apply(float streamPct, long total, double speed, long eta) {
        if (progress.phase == Progress.PHASE_STARTING) {
            progress.phase = twoStreams ? Progress.PHASE_VIDEO : Progress.PHASE_DOWNLOAD;
            if (streamIndex < 0) streamIndex = 0;
        }
        streamPct = Math.max(0f, Math.min(1f, streamPct));
        float overall;
        if (!twoStreams) overall = streamPct * 0.97f;
        else if (streamIndex <= 0) overall = streamPct * 0.85f;   // video stream is most of the bytes
        else overall = 0.85f + streamPct * 0.12f;                   // audio stream
        // Never move backwards because a new stream starts at 0%.
        progress.fraction = Math.max(progress.fraction, overall);
        progress.totalBytes = total;
        progress.downloadedBytes = (long) (total * streamPct);
        progress.speedBytesPerSec = speed;
        progress.etaSec = eta;
    }

    private static float parseFloat(String s) {
        try { return Float.parseFloat(s); } catch (Exception e) { return 0f; }
    }

    static long parseSize(String s) {
        if (s == null) return 0;
        Matcher m = Pattern.compile("([\\d.]+)\\s*([KMGT]?)(i?)B").matcher(s.trim());
        if (!m.find()) return 0;
        double v = parseFloat(m.group(1));
        int base = m.group(3).isEmpty() ? 1000 : 1024;
        switch (m.group(2).toUpperCase(Locale.US)) {
            case "K": v *= base; break;
            case "M": v *= Math.pow(base, 2); break;
            case "G": v *= Math.pow(base, 3); break;
            case "T": v *= Math.pow(base, 4); break;
            default: break;
        }
        return (long) v;
    }

    private static long parseEta(String s) {
        if (s == null || s.equals("Unknown")) return -1;
        String[] parts = s.split(":");
        long total = 0;
        for (String p : parts) {
            try { total = total * 60 + Long.parseLong(p); } catch (NumberFormatException e) { return -1; }
        }
        return total;
    }

    private static long parseAriaEta(String s) {
        if (s == null || s.isEmpty()) return -1;
        long total = 0;
        Matcher m = Pattern.compile("(\\d+)([hms])").matcher(s);
        while (m.find()) {
            long n = Long.parseLong(m.group(1));
            total += "h".equals(m.group(2)) ? n * 3600 : "m".equals(m.group(2)) ? n * 60 : n;
        }
        return total;
    }
}
