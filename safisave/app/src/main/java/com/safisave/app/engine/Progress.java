package com.safisave.app.engine;

/** A snapshot of one running job, published to the UI and the notification. */
public class Progress {
    public static final int PHASE_STARTING = 0;
    public static final int PHASE_VIDEO = 1;
    public static final int PHASE_AUDIO = 2;
    public static final int PHASE_DOWNLOAD = 3;
    public static final int PHASE_MERGING = 4;
    public static final int PHASE_POST = 5;
    public static final int PHASE_SAVING = 6;

    /** Overall 0..1, or -1 when indeterminate. */
    public float fraction = -1f;
    public int phase = PHASE_STARTING;
    public double speedBytesPerSec;
    public long etaSec = -1;
    public long downloadedBytes;
    public long totalBytes;
    public String title;

    public Progress copy() {
        Progress p = new Progress();
        p.fraction = fraction;
        p.phase = phase;
        p.speedBytesPerSec = speedBytesPerSec;
        p.etaSec = etaSec;
        p.downloadedBytes = downloadedBytes;
        p.totalBytes = totalBytes;
        p.title = title;
        return p;
    }
}
