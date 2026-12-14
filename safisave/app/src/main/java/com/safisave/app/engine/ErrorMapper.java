package com.safisave.app.engine;

import androidx.annotation.StringRes;

import com.safisave.app.R;

import java.util.Locale;

/** Classifies yt-dlp error output into a few kinds with readable, translated messages. */
public final class ErrorMapper {
    private ErrorMapper() {}

    public static final String GEO = "geo";
    public static final String PRIVATE = "private";
    public static final String LOGIN = "login";
    public static final String UNSUPPORTED = "unsupported";
    public static final String STORAGE = "storage";
    public static final String NETWORK = "network";
    public static final String UNAVAILABLE = "unavailable";
    public static final String THUMBNAIL = "thumbnail";
    public static final String GENERIC = "generic";

    public static String classify(String raw) {
        if (raw == null) return GENERIC;
        String s = raw.toLowerCase(Locale.US);
        if (s.contains("no space left") || s.contains("enospc") || s.contains("disk full")) return STORAGE;
        if (s.contains("available in your country") || s.contains("geo restrict")
                || s.contains("geo-restrict") || s.contains("not available from your location")) return GEO;
        if (s.contains("private video") || s.contains("this video is private")
                || s.contains("is private") || s.contains("members-only")) return PRIVATE;
        if (s.contains("sign in to confirm") || s.contains("login required") || s.contains("log in")
                || s.contains("--cookies") || s.contains("age-restricted") || s.contains("requires authentication")
                || s.contains("rate-limit reached") || s.contains("empty media response")) return LOGIN;
        if (s.contains("unsupported url") || s.contains("no video formats found")
                || s.contains("is not a valid url")) return UNSUPPORTED;
        if (s.contains("unable to download webpage") || s.contains("failed to resolve")
                || s.contains("network is unreachable") || s.contains("timed out")
                || s.contains("connection reset") || s.contains("errno 7") || s.contains("errno 101")
                || s.contains("errno 104") || s.contains("errno 110") || s.contains("temporary failure in name resolution")
                || s.contains("connection refused") || s.contains("remote end closed")) return NETWORK;
        if ((s.contains("embedthumbnail") || s.contains("thumbnail")) && s.contains("postprocessing")) return THUMBNAIL;
        if (s.contains("video unavailable") || s.contains("has been removed") || s.contains("http error 404")
                || s.contains("does not exist")) return UNAVAILABLE;
        return GENERIC;
    }

    @StringRes
    public static int message(String kind) {
        if (kind == null) return R.string.err_generic;
        switch (kind) {
            case GEO: return R.string.err_geo;
            case PRIVATE: return R.string.err_private;
            case LOGIN: return R.string.err_login;
            case UNSUPPORTED: return R.string.err_unsupported;
            case STORAGE: return R.string.err_storage;
            case NETWORK: return R.string.err_network;
            case UNAVAILABLE: return R.string.err_unavailable;
            default: return R.string.err_generic;
        }
    }

    /** The last "ERROR:" line of yt-dlp's output, for the details view. */
    public static String lastErrorLine(String raw) {
        if (raw == null) return "";
        String[] lines = raw.split("\n");
        for (int i = lines.length - 1; i >= 0; i--) {
            String l = lines[i].trim();
            if (l.startsWith("ERROR:")) return l.substring(6).trim();
        }
        for (int i = lines.length - 1; i >= 0; i--) {
            if (!lines[i].trim().isEmpty()) return lines[i].trim();
        }
        return raw.trim();
    }
}
