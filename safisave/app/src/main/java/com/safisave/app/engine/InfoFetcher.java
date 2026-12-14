package com.safisave.app.engine;

import android.content.Context;

import com.safisave.app.data.Settings;
import com.yausername.youtubedl_android.YoutubeDL;
import com.yausername.youtubedl_android.YoutubeDLRequest;
import com.yausername.youtubedl_android.YoutubeDLResponse;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.Collections;
import java.util.Iterator;
import java.util.Locale;

/**
 * Reads metadata for a link. YoutubeDL.getInfo() maps only part of yt-dlp's JSON (no playlists,
 * no subtitles), so we run the equivalent "--dump-single-json" request ourselves and parse all of it.
 */
public final class InfoFetcher {
    private InfoFetcher() {}

    public static final String INFO_PROCESS_PREFIX = "info-";

    public static MediaInfo fetch(Context context, String url, String processId) throws Exception {
        EngineManager.get().awaitReady();
        YoutubeDLRequest request = new YoutubeDLRequest(url);
        request.addOption("--dump-single-json");
        request.addOption("--flat-playlist");
        request.addOption("--no-playlist"); // "watch?v=…&list=…" means the video, a pure playlist URL stays a playlist
        request.addOption("--no-warnings");
        request.addOption("--socket-timeout", 20);
        Settings settings = new Settings(context);
        if (settings.useCookies()) request.addOption("--cookies", settings.cookiesFile().getAbsolutePath());
        YoutubeDLResponse response = YoutubeDL.getInstance().execute(request, processId, null);
        return parse(url, new JSONObject(response.getOut()));
    }

    static MediaInfo parse(String url, JSONObject j) throws JSONException {
        MediaInfo info = new MediaInfo();
        info.url = j.optString("webpage_url", url);
        info.id = j.optString("id");
        info.title = firstNonEmpty(j.optString("title"), j.optString("fulltitle"), info.id);
        info.uploader = firstNonEmpty(j.optString("channel"), j.optString("uploader"), j.optString("playlist_uploader"));
        info.durationSec = (long) j.optDouble("duration", 0);
        info.extractor = j.optString("extractor_key", j.optString("extractor"));
        info.thumbnail = bestThumbnail(j);

        if ("playlist".equals(j.optString("_type")) && j.has("entries")) {
            info.isPlaylist = true;
            JSONArray entries = j.optJSONArray("entries");
            for (int i = 0; entries != null && i < entries.length(); i++) {
                JSONObject e = entries.optJSONObject(i);
                if (e == null) continue;
                MediaInfo.PlaylistEntry pe = new MediaInfo.PlaylistEntry();
                pe.url = firstNonEmpty(e.optString("webpage_url"), e.optString("url"), e.optString("original_url"));
                if (pe.url.isEmpty()) continue;
                pe.title = firstNonEmpty(e.optString("title"), e.optString("id"), pe.url);
                pe.durationSec = (long) e.optDouble("duration", 0);
                pe.thumbnail = bestThumbnail(e);
                info.entries.add(pe);
            }
            for (MediaInfo.PlaylistEntry pe : info.entries) {
                if (info.thumbnail != null) break;
                info.thumbnail = pe.thumbnail;
            }
            return info;
        }

        JSONArray formats = j.optJSONArray("formats");
        if (formats == null) {
            // Single-format sites: the top level object is the format.
            formats = new JSONArray().put(j);
        }
        for (int i = 0; i < formats.length(); i++) {
            JSONObject f = formats.optJSONObject(i);
            if (f == null) continue;
            FormatOption o = new FormatOption();
            o.id = f.optString("format_id");
            o.ext = f.optString("ext");
            o.vcodec = nullIfEmpty(f.optString("vcodec", null));
            o.acodec = nullIfEmpty(f.optString("acodec", null));
            o.width = f.optInt("width", 0);
            o.height = f.optInt("height", 0);
            o.fps = f.optDouble("fps", 0);
            o.tbr = f.optDouble("tbr", 0);
            o.vbr = f.optDouble("vbr", 0);
            o.abr = f.optDouble("abr", 0);
            o.note = f.optString("format_note");
            o.protocol = f.optString("protocol");
            long exact = f.optLong("filesize", 0);
            o.size = exact > 0 ? exact : f.optLong("filesize_approx", 0);
            o.sizeApprox = exact <= 0;
            if ("mhtml".equals(o.ext) || o.id.startsWith("sb")) continue; // storyboards
            // Sites that don't report codecs: infer from dimensions.
            if (o.vcodec == null && o.acodec == null) {
                if (o.height > 0) { o.vcodec = "unknown"; o.acodec = "unknown"; }
                else if (o.abr > 0) { o.vcodec = "none"; o.acodec = "unknown"; }
                else { o.vcodec = "unknown"; o.acodec = "unknown"; }
            }
            if (o.hasVideo()) info.videoFormats.add(o);
            else if (o.hasAudio()) info.audioFormats.add(o);
        }
        // Best first: resolution, then frame rate, then bitrate (roughly what "bv*" picks).
        Collections.sort(info.videoFormats, (a, b) -> {
            int c = Integer.compare(Math.max(b.height, b.width > b.height ? 0 : b.width), Math.max(a.height, a.width > a.height ? 0 : a.width));
            if (c != 0) return c;
            c = Double.compare(b.fps, a.fps);
            if (c != 0) return c;
            return Double.compare(b.vbr > 0 ? b.vbr : b.tbr, a.vbr > 0 ? a.vbr : a.tbr);
        });
        Collections.sort(info.audioFormats, (a, b) ->
                Double.compare(b.abr > 0 ? b.abr : b.tbr, a.abr > 0 ? a.abr : a.tbr));

        addSubs(info, j.optJSONObject("subtitles"), false);
        addSubs(info, j.optJSONObject("automatic_captions"), true);
        return info;
    }

    private static void addSubs(MediaInfo info, JSONObject subs, boolean automatic) {
        if (subs == null) return;
        Iterator<String> keys = subs.keys();
        while (keys.hasNext()) {
            String lang = keys.next();
            if ("live_chat".equals(lang)) continue;
            // Auto captions list every translation target; keep only the original-language ones.
            if (automatic && !lang.endsWith("-orig")) continue;
            MediaInfo.SubtitleTrack t = new MediaInfo.SubtitleTrack();
            t.lang = automatic ? lang.substring(0, lang.length() - "-orig".length()) : lang;
            JSONArray arr = subs.optJSONArray(lang);
            String name = arr != null && arr.length() > 0 ? arr.optJSONObject(0).optString("name") : "";
            Locale loc = Locale.forLanguageTag(t.lang);
            t.name = !name.isEmpty() ? name : loc.getDisplayName();
            t.automatic = automatic;
            info.subtitles.add(t);
        }
    }

    private static String bestThumbnail(JSONObject j) {
        String t = j.optString("thumbnail");
        if (!t.isEmpty()) return t;
        JSONArray thumbs = j.optJSONArray("thumbnails");
        if (thumbs != null && thumbs.length() > 0) {
            JSONObject last = thumbs.optJSONObject(thumbs.length() - 1);
            if (last != null) return nullIfEmpty(last.optString("url"));
        }
        return null;
    }

    private static String nullIfEmpty(String s) {
        return s == null || s.isEmpty() || "null".equals(s) ? null : s;
    }

    private static String firstNonEmpty(String... values) {
        for (String v : values) if (v != null && !v.isEmpty() && !"null".equals(v)) return v;
        return "";
    }
}
