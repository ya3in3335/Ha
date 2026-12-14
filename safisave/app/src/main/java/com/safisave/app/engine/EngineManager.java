package com.safisave.app.engine;

import android.content.Context;
import android.util.Log;

import androidx.annotation.Nullable;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;

import com.safisave.app.data.Settings;
import com.yausername.aria2c.Aria2c;
import com.yausername.ffmpeg.FFmpeg;
import com.yausername.youtubedl_android.YoutubeDL;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

/**
 * Owns the on-device engine (Python + yt-dlp + ffmpeg + aria2c from youtubedl-android).
 * The first init unpacks Python and can take several seconds, so it always runs off the main thread.
 */
public final class EngineManager {
    private static final String TAG = "SafiSaveEngine";
    private static final long WEEK_MS = 7L * 24 * 60 * 60 * 1000;

    public enum State { INITIALIZING, READY, UPDATING, FAILED }

    private static final EngineManager INSTANCE = new EngineManager();
    public static EngineManager get() { return INSTANCE; }

    private final MutableLiveData<State> state = new MutableLiveData<>(State.INITIALIZING);
    private final CountDownLatch ready = new CountDownLatch(1);
    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private volatile String initError;
    private volatile boolean initialized;

    private EngineManager() {}

    public LiveData<State> state() { return state; }
    public boolean isReady() { return initialized; }
    @Nullable public String initError() { return initError; }

    /** Called once from Application.onCreate(). */
    public void init(Context context) {
        Context app = context.getApplicationContext();
        executor.execute(() -> {
            try {
                YoutubeDL.getInstance().init(app);
                FFmpeg.getInstance().init(app);
                Aria2c.getInstance().init(app);
                initialized = true;
                state.postValue(State.READY);
                Log.i(TAG, "Engine ready, yt-dlp " + YoutubeDL.getInstance().versionName(app));
            } catch (Throwable t) {
                initError = t.getMessage();
                Log.e(TAG, "Engine init failed", t);
                state.postValue(State.FAILED);
            } finally {
                ready.countDown();
            }
            if (initialized) maybeWeeklyUpdate(app);
        });
    }

    /** Blocks a worker thread until the engine is usable. */
    public void awaitReady() throws EngineException {
        try {
            if (!ready.await(5, TimeUnit.MINUTES)) throw new EngineException("Engine initialisation timed out");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new EngineException("Interrupted");
        }
        if (!initialized) throw new EngineException(initError != null ? initError : "Engine failed to start");
    }

    @Nullable
    public String version(Context context) {
        if (!initialized) return null;
        String v = YoutubeDL.getInstance().versionName(context);
        return v != null ? v : YoutubeDL.getInstance().version(context);
    }

    /**
     * Downloads the latest stable yt-dlp release into private storage (sites change their APIs often).
     * Must be called off the main thread. Returns true if a new version was installed.
     */
    public boolean updateNow(Context context) throws Exception {
        awaitReady();
        state.postValue(State.UPDATING);
        try {
            YoutubeDL.UpdateStatus status = YoutubeDL.getInstance()
                    .updateYoutubeDL(context.getApplicationContext(), YoutubeDL.UpdateChannel._STABLE);
            new Settings(context).setLastUpdateCheck(System.currentTimeMillis());
            return status == YoutubeDL.UpdateStatus.DONE;
        } finally {
            state.postValue(State.READY);
        }
    }

    private void maybeWeeklyUpdate(Context app) {
        Settings settings = new Settings(app);
        if (!settings.autoUpdate()) return;
        if (System.currentTimeMillis() - settings.lastUpdateCheck() < WEEK_MS) return;
        try {
            boolean updated = updateNow(app);
            Log.i(TAG, "Weekly yt-dlp check: " + (updated ? "updated" : "already up to date"));
        } catch (Exception e) {
            Log.w(TAG, "Weekly yt-dlp check failed", e);
        }
    }

    public static class EngineException extends Exception {
        public EngineException(String message) { super(message); }
    }
}
