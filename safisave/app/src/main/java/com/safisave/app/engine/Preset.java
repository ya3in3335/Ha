package com.safisave.app.engine;

import androidx.annotation.Nullable;
import androidx.annotation.StringRes;

import com.safisave.app.R;

/**
 * Quality presets. Every video preset downloads the best video stream and the best audio stream
 * separately and lets ffmpeg merge them with stream copy (-c copy): nothing is ever re-encoded.
 */
public enum Preset {
    ORIGINAL("original", R.string.preset_original, R.string.preset_original_desc,
            "bv*+ba/b", "mkv", false),
    BEST_MP4("mp4", R.string.preset_mp4, R.string.preset_mp4_desc,
            "bv*[vcodec^=avc1]+ba[ext=m4a]/b[ext=mp4]/b", "mp4", false),
    P1080("1080", R.string.preset_1080, R.string.preset_capped_desc,
            "bv*[height<=1080]+ba/b[height<=1080]", "mkv", false),
    P720("720", R.string.preset_720, R.string.preset_capped_desc,
            "bv*[height<=720]+ba/b[height<=720]", "mkv", false),
    P480("480", R.string.preset_480, R.string.preset_capped_desc,
            "bv*[height<=480]+ba/b[height<=480]", "mkv", false),
    AUDIO_ORIGINAL("audio_original", R.string.preset_audio_original, R.string.preset_audio_original_desc,
            "ba/b", null, true),
    AUDIO_MP3("audio_mp3", R.string.preset_audio_mp3, R.string.preset_audio_mp3_desc,
            "ba/b", null, true);

    public final String key;
    @StringRes public final int label;
    @StringRes public final int description;
    public final String selector;
    @Nullable public final String container;
    public final boolean audio;

    Preset(String key, int label, int description, String selector, @Nullable String container, boolean audio) {
        this.key = key;
        this.label = label;
        this.description = description;
        this.selector = selector;
        this.container = container;
        this.audio = audio;
    }

    public static Preset fromKey(@Nullable String key) {
        for (Preset p : values()) if (p.key.equals(key)) return p;
        return ORIGINAL;
    }
}
