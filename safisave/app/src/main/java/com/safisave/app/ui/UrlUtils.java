package com.safisave.app.ui;

import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Finds links inside shared text ("Check this out! https://vm.tiktok.com/…"). */
public final class UrlUtils {
    private UrlUtils() {}

    /** Joins the non-empty parts with a middle dot, so a missing uploader never leaves a stray separator. */
    public static String joinMeta(String... parts) {
        StringBuilder sb = new StringBuilder();
        for (String p : parts) {
            if (p == null || p.trim().isEmpty()) continue;
            if (sb.length() > 0) sb.append(" · ");
            sb.append(p.trim());
        }
        return sb.toString();
    }

    private static final Pattern URL = Pattern.compile("https?://[^\\s<>\"'“”]+", Pattern.CASE_INSENSITIVE);

    @Nullable
    public static String firstUrl(@Nullable CharSequence text) {
        if (text == null) return null;
        Matcher m = URL.matcher(text);
        return m.find() ? trim(m.group()) : null;
    }

    public static List<String> allUrls(@Nullable CharSequence text) {
        List<String> out = new ArrayList<>();
        if (text == null) return out;
        Matcher m = URL.matcher(text);
        while (m.find()) {
            String u = trim(m.group());
            if (!out.contains(u)) out.add(u);
        }
        return out;
    }

    private static String trim(String u) {
        while (!u.isEmpty() && ".,;:!?)]}".indexOf(u.charAt(u.length() - 1)) >= 0) u = u.substring(0, u.length() - 1);
        return u;
    }

    public static String formatDuration(long sec) {
        if (sec <= 0) return "";
        if (sec >= 3600) return String.format(java.util.Locale.getDefault(), "%d:%02d:%02d", sec / 3600, (sec / 60) % 60, sec % 60);
        return String.format(java.util.Locale.getDefault(), "%d:%02d", sec / 60, sec % 60);
    }
}
