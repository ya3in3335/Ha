package com.safisave.app.engine;

import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.List;

/** What yt-dlp knows about a link: a single video (with its real formats) or a playlist. */
public class MediaInfo {
    public String url;
    public String id;
    public String title;
    public String uploader;
    public String thumbnail;
    public long durationSec;
    public String extractor;

    public boolean isPlaylist;
    public final List<PlaylistEntry> entries = new ArrayList<>();

    public final List<FormatOption> videoFormats = new ArrayList<>();
    public final List<FormatOption> audioFormats = new ArrayList<>();
    public final List<SubtitleTrack> subtitles = new ArrayList<>();

    @Nullable
    public FormatOption bestVideo() { return videoFormats.isEmpty() ? null : videoFormats.get(0); }

    @Nullable
    public FormatOption bestAudio() { return audioFormats.isEmpty() ? null : audioFormats.get(0); }

    public static class PlaylistEntry {
        public String url;
        public String title;
        public String thumbnail;
        public long durationSec;
        public boolean selected = true;
    }

    public static class SubtitleTrack {
        public String lang;
        public String name;
        public boolean automatic;
        public boolean selected;
    }
}
