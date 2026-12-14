package com.safisave.app.engine;

import com.safisave.app.data.DownloadEntity;
import com.yausername.youtubedl_android.YoutubeDLRequest;

import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** Builds the yt-dlp command for one job. */
public final class RequestFactory {
    private RequestFactory() {}

    public static final String OUTPUT_TEMPLATE = "%(title).150B [%(id)s].%(ext)s";
    public static final String FILEPATH_FILE = "filepath.txt";
    public static final String TITLE_FILE = "title.txt";
    public static final String THUMB_FILE = "thumb.txt";

    /** The user settings that affect the command line (kept free of Android types so it is unit-testable). */
    public static class Options {
        public String cookiesPath;
        public boolean aria2c;
        public boolean sponsorBlock;
    }

    /**
     * @param jobDir     private working directory of this job; every output and child process lives in it
     * @param embedThumb false on the automatic retry after a thumbnail post-processing failure
     */
    public static YoutubeDLRequest build(DownloadEntity job, File jobDir, Options settings, boolean embedThumb) {
        YoutubeDLRequest r = new YoutubeDLRequest(job.url);
        boolean custom = "custom".equals(job.presetKey);
        List<String> customArgs = custom ? ArgTokenizer.tokenize(job.extraArgs) : new ArrayList<>();

        // Everything lands in the job directory; the finished file is moved to public storage afterwards.
        r.addOption("-P", jobDir.getAbsolutePath());
        if (!customArgs.contains("-o") && !customArgs.contains("--output")) r.addOption("-o", OUTPUT_TEMPLATE);
        r.addOption("--no-playlist");
        r.addOption("--no-mtime");
        r.addOption("--newline");
        r.addOption("--retries", 10);
        r.addOption("--fragment-retries", 10);
        r.addOption("--concurrent-fragments", 8);
        r.addCommands(Arrays.asList("--print-to-file", "after_move:filepath", new File(jobDir, FILEPATH_FILE).getAbsolutePath()));
        r.addCommands(Arrays.asList("--print-to-file", "before_dl:%(title)s", new File(jobDir, TITLE_FILE).getAbsolutePath()));
        r.addCommands(Arrays.asList("--print-to-file", "before_dl:%(thumbnail)s", new File(jobDir, THUMB_FILE).getAbsolutePath()));

        if (settings.cookiesPath != null) r.addOption("--cookies", settings.cookiesPath);

        if (settings.aria2c) {
            r.addOption("--downloader", "libaria2c.so");
            r.addOption("--external-downloader-args", "aria2c:--summary-interval=1 -x16 -s16 -k1M");
        }

        if (custom) {
            r.addCommands(customArgs);
            return r;
        }

        // Metadata is always embedded; streams themselves are only ever copied.
        if (embedThumb) r.addOption("--embed-thumbnail");
        r.addOption("--embed-metadata");
        r.addOption("--embed-chapters");

        if (job.subLangs != null && !job.subLangs.isEmpty() && !job.audioOnly) {
            r.addOption("--write-subs");
            r.addOption("--write-auto-subs");
            r.addOption("--sub-langs", job.subLangs);
        }
        if (!job.audioOnly) r.addOption("--embed-subs");

        if (settings.sponsorBlock) r.addOption("--sponsorblock-remove", "sponsor,selfpromo");

        Preset preset = Preset.fromKey(job.presetKey);
        if ("format".equals(job.presetKey) && job.formatSelector != null) {
            // A specific stream picked in the format list.
            r.addOption("-f", job.formatSelector);
            if (job.audioOnly) {
                r.addOption("-x"); // "best" audio format = stream copy into a clean .m4a/.opus
            } else {
                r.addOption("--merge-output-format", job.container != null ? job.container : "mkv");
            }
            return r;
        }

        r.addOption("-f", preset.selector);
        if (preset == Preset.AUDIO_MP3) {
            r.addOption("-x");
            r.addOption("--audio-format", "mp3");
            r.addOption("--audio-quality", "0");
        } else if (preset == Preset.AUDIO_ORIGINAL) {
            // Extract without --audio-format: yt-dlp copies the original AAC/Opus stream, no conversion.
            r.addOption("-x");
        } else {
            String container = job.container != null ? job.container : preset.container;
            r.addOption("--merge-output-format", container != null ? container : "mkv");
        }
        return r;
    }

    /** True when the job will download a separate video and audio stream. */
    public static boolean expectsTwoStreams(DownloadEntity job) {
        if (job.audioOnly || "custom".equals(job.presetKey)) return false;
        if ("format".equals(job.presetKey)) return job.formatSelector != null && job.formatSelector.contains("+");
        return true;
    }
}
