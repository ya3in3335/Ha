package com.safisave.app.data;

import androidx.annotation.NonNull;
import androidx.room.Entity;
import androidx.room.Index;
import androidx.room.PrimaryKey;

/**
 * One download job. The same row lives through the whole life cycle:
 * QUEUED → RUNNING → (PAUSED) → COMPLETED / FAILED / CANCELED.
 * The history screen shows COMPLETED rows, the queue screen shows the rest.
 */
@Entity(tableName = "downloads", indices = {@Index("status"), @Index("groupId")})
public class DownloadEntity {
    public static final int QUEUED = 0;
    public static final int RUNNING = 1;
    public static final int PAUSED = 2;
    public static final int COMPLETED = 3;
    public static final int FAILED = 4;
    public static final int CANCELED = 5;

    @PrimaryKey(autoGenerate = true)
    public long id;

    @NonNull public String url = "";
    public String title;
    public String thumbnail;
    public String uploader;
    public long durationSec;

    /** Preset key (see engine.Preset) or "format" / "custom". */
    public String presetKey;
    /** yt-dlp -f selector actually used. Null for presets that build their own. */
    public String formatSelector;
    /** Human readable label, e.g. "2160p60 · VP9 + Opus · MKV". */
    public String formatLabel;
    /** Merge container: mkv / mp4 / null (keep). */
    public String container;
    public boolean audioOnly;
    /** Comma separated subtitle languages to download and embed. */
    public String subLangs;
    /** Raw extra yt-dlp arguments (custom command mode). */
    public String extraArgs;

    /** Playlist folder name; jobs sharing a groupId run one after another. */
    public String playlistTitle;
    public String groupId;

    public int status = QUEUED;
    public String errorKind;
    public String errorMessage;
    public float progress;
    public int retryCount;

    public String outputUri;
    public String outputName;
    public String outputMime;
    public long fileSize;

    public long createdAt;
    public long completedAt;

    public boolean isActive() {
        return status == QUEUED || status == RUNNING;
    }
}
