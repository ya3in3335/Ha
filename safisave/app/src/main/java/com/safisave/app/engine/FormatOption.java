package com.safisave.app.engine;

import java.util.Locale;

/** One real stream offered by the site, as reported by yt-dlp. */
public class FormatOption {
    public String id;
    public String ext;
    public String vcodec;
    public String acodec;
    public int width;
    public int height;
    public double fps;
    /** Total / video / audio bitrate in kbit/s. */
    public double tbr, vbr, abr;
    /** Exact or approximate size in bytes; 0 when unknown. */
    public long size;
    public boolean sizeApprox;
    public String note;
    public String protocol;

    public boolean hasVideo() { return vcodec != null && !"none".equals(vcodec); }
    public boolean hasAudio() { return acodec != null && !"none".equals(acodec); }

    /** Estimated output size when merged with the given audio stream (or alone). */
    public long estimatedSize(FormatOption audio, long durationSec) {
        long v = size > 0 ? size : (tbr > 0 && durationSec > 0 ? (long) (tbr * 125 * durationSec) : 0);
        if (hasAudio() || audio == null) return v;
        long a = audio.size > 0 ? audio.size
                : (audio.abr > 0 && durationSec > 0 ? (long) (audio.abr * 125 * durationSec) : 0);
        return v > 0 ? v + a : 0;
    }

    public String resolutionLabel() {
        if (!hasVideo()) return "Audio";
        int p = Math.min(width > 0 ? width : height, height > 0 ? height : width);
        if (width > 0 && height > 0 && height > width) p = width; // portrait (TikTok, Shorts)
        String base = (p > 0 ? p : height) + "p";
        if (p >= 4320) base = "8K · " + base; else if (p >= 2160) base = "4K · " + base;
        else if (p >= 1440) base = "2K · " + base;
        if (fps > 30.5) base += Math.round(fps);
        return base;
    }

    public String codecLabel() {
        StringBuilder sb = new StringBuilder();
        if (hasVideo()) sb.append(prettyCodec(vcodec));
        if (hasAudio()) {
            if (sb.length() > 0) sb.append(" + ");
            sb.append(prettyCodec(acodec));
        }
        return sb.toString();
    }

    public String bitrateLabel() {
        double kb = hasVideo() ? (vbr > 0 ? vbr : tbr) : (abr > 0 ? abr : tbr);
        if (kb <= 0) return "";
        if (kb >= 1000) return String.format(Locale.US, "%.1f Mb/s", kb / 1000.0);
        return Math.round(kb) + " kb/s";
    }

    public static String prettyCodec(String c) {
        if (c == null) return "?";
        String s = c.toLowerCase(Locale.US);
        if (s.startsWith("avc") || s.startsWith("h264")) return "H.264";
        if (s.startsWith("hev") || s.startsWith("hvc") || s.startsWith("h265")) return "H.265";
        if (s.startsWith("vp09") || s.startsWith("vp9")) return "VP9";
        if (s.startsWith("vp8")) return "VP8";
        if (s.startsWith("av01") || s.startsWith("av1")) return "AV1";
        if (s.startsWith("mp4a") || s.startsWith("aac")) return "AAC";
        if (s.startsWith("opus")) return "Opus";
        if (s.startsWith("vorbis")) return "Vorbis";
        if (s.startsWith("ec-3") || s.startsWith("eac3")) return "E-AC-3";
        if (s.startsWith("ac-3") || s.startsWith("ac3")) return "AC-3";
        if (s.startsWith("flac")) return "FLAC";
        if (s.startsWith("mp3")) return "MP3";
        int dot = c.indexOf('.');
        return (dot > 0 ? c.substring(0, dot) : c).toUpperCase(Locale.US);
    }

    public static String formatBytes(long bytes) {
        if (bytes <= 0) return "—";
        String[] units = {"B", "KB", "MB", "GB", "TB"};
        double v = bytes;
        int u = 0;
        while (v >= 1024 && u < units.length - 1) { v /= 1024; u++; }
        return String.format(Locale.getDefault(), u >= 2 ? "%.1f %s" : "%.0f %s", v, units[u]);
    }
}
