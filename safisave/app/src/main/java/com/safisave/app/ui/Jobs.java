package com.safisave.app.ui;

import android.content.Context;

import androidx.annotation.Nullable;

import com.safisave.app.data.DownloadEntity;
import com.safisave.app.data.Settings;
import com.safisave.app.engine.FormatOption;
import com.safisave.app.engine.MediaInfo;
import com.safisave.app.engine.Preset;

import java.util.Locale;

/** Builds DownloadEntity rows from what the user picked. */
public final class Jobs {
    private Jobs() {}

    public static DownloadEntity fromPreset(Context c, String url, @Nullable MediaInfo info, Preset preset,
                                            @Nullable String container, @Nullable String subLangs) {
        DownloadEntity e = base(url, info);
        e.presetKey = preset.key;
        e.audioOnly = preset.audio;
        e.container = preset.audio ? null : (container != null ? container : preset.container);
        e.formatLabel = c.getString(preset.label) + (e.container != null ? " · " + e.container.toUpperCase(Locale.US) : "");
        e.subLangs = preset.audio ? null : (subLangs != null ? subLangs : nullIfEmpty(new Settings(c).defaultSubLangs()));
        return e;
    }

    /** A specific stream from the format list: video-only streams are merged with the best audio. */
    public static DownloadEntity fromFormat(Context c, MediaInfo info, FormatOption f, String container, @Nullable String subLangs) {
        DownloadEntity e = base(info.url, info);
        e.presetKey = "format";
        e.audioOnly = !f.hasVideo();
        if (e.audioOnly) {
            e.formatSelector = f.id;
            e.formatLabel = f.codecLabel() + (f.bitrateLabel().isEmpty() ? "" : " · " + f.bitrateLabel());
        } else {
            e.formatSelector = f.hasAudio() ? f.id : f.id + "+ba/" + f.id;
            e.container = container;
            FormatOption audio = info.bestAudio();
            String codecs = f.hasAudio() || audio == null ? f.codecLabel() : f.codecLabel() + " + " + FormatOption.prettyCodec(audio.acodec);
            e.formatLabel = f.resolutionLabel() + " · " + codecs + " · " + container.toUpperCase(Locale.US);
            e.subLangs = subLangs;
        }
        return e;
    }

    public static DownloadEntity custom(String url, String args, String label) {
        DownloadEntity e = base(url, null);
        e.presetKey = "custom";
        e.extraArgs = args;
        e.formatLabel = label;
        return e;
    }

    private static DownloadEntity base(String url, @Nullable MediaInfo info) {
        DownloadEntity e = new DownloadEntity();
        e.url = url;
        if (info != null && !info.isPlaylist) {
            e.title = info.title;
            e.thumbnail = info.thumbnail;
            e.uploader = info.uploader;
            e.durationSec = info.durationSec;
        }
        return e;
    }

    @Nullable
    static String nullIfEmpty(String s) { return s == null || s.trim().isEmpty() ? null : s.trim(); }
}
