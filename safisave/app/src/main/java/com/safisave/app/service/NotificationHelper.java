package com.safisave.app.service;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;

import androidx.core.app.NotificationCompat;
import androidx.core.app.NotificationManagerCompat;
import androidx.core.content.ContextCompat;

import com.safisave.app.R;
import com.safisave.app.data.DownloadEntity;
import com.safisave.app.engine.FormatOption;
import com.safisave.app.engine.Progress;
import com.safisave.app.ui.MainActivity;

/** Builds the persistent summary notification and one notification per running job. */
public final class NotificationHelper {
    public static final String CH_PROGRESS = "downloads";
    public static final String CH_DONE = "completed";
    public static final String GROUP = "safisave.downloads";
    public static final int SUMMARY_ID = 1;

    private final Context context;
    private final NotificationManagerCompat nm;

    public NotificationHelper(Context context) {
        this.context = context;
        this.nm = NotificationManagerCompat.from(context);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationManager m = context.getSystemService(NotificationManager.class);
            NotificationChannel progress = new NotificationChannel(CH_PROGRESS,
                    context.getString(R.string.channel_progress), NotificationManager.IMPORTANCE_LOW);
            progress.setShowBadge(false);
            NotificationChannel done = new NotificationChannel(CH_DONE,
                    context.getString(R.string.channel_done), NotificationManager.IMPORTANCE_DEFAULT);
            m.createNotificationChannel(progress);
            m.createNotificationChannel(done);
        }
    }

    public static int jobId(long id) { return 1000 + (int) id; }

    private PendingIntent openApp(String tab) {
        Intent i = new Intent(context, MainActivity.class)
                .setAction(Intent.ACTION_MAIN)
                .putExtra(MainActivity.EXTRA_TAB, tab)
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        return PendingIntent.getActivity(context, tab.hashCode(), i,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    private PendingIntent action(String action, long id) {
        Intent i = new Intent(context, DownloadService.class).setAction(action).putExtra(DownloadService.EXTRA_ID, id);
        return PendingIntent.getService(context, (action + id).hashCode(), i,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    public Notification summary(int running, int queued) {
        String text = context.getResources().getQuantityString(R.plurals.notif_summary, running, running, queued);
        return new NotificationCompat.Builder(context, CH_PROGRESS)
                .setSmallIcon(R.drawable.ic_stat_download)
                .setContentTitle(context.getString(R.string.app_name))
                .setContentText(text)
                .setColor(ContextCompat.getColor(context, R.color.brand))
                .setGroup(GROUP)
                .setGroupSummary(true)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setSilent(true)
                .setContentIntent(openApp(MainActivity.TAB_QUEUE))
                .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
                .build();
    }

    public void progress(DownloadEntity job, Progress p) {
        if (!canPost()) return;
        String title = p.title != null ? p.title : (job.title != null ? job.title : job.url);
        NotificationCompat.Builder b = new NotificationCompat.Builder(context, CH_PROGRESS)
                .setSmallIcon(R.drawable.ic_stat_download)
                .setContentTitle(title)
                .setColor(ContextCompat.getColor(context, R.color.brand))
                .setGroup(GROUP)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setSilent(true)
                .setContentIntent(openApp(MainActivity.TAB_QUEUE))
                .addAction(R.drawable.ic_pause, context.getString(R.string.action_pause), action(DownloadService.ACTION_PAUSE, job.id))
                .addAction(R.drawable.ic_close, context.getString(R.string.action_cancel), action(DownloadService.ACTION_CANCEL, job.id));
        if (p.fraction < 0) {
            b.setProgress(0, 0, true).setContentText(phaseText(p.phase));
        } else {
            int pct = Math.round(p.fraction * 100);
            b.setProgress(1000, Math.round(p.fraction * 1000), false);
            StringBuilder text = new StringBuilder().append(pct).append("% · ").append(phaseText(p.phase));
            if (p.speedBytesPerSec > 0) text.append(" · ").append(FormatOption.formatBytes((long) p.speedBytesPerSec)).append("/s");
            if (p.etaSec >= 0) text.append(" · ").append(formatEta(p.etaSec));
            b.setContentText(text);
            b.setSubText(pct + "%");
        }
        post(jobId(job.id), b.build());
    }

    public void completed(DownloadEntity job) {
        if (!canPost()) return;
        NotificationCompat.Builder b = new NotificationCompat.Builder(context, CH_DONE)
                .setSmallIcon(R.drawable.ic_stat_done)
                .setContentTitle(context.getString(R.string.notif_done))
                .setContentText(job.title != null ? job.title : job.outputName)
                .setColor(ContextCompat.getColor(context, R.color.brand))
                .setAutoCancel(true);
        if (job.outputUri != null) {
            Intent view = new Intent(Intent.ACTION_VIEW)
                    .setDataAndType(Uri.parse(job.outputUri), job.outputMime)
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
            b.setContentIntent(PendingIntent.getActivity(context, (int) job.id, view,
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE));
        } else {
            b.setContentIntent(openApp(MainActivity.TAB_HISTORY));
        }
        post(jobId(job.id), b.build());
    }

    public void failed(DownloadEntity job, String message) {
        if (!canPost()) return;
        Notification n = new NotificationCompat.Builder(context, CH_DONE)
                .setSmallIcon(R.drawable.ic_stat_error)
                .setContentTitle(context.getString(R.string.notif_failed))
                .setContentText(message)
                .setStyle(new NotificationCompat.BigTextStyle().bigText((job.title != null ? job.title + "\n" : "") + message))
                .setColor(ContextCompat.getColor(context, R.color.error))
                .setAutoCancel(true)
                .setContentIntent(openApp(MainActivity.TAB_QUEUE))
                .addAction(R.drawable.ic_retry, context.getString(R.string.action_retry), action(DownloadService.ACTION_RETRY, job.id))
                .build();
        post(jobId(job.id), n);
    }

    public void cancel(long id) { nm.cancel(jobId(id)); }

    private boolean canPost() {
        return Build.VERSION.SDK_INT < 33 || ContextCompat.checkSelfPermission(context,
                android.Manifest.permission.POST_NOTIFICATIONS) == android.content.pm.PackageManager.PERMISSION_GRANTED;
    }

    @SuppressWarnings("MissingPermission")
    private void post(int id, Notification n) {
        try { nm.notify(id, n); } catch (SecurityException ignored) { }
    }

    public String phaseText(int phase) {
        switch (phase) {
            case Progress.PHASE_VIDEO: return context.getString(R.string.phase_video);
            case Progress.PHASE_AUDIO: return context.getString(R.string.phase_audio);
            case Progress.PHASE_DOWNLOAD: return context.getString(R.string.phase_download);
            case Progress.PHASE_MERGING: return context.getString(R.string.phase_merging);
            case Progress.PHASE_POST: return context.getString(R.string.phase_post);
            case Progress.PHASE_SAVING: return context.getString(R.string.phase_saving);
            default: return context.getString(R.string.phase_starting);
        }
    }

    public static String formatEta(long sec) {
        if (sec < 0) return "";
        if (sec >= 3600) return String.format(java.util.Locale.getDefault(), "%d:%02d:%02d", sec / 3600, (sec / 60) % 60, sec % 60);
        return String.format(java.util.Locale.getDefault(), "%d:%02d", sec / 60, sec % 60);
    }
}
