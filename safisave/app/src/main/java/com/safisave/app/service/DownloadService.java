package com.safisave.app.service;

import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.net.ConnectivityManager;
import android.net.Network;
import android.os.Build;
import android.os.IBinder;
import android.os.SystemClock;
import android.util.Log;

import androidx.annotation.Nullable;
import androidx.core.app.ServiceCompat;
import androidx.core.content.ContextCompat;

import com.safisave.app.data.AppDatabase;
import com.safisave.app.data.DownloadDao;
import com.safisave.app.data.DownloadEntity;
import com.safisave.app.data.Settings;
import com.safisave.app.engine.EngineManager;
import com.safisave.app.engine.ErrorMapper;
import com.safisave.app.engine.ProcessKiller;
import com.safisave.app.engine.Progress;
import com.safisave.app.engine.ProgressParser;
import com.safisave.app.engine.RequestFactory;
import com.yausername.youtubedl_android.YoutubeDL;
import com.yausername.youtubedl_android.YoutubeDLRequest;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import kotlin.Unit;

/**
 * Foreground service that runs the download queue: up to N jobs at once (1-3, from settings),
 * playlist items one after another, with pause / resume / cancel / retry.
 */
public class DownloadService extends Service {
    private static final String TAG = "DownloadService";

    public static final String ACTION_KICK = "com.safisave.action.KICK";
    public static final String ACTION_PAUSE = "com.safisave.action.PAUSE";
    public static final String ACTION_RESUME = "com.safisave.action.RESUME";
    public static final String ACTION_CANCEL = "com.safisave.action.CANCEL";
    public static final String ACTION_RETRY = "com.safisave.action.RETRY";
    public static final String EXTRA_ID = "id";

    private static final int STOP_PAUSE = DownloadEntity.PAUSED;
    private static final int STOP_CANCEL = DownloadEntity.CANCELED;

    private final Map<Long, Worker> running = new ConcurrentHashMap<>();
    private final ExecutorService pool = Executors.newCachedThreadPool();
    private NotificationHelper notifications;
    private Settings settings;
    private DownloadDao dao;
    private ConnectivityManager.NetworkCallback networkCallback;
    private volatile int lastStartId;

    public static void kick(Context context) {
        ContextCompat.startForegroundService(context, new Intent(context, DownloadService.class).setAction(ACTION_KICK));
    }

    public static void control(Context context, String action, long id) {
        ContextCompat.startForegroundService(context,
                new Intent(context, DownloadService.class).setAction(action).putExtra(EXTRA_ID, id));
    }

    /** Working directory of a job inside private cache; partial files stay here while paused. */
    public static File jobDir(Context context, long id) {
        return new File(context.getCacheDir(), "jobs/" + id);
    }

    @Override
    public void onCreate() {
        super.onCreate();
        notifications = new NotificationHelper(this);
        settings = new Settings(this);
        dao = AppDatabase.get(this).downloads();
        goForeground(0, 0);
        // Jobs that were running when the process died are resumed (yt-dlp continues .part files).
        AppDatabase.IO.execute(dao::requeueInterrupted);
        registerNetworkCallback();
    }

    @Override
    public int onStartCommand(@Nullable Intent intent, int flags, int startId) {
        lastStartId = startId;
        goForeground(running.size(), 0);
        String action = intent != null ? intent.getAction() : ACTION_KICK;
        long id = intent != null ? intent.getLongExtra(EXTRA_ID, -1) : -1;
        AppDatabase.IO.execute(() -> {
            handle(action, id);
            schedule();
        });
        return START_STICKY;
    }

    private void goForeground(int runningCount, int queued) {
        try {
            ServiceCompat.startForeground(this, NotificationHelper.SUMMARY_ID,
                    notifications.summary(runningCount, queued),
                    Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q ? ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC : 0);
        } catch (Exception e) {
            Log.w(TAG, "startForeground failed", e);
        }
    }

    /** Runs on the database thread. */
    private void handle(String action, long id) {
        if (id < 0 || action == null) return;
        DownloadEntity job = dao.get(id);
        if (job == null) return;
        Worker w = running.get(id);
        switch (action) {
            case ACTION_PAUSE:
                if (w != null) w.stop(STOP_PAUSE);
                else if (job.status == DownloadEntity.QUEUED) dao.setStatus(id, DownloadEntity.PAUSED);
                break;
            case ACTION_CANCEL:
                if (w != null) w.stop(STOP_CANCEL);
                else {
                    job.status = DownloadEntity.CANCELED;
                    dao.update(job);
                    deleteRecursive(jobDir(this, id));
                    notifications.cancel(id);
                }
                break;
            case ACTION_RETRY:
                job.retryCount = 0;
                // fall through
            case ACTION_RESUME:
                if (w == null && job.status != DownloadEntity.COMPLETED) {
                    job.status = DownloadEntity.QUEUED;
                    job.errorKind = null;
                    job.errorMessage = null;
                    dao.update(job);
                    notifications.cancel(id);
                }
                break;
            default:
                break;
        }
    }

    /** Starts as many queued jobs as allowed. Runs on the database thread. */
    private void schedule() {
        int max = settings.concurrentJobs();
        List<DownloadEntity> queued = dao.queued();
        for (DownloadEntity job : queued) {
            if (running.size() >= max) break;
            if (running.containsKey(job.id)) continue;
            if (job.groupId != null && groupBusy(job.groupId)) continue; // playlists run sequentially
            Worker w = new Worker(job);
            running.put(job.id, w);
            job.status = DownloadEntity.RUNNING;
            dao.update(job);
            pool.execute(w);
        }
        int waiting = Math.max(0, dao.activeCount() - running.size());
        if (running.isEmpty() && waiting == 0) {
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE);
            stopSelfResult(lastStartId);
        } else {
            goForeground(running.size(), waiting);
        }
    }

    private boolean groupBusy(String group) {
        for (Worker w : running.values()) if (group.equals(w.job.groupId)) return true;
        return false;
    }

    private void registerNetworkCallback() {
        ConnectivityManager cm = getSystemService(ConnectivityManager.class);
        if (cm == null) return;
        networkCallback = new ConnectivityManager.NetworkCallback() {
            @Override
            public void onAvailable(Network network) {
                // Jobs that failed because the connection dropped are retried automatically (max 3 times).
                AppDatabase.IO.execute(() -> {
                    boolean any = false;
                    for (DownloadEntity j : dao.networkFailures()) {
                        if (j.retryCount >= 3) continue;
                        j.retryCount++;
                        j.status = DownloadEntity.QUEUED;
                        j.errorKind = null;
                        dao.update(j);
                        notifications.cancel(j.id);
                        any = true;
                    }
                    if (any) schedule();
                });
            }
        };
        try {
            cm.registerDefaultNetworkCallback(networkCallback);
        } catch (Exception e) {
            networkCallback = null;
        }
    }

    @Override
    public void onDestroy() {
        if (networkCallback != null) {
            try { getSystemService(ConnectivityManager.class).unregisterNetworkCallback(networkCallback); } catch (Exception ignored) { }
        }
        for (Worker w : running.values()) w.stop(STOP_PAUSE);
        pool.shutdown();
        super.onDestroy();
    }

    @Nullable
    @Override
    public IBinder onBind(Intent intent) { return null; }

    static void deleteRecursive(File f) {
        if (f == null || !f.exists()) return;
        File[] children = f.listFiles();
        if (children != null) for (File c : children) deleteRecursive(c);
        //noinspection ResultOfMethodCallIgnored
        f.delete();
    }

    private static String readFirstLine(File f) {
        if (!f.exists()) return null;
        try (BufferedReader r = new BufferedReader(new FileReader(f))) {
            String line, last = null;
            while ((line = r.readLine()) != null) if (!line.trim().isEmpty()) last = line.trim();
            return last == null || "NA".equals(last) ? null : last;
        } catch (Exception e) {
            return null;
        }
    }

    /** Runs one job on a pool thread. */
    private class Worker implements Runnable {
        final DownloadEntity job;
        final File dir;
        volatile int stopReason = -1;
        volatile String processId;
        private ProgressParser parser;
        private long lastNotify, lastPersist;

        Worker(DownloadEntity job) {
            this.job = job;
            this.dir = jobDir(DownloadService.this, job.id);
        }

        void stop(int reason) {
            stopReason = reason;
            String pid = processId;
            if (pid != null) YoutubeDL.getInstance().destroyProcessById(pid);
            // Kill ffmpeg / aria2c children that would otherwise survive the Python process.
            ProcessKiller.killByMarker(dir.getAbsolutePath());
        }

        @Override
        public void run() {
            try {
                EngineManager.get().awaitReady();
                //noinspection ResultOfMethodCallIgnored
                dir.mkdirs();
                attempt(true);
            } catch (EngineManager.EngineException e) {
                fail(ErrorMapper.GENERIC, e.getMessage());
            } catch (Throwable t) {
                Log.e(TAG, "Job " + job.id + " crashed", t);
                if (stopReason >= 0) onStopped(); else fail(ErrorMapper.classify(t.getMessage()), t.getMessage());
            } finally {
                running.remove(job.id);
                ProgressBus.clear(job.id);
                AppDatabase.IO.execute(DownloadService.this::schedule);
            }
        }

        private void attempt(boolean embedThumb) throws Exception {
            if (stopReason >= 0) { onStopped(); return; }
            parser = new ProgressParser(RequestFactory.expectsTwoStreams(job));
            parser.current().title = job.title;
            parser.resumeFrom(job.progress);
            ProgressBus.post(job.id, parser.current());
            notifications.progress(job, parser.current());

            YoutubeDLRequest request = RequestFactory.build(job, dir, settings.engineOptions(), embedThumb);
            processId = "job-" + job.id + "-" + SystemClock.elapsedRealtimeNanos();
            try {
                YoutubeDL.getInstance().execute(request, processId, (progress, eta, line) -> {
                    onLine(line);
                    return Unit.INSTANCE;
                });
            } catch (Exception e) {
                if (stopReason >= 0) { onStopped(); return; }
                String msg = e.getMessage() != null ? e.getMessage() : e.toString();
                String kind = ErrorMapper.classify(msg);
                if (ErrorMapper.THUMBNAIL.equals(kind) && embedThumb) {
                    // Some containers (e.g. WebM audio) can't hold a cover image: retry without it.
                    Log.w(TAG, "Thumbnail embedding failed, retrying without it");
                    attempt(false);
                    return;
                }
                fail(kind, ErrorMapper.lastErrorLine(msg));
                return;
            }
            if (stopReason >= 0) { onStopped(); return; }
            finish();
        }

        private void onLine(String line) {
            if (line == null || !parser.feed(line)) return;
            Progress p = parser.current();
            if (p.title == null) {
                String t = readFirstLine(new File(dir, RequestFactory.TITLE_FILE));
                if (t != null) { p.title = t; job.title = t; }
            }
            ProgressBus.post(job.id, p);
            long now = SystemClock.elapsedRealtime();
            if (now - lastNotify > 700) {
                lastNotify = now;
                notifications.progress(job, p);
            }
            if (now - lastPersist > 3000 && p.fraction >= 0) {
                lastPersist = now;
                dao.setProgress(job.id, p.fraction);
            }
        }

        private void finish() throws Exception {
            Progress p = parser.current();
            p.phase = Progress.PHASE_SAVING;
            p.fraction = 0.99f;
            ProgressBus.post(job.id, p);
            notifications.progress(job, p);

            File output = locateOutput();
            if (output == null) {
                fail(ErrorMapper.GENERIC, getString(com.safisave.app.R.string.err_no_output));
                return;
            }
            boolean audio = job.audioOnly || isAudioExt(output.getName());
            MediaSaver.Saved saved;
            try {
                saved = MediaSaver.save(DownloadService.this, output, job.playlistTitle, audio);
            } catch (Exception e) {
                String m = e.getMessage() != null ? e.getMessage() : e.toString();
                fail(m.toLowerCase(Locale.US).contains("space") ? ErrorMapper.STORAGE : ErrorMapper.GENERIC, m);
                return;
            }
            if (job.title == null || job.title.isEmpty()) job.title = readFirstLine(new File(dir, RequestFactory.TITLE_FILE));
            if (job.title == null) job.title = output.getName();
            if (job.thumbnail == null) job.thumbnail = readFirstLine(new File(dir, RequestFactory.THUMB_FILE));
            job.status = DownloadEntity.COMPLETED;
            job.progress = 1f;
            job.outputUri = saved.uri.toString();
            job.outputName = saved.name;
            job.outputMime = saved.mime;
            job.fileSize = saved.size;
            job.audioOnly = audio;
            job.completedAt = System.currentTimeMillis();
            job.errorKind = null;
            job.errorMessage = null;
            dao.update(job);
            deleteRecursive(dir);
            notifications.completed(job);
        }

        @Nullable
        private File locateOutput() {
            String printed = readFirstLine(new File(dir, RequestFactory.FILEPATH_FILE));
            if (printed != null) {
                File f = new File(printed);
                if (f.isFile()) return f;
            }
            // Fallback: the largest media file in the job directory.
            File best = null;
            File[] files = dir.listFiles();
            if (files == null) return null;
            for (File f : files) {
                String n = f.getName().toLowerCase(Locale.US);
                if (!f.isFile() || n.endsWith(".part") || n.endsWith(".ytdl") || n.endsWith(".txt")
                        || n.endsWith(".json") || n.endsWith(".jpg") || n.endsWith(".webp") || n.endsWith(".png")
                        || n.endsWith(".vtt") || n.endsWith(".srt") || n.endsWith(".ass") || n.contains(".temp.")) continue;
                if (best == null || f.length() > best.length()) best = f;
            }
            return best;
        }

        private void onStopped() {
            notifications.cancel(job.id);
            DownloadEntity fresh = dao.get(job.id);
            if (fresh == null) return;
            if (stopReason == STOP_CANCEL) {
                deleteRecursive(dir);
                fresh.status = DownloadEntity.CANCELED;
            } else {
                fresh.status = DownloadEntity.PAUSED; // partial files are kept for resume
                if (parser != null && parser.current().fraction >= 0) fresh.progress = parser.current().fraction;
            }
            dao.update(fresh);
        }

        private void fail(String kind, String message) {
            DownloadEntity fresh = dao.get(job.id);
            if (fresh == null) return;
            fresh.status = DownloadEntity.FAILED;
            fresh.errorKind = kind;
            fresh.errorMessage = message;
            if (job.title != null && fresh.title == null) fresh.title = job.title;
            dao.update(fresh);
            notifications.failed(fresh, getString(ErrorMapper.message(kind)));
        }
    }

    static boolean isAudioExt(String name) {
        String n = name.toLowerCase(Locale.US);
        return n.endsWith(".mp3") || n.endsWith(".m4a") || n.endsWith(".opus") || n.endsWith(".ogg")
                || n.endsWith(".flac") || n.endsWith(".wav") || n.endsWith(".aac") || n.endsWith(".mka");
    }
}
